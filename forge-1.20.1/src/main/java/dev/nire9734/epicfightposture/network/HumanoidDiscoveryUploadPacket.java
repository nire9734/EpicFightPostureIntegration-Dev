package dev.nire9734.epicfightposture.network;

import dev.nire9734.epicfightposture.compat.humanoid.HumanoidDiscoveryServer;
import dev.nire9734.epicfightposture.compat.humanoid.HumanoidJointPositions;
import dev.nire9734.epicfightposture.compat.humanoid.RendererDiscoveryUpload;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * One chunk of an OP-client renderer classification report sent to a
 * dedicated server. Large reports span several chunks sharing the nonce so
 * each packet stays under Minecraft's 32767-byte serverbound payload limit.
 *
 * <p>Format v1 contains only the four ID lists. Format v2 appends a versioned
 * map of canonical 17-joint humanoid bind-model coordinates.</p>
 */
public final class HumanoidDiscoveryUploadPacket {
    private static final int FINGERPRINT_LENGTH = 64;

    private final UUID nonce;
    private final String environmentFingerprint;
    private final RendererDiscoveryUpload.Chunk<ResourceLocation> chunk;

    public HumanoidDiscoveryUploadPacket(UUID nonce, String environmentFingerprint,
                                         RendererDiscoveryUpload.Chunk<ResourceLocation> chunk) {
        this.nonce = nonce;
        this.environmentFingerprint = environmentFingerprint == null ? "" : environmentFingerprint;
        this.chunk = chunk;
    }

    public static void encode(HumanoidDiscoveryUploadPacket packet, FriendlyByteBuf buf) {
        buf.writeUUID(packet.nonce);
        buf.writeUtf(packet.environmentFingerprint, FINGERPRINT_LENGTH);
        buf.writeVarInt(packet.chunk.index());
        buf.writeVarInt(packet.chunk.count());
        writeIds(buf, packet.chunk.inspected());
        writeIds(buf, packet.chunk.vanillaHumanoid());
        writeIds(buf, packet.chunk.extendedHumanoid());
        writeIds(buf, packet.chunk.vanillaSpider());
        if (packet.chunk.formatVersion() == RendererDiscoveryUpload.REPORT_FORMAT_V2
                || packet.chunk.formatVersion() == RendererDiscoveryUpload.REPORT_FORMAT_V3) {
            writeSkeletons(buf, packet.chunk.skeletons(), packet.chunk.formatVersion());
        }
    }

    public static HumanoidDiscoveryUploadPacket decode(FriendlyByteBuf buf) {
        if (buf.readableBytes() > RendererDiscoveryUpload.MAX_CHUNK_FRAME_BYTES) {
            throw new IllegalArgumentException("Renderer report frame too large");
        }
        int[] remaining = {RendererDiscoveryUpload.CHUNK_ID_BYTE_BUDGET};
        UUID nonce = buf.readUUID();
        String fingerprint = buf.readUtf(FINGERPRINT_LENGTH);
        int index = buf.readVarInt();
        int count = buf.readVarInt();
        if (count < 1 || count > RendererDiscoveryUpload.MAX_CHUNKS || index < 0 || index >= count) {
            throw new IllegalArgumentException("Invalid renderer discovery chunk " + index + "/" + count);
        }
        List<ResourceLocation> inspected = readIds(buf, remaining);
        List<ResourceLocation> vanillaHumanoid = readIds(buf, remaining);
        List<ResourceLocation> extendedHumanoid = readIds(buf, remaining);
        List<ResourceLocation> vanillaSpider = readIds(buf, remaining);
        int formatVersion = RendererDiscoveryUpload.REPORT_FORMAT_V1;
        Map<ResourceLocation, HumanoidJointPositions> skeletons = Map.of();
        if (buf.readableBytes() > 0) {
            int[] parsedVersion = {RendererDiscoveryUpload.REPORT_FORMAT_V2};
            skeletons = readSkeletons(buf, remaining, parsedVersion);
            formatVersion = parsedVersion[0];
        }
        if (buf.readableBytes() != 0) {
            throw new IllegalArgumentException("Unexpected trailing bytes in renderer discovery chunk");
        }
        return new HumanoidDiscoveryUploadPacket(nonce, fingerprint, new RendererDiscoveryUpload.Chunk<>(
                index, count, inspected, vanillaHumanoid, extendedHumanoid, vanillaSpider,
                formatVersion, skeletons));
    }

    /** Registered with consumerMainThread, so this already runs on the server thread. */
    public static void handle(
            HumanoidDiscoveryUploadPacket packet,
            Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context context = contextSupplier.get();
        HumanoidDiscoveryServer.handleUpload(
                context.getSender(), packet.nonce, packet.environmentFingerprint, packet.chunk);
        context.setPacketHandled(true);
    }

