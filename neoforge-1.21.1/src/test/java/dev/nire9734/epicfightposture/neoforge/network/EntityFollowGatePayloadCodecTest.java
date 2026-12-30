package dev.nire9734.epicfightposture.neoforge.network;

import dev.nire9734.epicfightposture.compat.humanoid.EntityFollowGate;
import io.netty.buffer.Unpooled;
import net.minecraft.network.RegistryFriendlyByteBuf;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Verifies NeoForge RegistryFriendlyByteBuf codec for EntityFollowGatePayload. */
class EntityFollowGatePayloadCodecTest {
    @Test
    void roundTripsAndRejectsMalformedFrames() {
        var msg = new EntityFollowGate.Message(1, 123, UUID.randomUUID(), 5L, 12L, true);
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), null);
        EntityFollowGatePayload.encode(buf, new EntityFollowGatePayload(msg));
        assertEquals(msg, EntityFollowGatePayload.decode(buf).message());

        RegistryFriendlyByteBuf badVer = new RegistryFriendlyByteBuf(Unpooled.buffer(), null);
        badVer.writeVarInt(9);
        assertThrows(IllegalArgumentException.class, () -> EntityFollowGatePayload.decode(badVer));

        RegistryFriendlyByteBuf trailing = new RegistryFriendlyByteBuf(Unpooled.buffer(), null);
        EntityFollowGatePayload.encode(trailing, new EntityFollowGatePayload(msg));
        trailing.writeByte(0x01);
        assertThrows(IllegalArgumentException.class, () -> EntityFollowGatePayload.decode(trailing));
    }
}
