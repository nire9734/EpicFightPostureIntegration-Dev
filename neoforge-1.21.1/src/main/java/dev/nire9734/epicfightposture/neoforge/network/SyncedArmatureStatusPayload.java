package dev.nire9734.epicfightposture.neoforge.network;

import dev.nire9734.epicfightposture.compat.humanoid.SyncedArmatureState;
import dev.nire9734.epicfightposture.compat.humanoid.SyncedArmatureStatus;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

/**
 * Server-to-client synchronization of dedicated-server {@link SyncedArmatureState}
 * snapshots and deltas to all players (including non-OP clients).
 */
public record SyncedArmatureStatusPayload(SyncedArmatureStatus.Message message)
        implements CustomPacketPayload {
    private static final int MAX_HASH_LENGTH = 32;

    public static final Type<SyncedArmatureStatusPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("epicfight_posture_integration", "synced_armature_status"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SyncedArmatureStatusPayload> STREAM_CODEC =
            StreamCodec.of(SyncedArmatureStatusPayload::encode, SyncedArmatureStatusPayload::decode);

    public static void encode(RegistryFriendlyByteBuf buf, SyncedArmatureStatusPayload packet) {
        SyncedArmatureStatus.Message msg = packet.message;
        buf.writeVarInt(msg.formatVersion());
        buf.writeBoolean(msg.fullSnapshot());
        buf.writeVarLong(msg.revision());
        buf.writeVarInt(msg.entries().size());
        for (SyncedArmatureStatus.Entry entry : msg.entries()) {
            buf.writeResourceLocation(entry.id());
            buf.writeByte(entry.action().wireCode);
            buf.writeByte(SyncedArmatureStatus.statusToWire(entry.status()));
            buf.writeUtf(entry.appliedHash(), MAX_HASH_LENGTH);
            buf.writeUtf(entry.contractHash(), MAX_HASH_LENGTH);
            buf.writeVarLong(entry.generation());
            buf.writeBoolean(entry.followEligible());
        }
    }

    public static SyncedArmatureStatusPayload decode(RegistryFriendlyByteBuf buf) {
        if (buf.readableBytes() > SyncedArmatureStatus.MAX_FRAME_BYTES) {
            throw new IllegalArgumentException("SyncedArmatureStatus frame too large");
        }
        int formatVersion = buf.readVarInt();
        if (formatVersion != SyncedArmatureStatus.FORMAT_VERSION) {
            throw new IllegalArgumentException("Unsupported SyncedArmatureStatus format version: " + formatVersion);
        }
        boolean fullSnapshot = buf.readBoolean();
        long revision = buf.readVarLong();
        int count = buf.readVarInt();
        if (count < 0 || count > SyncedArmatureStatus.MAX_ENTRIES || count * 8L > buf.readableBytes()) {
            throw new IllegalArgumentException("Invalid SyncedArmatureStatus entry count: " + count);
        }
        List<SyncedArmatureStatus.Entry> entries = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            ResourceLocation id = buf.readResourceLocation();
            SyncedArmatureStatus.Action action = SyncedArmatureStatus.Action.fromWire(buf.readUnsignedByte());
            SyncedArmatureState.Status status = SyncedArmatureStatus.statusFromWire(buf.readUnsignedByte());
            String appliedHash = buf.readUtf(MAX_HASH_LENGTH);
            String contractHash = buf.readUtf(MAX_HASH_LENGTH);
            long generation = buf.readVarLong();
            boolean followEligible = buf.readBoolean();
            entries.add(new SyncedArmatureStatus.Entry(
                    id, action, status, appliedHash, contractHash, generation, followEligible));
        }
        if (buf.readableBytes() != 0) {
            throw new IllegalArgumentException("Unexpected trailing bytes in SyncedArmatureStatus packet");
        }
        return new SyncedArmatureStatusPayload(
                new SyncedArmatureStatus.Message(formatVersion, fullSnapshot, revision, entries));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
