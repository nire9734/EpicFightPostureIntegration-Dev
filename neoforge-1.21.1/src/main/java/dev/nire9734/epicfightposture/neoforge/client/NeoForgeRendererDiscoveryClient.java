package dev.nire9734.epicfightposture.neoforge.client;
import com.mojang.logging.LogUtils;
import java.util.List;
import java.util.Map;
import java.util.Set;
import dev.nire9734.epicfightposture.compat.humanoid.HumanoidJointPositions;
import dev.nire9734.epicfightposture.compat.humanoid.RendererDiscoveryUpload;
import dev.nire9734.epicfightposture.neoforge.NeoForgeServerSettings;
import dev.nire9734.epicfightposture.neoforge.discovery.NeoForgeEnvironmentFingerprint;
import dev.nire9734.epicfightposture.neoforge.discovery.NeoForgeRendererScanReport;
import dev.nire9734.epicfightposture.neoforge.discovery.NeoForgeRendererRescanRequest;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;
import org.slf4j.Logger;

/** Last verified scan shared only with an authorized server request. */
public final class NeoForgeRendererDiscoveryClient {
    private static final Logger LOGGER = LogUtils.getLogger();
    private record Snapshot(Set<ResourceLocation> inspected, Set<ResourceLocation> vanilla,
                            Set<ResourceLocation> extended, Set<ResourceLocation> spiders,
                            Map<ResourceLocation, HumanoidJointPositions> skeletons) {
        private Snapshot {
            inspected = Set.copyOf(inspected);
            vanilla = Set.copyOf(vanilla);
            extended = Set.copyOf(extended);
            spiders = Set.copyOf(spiders);
            skeletons = skeletons == null || skeletons.isEmpty() ? Map.of() : Map.copyOf(skeletons);
        }
    }
    private static volatile Snapshot lastScan = new Snapshot(Set.of(), Set.of(), Set.of(), Set.of(), Map.of());

    public static void record(Set<ResourceLocation> inspected, Set<ResourceLocation> vanilla,
                              Set<ResourceLocation> extended, Set<ResourceLocation> spiders) {
        record(inspected, vanilla, extended, spiders, Map.of());
    }

    public static void record(Set<ResourceLocation> inspected, Set<ResourceLocation> vanilla,
                              Set<ResourceLocation> extended, Set<ResourceLocation> spiders,
                              Map<ResourceLocation, HumanoidJointPositions> skeletons) {
        lastScan = new Snapshot(inspected, vanilla, extended, spiders, skeletons);
    }
    public static void requestServerRescanAfterReload() {
        if (!NeoForgeServerSettings.isLocalAutomaticCompatibilityEnabled()) return;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.getConnection() != null && !minecraft.hasSingleplayerServer()) {
            PacketDistributor.sendToServer(new NeoForgeRendererRescanRequest());
        }
    }
    public static void replyToServer(java.util.UUID nonce) {
        if (!NeoForgeServerSettings.isLocalAutomaticCompatibilityEnabled()) return;
        Snapshot s = lastScan;
        Map<ResourceLocation, HumanoidJointPositions> scaledSkeletons = withMeasuredRenderScales(s.skeletons());
        String fingerprint = NeoForgeEnvironmentFingerprint.current();
        List<RendererDiscoveryUpload.Chunk<ResourceLocation>> chunks;
        try {
            chunks = RendererDiscoveryUpload.split(s.inspected(), s.vanilla(), s.extended(), s.spiders(),
                    scaledSkeletons, ResourceLocation::toString, RendererDiscoveryUpload.CHUNK_ID_BYTE_BUDGET);
        } catch (IllegalArgumentException tooLarge) {
            LOGGER.warn("EFPI could not send its renderer discovery report: {}", tooLarge.getMessage());
            return;
        }
        for (RendererDiscoveryUpload.Chunk<ResourceLocation> chunk : chunks) {
            PacketDistributor.sendToServer(new NeoForgeRendererScanReport(nonce, fingerprint, chunk));
        }
    }

    /**
     * Measures each LivingEntityRenderer's actual PoseStack.scale(sx, sy, sz) using
     * an un-added temporary client entity so server-side dimension checks compare
     * rendered world proportions instead of unscaled model coordinates.
     */
    private static Map<ResourceLocation, HumanoidJointPositions> withMeasuredRenderScales(
            Map<ResourceLocation, HumanoidJointPositions> skeletons) {
        if (skeletons == null || skeletons.isEmpty()) {
            return Map.of();
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null || mc.getEntityRenderDispatcher() == null) {
            return skeletons;
        }
        var renderers = ((dev.nire9734.epicfightposture.neoforge.mixin.NeoForgeEntityRenderDispatcherAccessor)
                (Object) mc.getEntityRenderDispatcher()).efpi$getRenderers();
        Map<ResourceLocation, HumanoidJointPositions> result = new java.util.HashMap<>(skeletons.size() * 2 + 1);
        for (Map.Entry<ResourceLocation, HumanoidJointPositions> entry : skeletons.entrySet()) {
            ResourceLocation id = entry.getKey();
            HumanoidJointPositions pos = entry.getValue();
            var type = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
            var renderer = type == null ? null : renderers.get(type);
            if (type != null && renderer instanceof net.minecraft.client.renderer.entity.LivingEntityRenderer<?, ?> livingRenderer
                    && livingRenderer instanceof dev.nire9734.epicfightposture.neoforge.mixin.NeoForgeLivingRendererScaleInvoker invoker) {
                net.minecraft.world.entity.Entity temp = null;
                try {
                    temp = type.create(mc.level);
                    if (temp instanceof net.minecraft.world.entity.LivingEntity living) {
                        var stack = new com.mojang.blaze3d.vertex.PoseStack();
                        invoker.efpi$invokeScale(living, stack, 0.0F);
                        var scale = stack.last().pose().getScale(new org.joml.Vector3f());
                        if (HumanoidJointPositions.isValidRenderScale(scale.x)
                                && HumanoidJointPositions.isValidRenderScale(scale.y)
                                && HumanoidJointPositions.isValidRenderScale(scale.z)) {
                            pos = pos.withRenderScale(scale.x, scale.y, scale.z);
                        }
                    }
                } catch (Throwable ignored) {
                    LOGGER.debug("EFPI kept unit render scale for {} after scale probe failed", id);
                } finally {
                    if (temp != null) {
                        try { temp.discard(); } catch (Throwable ignored) {}
                    }
                }
            }
            result.put(id, pos);
        }
        return Map.copyOf(result);
    }
    private NeoForgeRendererDiscoveryClient() {}
}
