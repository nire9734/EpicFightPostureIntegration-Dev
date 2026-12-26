package dev.nire9734.epicfightposture.neoforge.mixin;

import dev.nire9734.epicfightposture.ExecutionMotionTrace;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import yesman.epicfight.api.animation.types.ActionAnimation;
import yesman.epicfight.api.animation.types.DynamicAnimation;
import yesman.epicfight.api.asset.AssetAccessor;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

@Mixin(value = ActionAnimation.class, remap = false)
public abstract class ExecutionMoveRequestMixin {
    @Inject(method = "getCoordVector", at = @At("RETURN"), require = 0)
    private void efpi$observeExecutionMove(LivingEntityPatch<?> patch, AssetAccessor<? extends DynamicAnimation> animation,
                                           CallbackInfoReturnable<Vec3> cir) {
        ExecutionMotionTrace.nativeMoveRequest(patch, cir.getReturnValue());
    }
}
