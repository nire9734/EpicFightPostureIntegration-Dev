package dev.nire9734.epicfightposture.network;

import dev.nire9734.epicfightposture.compat.humanoid.EntityFollowGate;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

/** Per-entity S2C follow-gate packet (Forge). */
public final class EntityFollowGatePacket {
    private final EntityFollowGate.Message message;

    public EntityFollowGatePacket(EntityFollowGate.Message message) {
        this.message = message;
    }

    public EntityFollowGate.Message message() {
        return message;
    }

    public static void encode(EntityFollowGatePacket packet, FriendlyByteBuf buf) {
        EntityFollowGate.Message msg = packet.message;
        buf.writeVarInt(msg.formatVersion());
        buf.writeVarInt(msg.entityId());
        buf.writeUUID(msg.entityUuid());
        buf.writeVarLong(msg.approvalGeneration());
        buf.writeVarLong(msg.sequence());
        buf.writeBoolean(msg.allowed());
    }

    public static EntityFollowGatePacket decode(FriendlyByteBuf buf) {
        if (buf.readableBytes() > EntityFollowGate.MAX_FRAME_BYTES) {
            throw new IllegalArgumentException("EntityFollowGate frame too large");
        }
        int formatVersion = buf.readVarInt();
        if (formatVersion != EntityFollowGate.FORMAT_VERSION) {
            throw new IllegalArgumentException("Unsupported EntityFollowGate format version: " + formatVersion);
        }
        int entityId = buf.readVarInt();
        UUID uuid = buf.readUUID();
        long approvalGeneration = buf.readVarLong();
        long sequence = buf.readVarLong();
        boolean allowed = buf.readBoolean();
        if (buf.readableBytes() != 0) {
            throw new IllegalArgumentException("Unexpected trailing bytes in EntityFollowGate packet");
        }
        return new EntityFollowGatePacket(new EntityFollowGate.Message(
                formatVersion, entityId, uuid, approvalGeneration, sequence, allowed));
    }

    public static void handle(EntityFollowGatePacket packet, Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context context = contextSupplier.get();
        EntityFollowGate.CLIENT.apply(packet.message);
        context.setPacketHandled(true);
    }
}
