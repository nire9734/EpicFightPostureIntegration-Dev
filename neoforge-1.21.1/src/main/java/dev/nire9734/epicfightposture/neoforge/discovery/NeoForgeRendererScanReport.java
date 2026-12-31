package dev.nire9734.epicfightposture.neoforge.discovery;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import dev.nire9734.epicfightposture.compat.humanoid.HumanoidJointPositions;
import dev.nire9734.epicfightposture.compat.humanoid.RendererDiscoveryUpload;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * One chunk of a bounded, disjoint source-renderer classification report.
 * Format v1 contains only the four ID lists. Format v2 appends a versioned
 * map of canonical 17-joint humanoid bind-model coordinates.
 */
public record NeoForgeRendererScanReport(UUID nonce, String fingerprint,
        RendererDiscoveryUpload.Chunk<ResourceLocation> chunk)
        implements CustomPacketPayload {
    public static final Type<NeoForgeRendererScanReport> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("epicfight_posture_integration", "renderer_scan_report"));
    public static final StreamCodec<RegistryFriendlyByteBuf, NeoForgeRendererScanReport> STREAM_CODEC =
            StreamCodec.of(NeoForgeRendererScanReport::encode, NeoForgeRendererScanReport::decode);

    private static void encode(RegistryFriendlyByteBuf buffer, NeoForgeRendererScanReport packet) {
        buffer.writeUUID(packet.nonce());
        buffer.writeUtf(packet.fingerprint(), 64);
        buffer.writeVarInt(packet.chunk().index());
        buffer.writeVarInt(packet.chunk().count());
        writeIds(buffer, packet.chunk().inspected());
        writeIds(buffer, packet.chunk().vanillaHumanoid());
        writeIds(buffer, packet.chunk().extendedHumanoid());
        writeIds(buffer, packet.chunk().vanillaSpider());
        if (packet.chunk().formatVersion() == RendererDiscoveryUpload.REPORT_FORMAT_V2
                || packet.chunk().formatVersion() == RendererDiscoveryUpload.REPORT_FORMAT_V3) {
            writeSkeletons(buffer, packet.chunk().skeletons(), packet.chunk().formatVersion());
        }
    }

    private static NeoForgeRendererScanReport decode(RegistryFriendlyByteBuf buffer) {
        if (buffer.readableBytes() > RendererDiscoveryUpload.MAX_CHUNK_FRAME_BYTES) {
            throw new IllegalArgumentException("Renderer report frame too large");
        }
        int[] remaining = {RendererDiscoveryUpload.CHUNK_ID_BYTE_BUDGET};
        UUID nonce = buffer.readUUID();
        String fingerprint = buffer.readUtf(64);
        int index = buffer.readVarInt();
        int count = buffer.readVarInt();
        if (count < 1 || count > RendererDiscoveryUpload.MAX_CHUNKS || index < 0 || index >= count) {
            throw new IllegalArgumentException("Invalid renderer report chunk " + index + "/" + count);
        }
        List<ResourceLocation> inspected = readIds(buffer, remaining);
        List<ResourceLocation> vanillaHumanoid = readIds(buffer, remaining);
        List<ResourceLocation> extendedHumanoid = readIds(buffer, remaining);
        List<ResourceLocation> vanillaSpider = readIds(buffer, remaining);
        int formatVersion = RendererDiscoveryUpload.REPORT_FORMAT_V1;
        Map<ResourceLocation, HumanoidJointPositions> skeletons = Map.of();
        if (buffer.readableBytes() > 0) {
            int[] parsedVersion = {RendererDiscoveryUpload.REPORT_FORMAT_V2};
            skeletons = readSkeletons(buffer, remaining, parsedVersion);
            formatVersion = parsedVersion[0];
        }
        if (buffer.readableBytes() != 0) {
            throw new IllegalArgumentException("Unexpected trailing bytes in renderer report chunk");
        }
        return new NeoForgeRendererScanReport(nonce, fingerprint, new RendererDiscoveryUpload.Chunk<>(
                index, count, inspected, vanillaHumanoid, extendedHumanoid, vanillaSpider,
                formatVersion, skeletons));
    }

    private static void writeIds(RegistryFriendlyByteBuf buffer, List<ResourceLocation> ids) {
        if (ids.size() > RendererDiscoveryUpload.MAX_IDS_PER_CATEGORY) {
            throw new IllegalArgumentException("Excessive renderer report size");
        }
        buffer.writeVarInt(ids.size());
        ids.forEach(buffer::writeResourceLocation);
    }

    private static List<ResourceLocation> readIds(RegistryFriendlyByteBuf buffer, int[] remaining) {
        int count = buffer.readVarInt();
        RendererDiscoveryUpload.requireCategoryBudget(count, buffer.readableBytes(), remaining[0]);
        List<ResourceLocation> ids = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            ids.add(readBoundedId(buffer, remaining));
        }
        return ids;
    }

    private static void writeSkeletons(RegistryFriendlyByteBuf buffer,
                                       Map<ResourceLocation, HumanoidJointPositions> skeletons,
                                       int formatVersion) {
        if (skeletons.size() > RendererDiscoveryUpload.MAX_SKELETONS_PER_REPORT) {
            throw new IllegalArgumentException("Excessive skeleton count in renderer report");
        }
        boolean includeScale = formatVersion == RendererDiscoveryUpload.REPORT_FORMAT_V3;
        buffer.writeVarInt(includeScale
                ? HumanoidJointPositions.FORMAT_VERSION_WITH_SCALE
                : HumanoidJointPositions.FORMAT_VERSION);
        buffer.writeVarInt(skeletons.size());
        skeletons.entrySet().stream()
                .sorted(Comparator.comparing(e -> e.getKey().toString()))
                .forEach(entry -> {
                    HumanoidJointPositions pos = entry.getValue();
                    buffer.writeResourceLocation(entry.getKey());
                    for (float v : pos.toFloatArray()) {
                        buffer.writeFloat(v);
                    }
                    if (includeScale) {
                        buffer.writeFloat(pos.renderScaleX());
                        buffer.writeFloat(pos.renderScaleY());
                        buffer.writeFloat(pos.renderScaleZ());
                    }
                });
    }

    private static Map<ResourceLocation, HumanoidJointPositions> readSkeletons(
            RegistryFriendlyByteBuf buffer, int[] remaining, int[] outFormatVersion) {
        int skelVersion = buffer.readVarInt();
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
        int count = buffer.readVarInt();
        RendererDiscoveryUpload.requireSkeletonBudget(count, buffer.readableBytes(), remaining[0], outFormatVersion[0]);
        Map<ResourceLocation, HumanoidJointPositions> map = new HashMap<>(count * 2 + 1);
        for (int i = 0; i < count; i++) {
            ResourceLocation id = readBoundedId(buffer, remaining);
            if (buffer.readableBytes() < payloadBytes || remaining[0] < payloadBytes) {
                throw new IllegalArgumentException("Truncated skeleton coordinates");
            }
            remaining[0] = RendererDiscoveryUpload.consumeIdBudget(remaining[0], payloadBytes);
            float[] coords = new float[HumanoidJointPositions.FLOAT_COUNT];
            for (int j = 0; j < coords.length; j++) {
                coords[j] = buffer.readFloat();
            }
            HumanoidJointPositions positions = includeScale
                    ? new HumanoidJointPositions(coords, buffer.readFloat(), buffer.readFloat(), buffer.readFloat())
                    : new HumanoidJointPositions(coords);
            if (map.putIfAbsent(id, positions) != null) {
                throw new IllegalArgumentException("Duplicate skeleton entity ID: " + id);
            }
        }
        return map;
    }

    private static ResourceLocation readBoundedId(RegistryFriendlyByteBuf buffer, int[] remaining) {
        int start = buffer.readerIndex();
        int length = buffer.readVarInt();
        int prefix = buffer.readerIndex() - start;
        if (length < 0 || length > buffer.readableBytes() || (long) prefix + length > remaining[0]) {
            throw new IllegalArgumentException("Renderer report ID exceeds remaining budget");
        }
        remaining[0] = RendererDiscoveryUpload.consumeIdBudget(remaining[0], prefix + length);
        buffer.readerIndex(start);
        return buffer.readResourceLocation();
    }

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
