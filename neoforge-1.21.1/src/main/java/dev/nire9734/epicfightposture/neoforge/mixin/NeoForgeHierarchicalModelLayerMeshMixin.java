package dev.nire9734.epicfightposture.neoforge.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.nire9734.epicfightposture.compat.humanoid.client.LionfishPrimaryModelLayerBridge;
import dev.nire9734.epicfightposture.neoforge.compat.models.NeoForgeLayerColor;
import dev.nire9734.epicfightposture.neoforge.compat.models.NeoForgeSpecialRenderHooks;
import net.minecraft.client.model.HierarchicalModel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Reuses the prepared per-vertex SkinnedMesh when a source RenderLayer redraws
 * the exact same HierarchicalModel on Minecraft 1.21.1 (packed ARGB int).
 */
@Mixin(HierarchicalModel.class)
public abstract class NeoForgeHierarchicalModelLayerMeshMixin {
    @Inject(method = "renderToBuffer", at = @At("HEAD"), cancellable = true)
    private void efpi$reuseSkinnedLayerMesh(
            PoseStack poseStack,
            VertexConsumer vertexConsumer,
            int packedLight,
            int packedOverlay,
            int color,
            CallbackInfo ci) {
        if (!NeoForgeSpecialRenderHooks.isLayerReplayActive()) {
            return;
        }
        NeoForgeLayerColor argb = NeoForgeLayerColor.fromArgb(color);
        if (LionfishPrimaryModelLayerBridge.renderIfPresent(
                this,
                poseStack,
                vertexConsumer,
                packedLight,
                packedOverlay,
                argb.red(),
                argb.green(),
                argb.blue(),
                argb.alpha())) {
            ci.cancel();
        }
    }
}
