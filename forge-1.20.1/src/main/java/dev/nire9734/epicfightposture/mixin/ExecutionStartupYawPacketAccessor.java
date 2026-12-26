package dev.nire9734.epicfightposture.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import yesman.epicfight.network.client.CPModifyEntityModelYRot;

@Mixin(value = CPModifyEntityModelYRot.class, remap = false)
public interface ExecutionStartupYawPacketAccessor {
    @Accessor("modelYRot") float efpi$modelYRot();
    @Accessor("disable") boolean efpi$disable();
}
