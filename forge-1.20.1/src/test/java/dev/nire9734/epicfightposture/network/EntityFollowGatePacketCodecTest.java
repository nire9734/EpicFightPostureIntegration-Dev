package dev.nire9734.epicfightposture.network;

import dev.nire9734.epicfightposture.compat.humanoid.EntityFollowGate;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Verifies Forge FriendlyByteBuf codec for EntityFollowGatePacket. */
class EntityFollowGatePacketCodecTest {
    @Test
    void roundTripsAndRejectsMalformedFrames() {
        var msg = new EntityFollowGate.Message(1, 123, UUID.randomUUID(), 5L, 12L, true);
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        EntityFollowGatePacket.encode(new EntityFollowGatePacket(msg), buf);
        assertEquals(msg, EntityFollowGatePacket.decode(buf).message());

        FriendlyByteBuf badVer = new FriendlyByteBuf(Unpooled.buffer());
        badVer.writeVarInt(9);
        assertThrows(IllegalArgumentException.class, () -> EntityFollowGatePacket.decode(badVer));

        FriendlyByteBuf trailing = new FriendlyByteBuf(Unpooled.buffer());
        EntityFollowGatePacket.encode(new EntityFollowGatePacket(msg), trailing);
        trailing.writeByte(0x01);
        assertThrows(IllegalArgumentException.class, () -> EntityFollowGatePacket.decode(trailing));
    }
}
