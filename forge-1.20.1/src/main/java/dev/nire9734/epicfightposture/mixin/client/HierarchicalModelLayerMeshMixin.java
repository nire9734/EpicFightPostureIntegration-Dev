package dev.nire9734.epicfightposture.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.nire9734.epicfightposture.compat.humanoid.client.LionfishPrimaryModelLayerBridge;
import dev.nire9734.epicfightposture.compat.humanoid.client.SpecialRenderHooks;
import net.minecraft.client.model.HierarchicalModel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Reuses the prepared per-vertex SkinnedMesh when a source RenderLayer redraws
 * the exact same HierarchicalModel (e.g. emissive/eyes/glow layers), avoiding
 * divergence between the skinned body mesh and rigid per-ModelPart replay.
 */
@Mixin(HierarchicalModel.class)
public abstract class HierarchicalModelLayerMeshMixin {
    @Inject(method = "renderToBuffer", at = @At("HEAD"), cancellable = true)
    private void efpi$reuseSkinnedLayerMesh(
            PoseStack poseStack,
            VertexConsumer vertexConsumer,
            int packedLight,
            int packedOverlay,
            float red,
            float green,
            float blue,
            float alpha,
            CallbackInfo ci) {
        if (!SpecialRenderHooks.isLayerReplayActive()) {
            return;
        }
        if (LionfishPrimaryModelLayerBridge.renderIfPresent(
                this,
                poseStack,
                vertexConsumer,
                packedLight,
                packedOverlay,
                red,
                green,
                blue,
                alpha)) {
            ci.cancel();
        }
    }
}