    private static void writeIds(FriendlyByteBuf buf, List<ResourceLocation> ids) {
        if (ids.size() > RendererDiscoveryUpload.MAX_IDS_PER_CATEGORY) {
            throw new IllegalArgumentException("Too many entity IDs in renderer discovery packet");
        }
        buf.writeVarInt(ids.size());
        ids.forEach(buf::writeResourceLocation);
    }

    private static List<ResourceLocation> readIds(FriendlyByteBuf buf, int[] remaining) {
        int count = buf.readVarInt();
        RendererDiscoveryUpload.requireCategoryBudget(count, buf.readableBytes(), remaining[0]);
        List<ResourceLocation> ids = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            ids.add(readBoundedId(buf, remaining));
        }
        return ids;
    }

    private static void writeSkeletons(FriendlyByteBuf buf,
                                       Map<ResourceLocation, HumanoidJointPositions> skeletons,
                                       int formatVersion) {
        if (skeletons.size() > RendererDiscoveryUpload.MAX_SKELETONS_PER_REPORT) {
            throw new IllegalArgumentException("Too many skeletons in renderer discovery packet");
        }
        boolean includeScale = formatVersion == RendererDiscoveryUpload.REPORT_FORMAT_V3;
        buf.writeVarInt(includeScale
                ? HumanoidJointPositions.FORMAT_VERSION_WITH_SCALE
                : HumanoidJointPositions.FORMAT_VERSION);
        buf.writeVarInt(skeletons.size());
        skeletons.entrySet().stream()
                .sorted(Comparator.comparing(e -> e.getKey().toString()))
                .forEach(entry -> {
                    HumanoidJointPositions pos = entry.getValue();
                    buf.writeResourceLocation(entry.getKey());
                    for (float v : pos.toFloatArray()) {
                        buf.writeFloat(v);
                    }
                    if (includeScale) {
                        buf.writeFloat(pos.renderScaleX());
                        buf.writeFloat(pos.renderScaleY());
                        buf.writeFloat(pos.renderScaleZ());
                    }
                });
    }

    private static Map<ResourceLocation, HumanoidJointPositions> readSkeletons(
            FriendlyByteBuf buf, int[] remaining, int[] outFormatVersion) {
        int skelVersion = buf.readVarInt();
        boolean includeScale;
        if (skelVersion == HumanoidJointPositions.FORMAT_VERSION) {
            includeScale = false;
            outFormatVersion[0] = RendererDiscoveryUpload.REPORT_FORMAT_V2;
        } else if (skelVersion == HumanoidJointPositions.FORMAT_VERSION_WITH_SCALE) {
            includeScale = true;
            outFormatVersion[0] = RendererDiscoveryUpload.REPORT_FORMAT_V3;
        } else {
            throw new IllegalArgumentException("Unsupported skeleton format version: " + skelVersion);
        }
        int payloadBytes = includeScale
                ? HumanoidJointPositions.ENTRY_WIRE_BYTES_V3
                : HumanoidJointPositions.COORD_WIRE_BYTES;
        int count = buf.readVarInt();
        RendererDiscoveryUpload.requireSkeletonBudget(count, buf.readableBytes(), remaining[0], outFormatVersion[0]);
        Map<ResourceLocation, HumanoidJointPositions> map = new HashMap<>(count * 2 + 1);
        for (int i = 0; i < count; i++) {
            ResourceLocation id = readBoundedId(buf, remaining);
            if (buf.readableBytes() < payloadBytes || remaining[0] < payloadBytes) {
                throw new IllegalArgumentException("Truncated skeleton coordinates");
            }
            remaining[0] = RendererDiscoveryUpload.consumeIdBudget(remaining[0], payloadBytes);
            float[] coords = new float[HumanoidJointPositions.FLOAT_COUNT];
            for (int j = 0; j < coords.length; j++) {
                coords[j] = buf.readFloat();
            }
            HumanoidJointPositions positions = includeScale
                    ? new HumanoidJointPositions(coords, buf.readFloat(), buf.readFloat(), buf.readFloat())
                    : new HumanoidJointPositions(coords);
            if (map.putIfAbsent(id, positions) != null) {
                throw new IllegalArgumentException("Duplicate skeleton entity ID: " + id);
            }
        }
        return map;
    }

    private static ResourceLocation readBoundedId(FriendlyByteBuf buf, int[] remaining) {
        int start = buf.readerIndex();
        int length = buf.readVarInt();
        int prefix = buf.readerIndex() - start;
        if (length < 0 || length > buf.readableBytes() || (long) prefix + length > remaining[0]) {
            throw new IllegalArgumentException("Renderer report ID exceeds remaining budget");
        }
        remaining[0] = RendererDiscoveryUpload.consumeIdBudget(remaining[0], prefix + length);
        buf.readerIndex(start);
        return buf.readResourceLocation();
    }
}
