package dev.nire9734.epicfightposture.neoforge.network;

import dev.nire9734.epicfightposture.compat.humanoid.SyncedArmatureState;
import dev.nire9734.epicfightposture.compat.humanoid.SyncedArmatureStatus;
import io.netty.buffer.Unpooled;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Verifies NeoForge's real RegistryFriendlyByteBuf wire codec for SyncedArmatureStatusPayload. */
class SyncedArmatureStatusPayloadCodecTest {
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
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), null);
        SyncedArmatureStatusPayload.encode(buf, new SyncedArmatureStatusPayload(msg));
        var decoded = SyncedArmatureStatusPayload.decode(buf).message();
        assertEquals(msg, decoded);

        // Wrong format version rejected.
        RegistryFriendlyByteBuf badVer = new RegistryFriendlyByteBuf(Unpooled.buffer(), null);
        badVer.writeVarInt(99);
        assertThrows(IllegalArgumentException.class, () -> SyncedArmatureStatusPayload.decode(badVer));

        // Excessive count rejected before allocation.
        RegistryFriendlyByteBuf badCount = new RegistryFriendlyByteBuf(Unpooled.buffer(), null);
        badCount.writeVarInt(SyncedArmatureStatus.FORMAT_VERSION);
        badCount.writeBoolean(true);
        badCount.writeVarLong(1L);
        badCount.writeVarInt(SyncedArmatureStatus.MAX_ENTRIES + 1);
        assertThrows(IllegalArgumentException.class, () -> SyncedArmatureStatusPayload.decode(badCount));

        // Trailing garbage rejected.
        RegistryFriendlyByteBuf trailing = new RegistryFriendlyByteBuf(Unpooled.buffer(), null);
        SyncedArmatureStatusPayload.encode(trailing, new SyncedArmatureStatusPayload(msg));
        trailing.writeByte(0x7F);
        assertThrows(IllegalArgumentException.class, () -> SyncedArmatureStatusPayload.decode(trailing));
    }
}
