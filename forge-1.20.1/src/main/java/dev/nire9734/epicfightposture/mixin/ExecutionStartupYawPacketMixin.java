package dev.nire9734.epicfightposture.mixin;

import dev.nire9734.epicfightposture.ExecutionPlayerHeading;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import yesman.epicfight.network.client.CPModifyEntityModelYRot;
import yesman.epicfight.world.capabilities.entitypatch.player.ServerPlayerPatch;

@Mixin(value = CPModifyEntityModelYRot.class, remap = false)
public abstract class ExecutionStartupYawPacketMixin {
    // Cancel the whole task, including EF's separate broadcast of the stale input.
    @Inject(method = "lambda$handle$0", at = @At("HEAD"), cancellable = true, require = 0)
    private static void efpi$rejectStaleStartupYaw(CPModifyEntityModelYRot packet, ServerPlayerPatch patch, CallbackInfo ci) {
        var view = (ExecutionStartupYawPacketAccessor) (Object) packet;
        if (ExecutionPlayerHeading.rejectStartupPacket(patch, view.efpi$modelYRot(), view.efpi$disable())) ci.cancel();
    }
}
