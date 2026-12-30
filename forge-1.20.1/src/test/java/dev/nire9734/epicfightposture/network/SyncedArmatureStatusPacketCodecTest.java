package dev.nire9734.epicfightposture.network;

import dev.nire9734.epicfightposture.compat.humanoid.SyncedArmatureState;
import dev.nire9734.epicfightposture.compat.humanoid.SyncedArmatureStatus;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Verifies Forge's real FriendlyByteBuf wire codec for SyncedArmatureStatusPacket. */
class SyncedArmatureStatusPacketCodecTest {
    @Test
    void roundTripsSnapshotAndRemoveDeltaAndRejectsMalformedFrames() {
        ResourceLocation a = ResourceLocation.tryParse("cataclysm:netherite_monstrosity");
        ResourceLocation b = ResourceLocation.tryParse("cataclysm:ignis");
        var msg = new SyncedArmatureStatus.Message(
                SyncedArmatureStatus.FORMAT_VERSION,
                true,
                7L,
                List.of(
                        SyncedArmatureStatus.Entry.upsert(
                                a, SyncedArmatureState.Status.APPLIED,
                                "0123456789abcdef", "fedcba9876543210", 3L, true),
                        SyncedArmatureStatus.Entry.remove(b)
                ));
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        SyncedArmatureStatusPacket.encode(new SyncedArmatureStatusPacket(msg), buf);
        var decoded = SyncedArmatureStatusPacket.decode(buf).message();
        assertEquals(msg, decoded);

        // Wrong format version rejected.
        FriendlyByteBuf badVer = new FriendlyByteBuf(Unpooled.buffer());
        badVer.writeVarInt(99);
        assertThrows(IllegalArgumentException.class, () -> SyncedArmatureStatusPacket.decode(badVer));

        // Excessive count rejected before allocation.
        FriendlyByteBuf badCount = new FriendlyByteBuf(Unpooled.buffer());
        badCount.writeVarInt(SyncedArmatureStatus.FORMAT_VERSION);
        badCount.writeBoolean(true);
        badCount.writeVarLong(1L);
        badCount.writeVarInt(SyncedArmatureStatus.MAX_ENTRIES + 1);
        assertThrows(IllegalArgumentException.class, () -> SyncedArmatureStatusPacket.decode(badCount));

        // Trailing garbage rejected.
        FriendlyByteBuf trailing = new FriendlyByteBuf(Unpooled.buffer());
        SyncedArmatureStatusPacket.encode(new SyncedArmatureStatusPacket(msg), trailing);
        trailing.writeByte(0x7F);
        assertThrows(IllegalArgumentException.class, () -> SyncedArmatureStatusPacket.decode(trailing));
    }
}
