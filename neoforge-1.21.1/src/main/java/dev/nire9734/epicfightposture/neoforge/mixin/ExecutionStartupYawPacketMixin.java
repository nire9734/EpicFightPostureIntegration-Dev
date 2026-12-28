package dev.nire9734.epicfightposture.neoforge.mixin;

import dev.nire9734.epicfightposture.ExecutionPlayerHeading;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import yesman.epicfight.network.EpicFightServerBoundPayloadHandler;
import yesman.epicfight.network.client.CPModifyEntityModelYRot;
import yesman.epicfight.world.capabilities.entitypatch.player.ServerPlayerPatch;

@Mixin(value = EpicFightServerBoundPayloadHandler.class, remap = false)
public interface ExecutionStartupYawPacketMixin {
    // Cancel the whole task, including EF's separate broadcast of the stale input.
    @Inject(method = "lambda$handleModifyPlayerModelYRot$6(Lyesman/epicfight/network/client/CPModifyEntityModelYRot;"
            + "Lyesman/epicfight/world/capabilities/entitypatch/player/ServerPlayerPatch;)V",
            at = @At("HEAD"), cancellable = true, require = 1, allow = 1)
    private static void efpi$rejectStaleStartupYaw(CPModifyEntityModelYRot packet, ServerPlayerPatch patch, CallbackInfo ci) {
        if (ExecutionPlayerHeading.rejectStartupPacket(patch, packet.modelYRot(), packet.disable())) ci.cancel();
    }
}
