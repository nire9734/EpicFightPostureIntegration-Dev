package dev.nire9734.epicfightposture.neoforge.network;

import dev.nire9734.epicfightposture.compat.humanoid.EntityFollowGate;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

/** Per-entity S2C follow-gate payload (NeoForge). */
public record EntityFollowGatePayload(EntityFollowGate.Message message)
        implements CustomPacketPayload {
    public static final Type<EntityFollowGatePayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("epicfight_posture_integration", "entity_follow_gate"));
    public static final StreamCodec<RegistryFriendlyByteBuf, EntityFollowGatePayload> STREAM_CODEC =
            StreamCodec.of(EntityFollowGatePayload::encode, EntityFollowGatePayload::decode);

    public static void encode(RegistryFriendlyByteBuf buf, EntityFollowGatePayload packet) {
        EntityFollowGate.Message msg = packet.message;
        buf.writeVarInt(msg.formatVersion());
        buf.writeVarInt(msg.entityId());
        buf.writeUUID(msg.entityUuid());
        buf.writeVarLong(msg.approvalGeneration());
        buf.writeVarLong(msg.sequence());
        buf.writeBoolean(msg.allowed());
    }

    public static EntityFollowGatePayload decode(RegistryFriendlyByteBuf buf) {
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
            throw new IllegalArgumentException("Unexpected trailing bytes in EntityFollowGate payload");
        }
        return new EntityFollowGatePayload(new EntityFollowGate.Message(
                formatVersion, entityId, uuid, approvalGeneration, sequence, allowed));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
