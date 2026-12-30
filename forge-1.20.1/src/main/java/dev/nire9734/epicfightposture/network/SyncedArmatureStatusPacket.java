package dev.nire9734.epicfightposture.network;

import dev.nire9734.epicfightposture.compat.humanoid.SyncedArmatureState;
import dev.nire9734.epicfightposture.compat.humanoid.SyncedArmatureStatus;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Server-to-client synchronization of dedicated-server {@link SyncedArmatureState}
 * snapshots and deltas to all players (including non-OP clients).
 */
public final class SyncedArmatureStatusPacket {
    private static final int MAX_HASH_LENGTH = 32;

    private final SyncedArmatureStatus.Message message;

    public SyncedArmatureStatusPacket(SyncedArmatureStatus.Message message) {
        this.message = message;
    }

    public SyncedArmatureStatus.Message message() {
        return message;
    }

    public static void encode(SyncedArmatureStatusPacket packet, FriendlyByteBuf buf) {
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

    public static SyncedArmatureStatusPacket decode(FriendlyByteBuf buf) {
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
        // Minimum wire size per entry: >=2 bytes id + 1 action + 1 status + 1 applied + 1 contract + 1 gen + 1 bool.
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
        return new SyncedArmatureStatusPacket(
                new SyncedArmatureStatus.Message(formatVersion, fullSnapshot, revision, entries));
    }

    public static void handle(SyncedArmatureStatusPacket packet, Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context context = contextSupplier.get();
        SyncedArmatureStatus.CLIENT.apply(packet.message);
        context.setPacketHandled(true);
    }
}
