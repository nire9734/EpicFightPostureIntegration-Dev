package dev.nire9734.epicfightposture.compat.humanoid.client;

import dev.nire9734.epicfightposture.PostureServerConfig;
import com.mojang.logging.LogUtils;
import dev.nire9734.epicfightposture.compat.humanoid.HumanoidEnvironmentFingerprint;
import dev.nire9734.epicfightposture.compat.humanoid.HumanoidJointPositions;
import dev.nire9734.epicfightposture.compat.humanoid.RendererDiscoveryUpload;
import dev.nire9734.epicfightposture.compat.humanoid.VanillaHumanoidCompat;
import dev.nire9734.epicfightposture.compat.profile.BodyProfileContracts;
import dev.nire9734.epicfightposture.compat.profile.BodyProfileKind;
import dev.nire9734.epicfightposture.compat.profile.ModelBackendKind;
import dev.nire9734.epicfightposture.network.BridgeNetwork;
import dev.nire9734.epicfightposture.network.HumanoidDiscoveryUploadPacket;
import dev.nire9734.epicfightposture.network.HumanoidDiscoveryRefreshPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.SpiderModel;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import org.slf4j.Logger;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Client-only renderer inspection used by local auto-compat and dedicated-server reports. */
public final class HumanoidClientDiscovery {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static volatile ScanSnapshot serverReportSnapshot = ScanSnapshot.empty();

    public static ScanSnapshot scanCurrent() {
        return scan(Minecraft.getInstance().getEntityRenderDispatcher().renderers);
    }

    public static ScanSnapshot scan(Map<EntityType<?>, EntityRenderer<?>> renderers) {
        if (!PostureServerConfig.isLocalAutomaticCompatibilityEnabled()) return ScanSnapshot.empty();
        Set<ResourceLocation> inspected = new HashSet<>();
        Set<ResourceLocation> vanillaHumanoid = new HashSet<>();
        Set<ResourceLocation> vanillaSpider = new HashSet<>();
        Set<EntityType<?>> vanillaHumanoidTypes = new HashSet<>();
        Set<EntityType<?>> vanillaSpiderTypes = new HashSet<>();

        for (Map.Entry<EntityType<?>, EntityRenderer<?>> entry : renderers.entrySet()) {
            EntityType<?> entityType = entry.getKey();
            EntityRenderer<?> renderer = entry.getValue();
            if (entityType == null || entityType == EntityType.PLAYER
                    || !(renderer instanceof LivingEntityRenderer<?, ?> livingRenderer)) {
                continue;
            }

            ResourceLocation id = EntityType.getKey(entityType);
            if (id == null || PostureServerConfig.isLocalSafetyExcluded(id)) {
                continue;
            }

            inspected.add(id);
            Object model = livingRenderer.getModel();
            if (model instanceof HumanoidModel<?>
                    && BodyProfileContracts.classify(ModelBackendKind.VANILLA_HUMANOID_MODEL, BodyProfileKind.HUMANOID).accepted()) {
                vanillaHumanoid.add(id);
                vanillaHumanoidTypes.add(entityType);
            } else if (model instanceof SpiderModel<?>
                    && BodyProfileContracts.classify(ModelBackendKind.VANILLA_SPIDER_MODEL, BodyProfileKind.SPIDER).accepted()) {
                vanillaSpider.add(id);
                vanillaSpiderTypes.add(entityType);
            }
        }

        HumanoidBackendRegistry.ScanResult extendedScan = HumanoidBackendRegistry.scan(renderers);
        inspected.addAll(extendedScan.inspected());
        Set<ResourceLocation> extendedHumanoid = new HashSet<>(extendedScan.compatible());
        Set<EntityType<?>> extendedHumanoidTypes = new HashSet<>(extendedScan.compatibleTypes());

        // Native Epic Fight patches and patches supplied by other mods already own
        // their armature/renderer contract. They are not automatic-compat targets
        // and must not be reported as unsupported either, otherwise mixed reports
        // can create false dedicated-server conflicts.
        Set<ResourceLocation> externallyPatched = VanillaHumanoidCompat.externallyPatchedIds();
        if (!externallyPatched.isEmpty()) {
            inspected.removeAll(externallyPatched);
            vanillaHumanoid.removeAll(externallyPatched);
            extendedHumanoid.removeAll(externallyPatched);
            vanillaSpider.removeAll(externallyPatched);
            vanillaHumanoidTypes.removeIf(type -> externallyPatched.contains(EntityType.getKey(type)));
            extendedHumanoidTypes.removeIf(type -> externallyPatched.contains(EntityType.getKey(type)));
            vanillaSpiderTypes.removeIf(type -> externallyPatched.contains(EntityType.getKey(type)));
        }

        Set<ResourceLocation> ambiguous = new HashSet<>();
        collectOverlap(ambiguous, vanillaHumanoid, extendedHumanoid);
        collectOverlap(ambiguous, vanillaHumanoid, vanillaSpider);
        collectOverlap(ambiguous, extendedHumanoid, vanillaSpider);
        if (!ambiguous.isEmpty()) {
            vanillaHumanoid.removeAll(ambiguous);
            extendedHumanoid.removeAll(ambiguous);
            vanillaSpider.removeAll(ambiguous);
            vanillaHumanoidTypes.removeIf(type -> ambiguous.contains(EntityType.getKey(type)));
            extendedHumanoidTypes.removeIf(type -> ambiguous.contains(EntityType.getKey(type)));
            vanillaSpiderTypes.removeIf(type -> ambiguous.contains(EntityType.getKey(type)));
        }

        return new ScanSnapshot(
                Set.copyOf(inspected),
                Set.copyOf(vanillaHumanoid),
                Set.copyOf(extendedHumanoid),
                Set.copyOf(vanillaSpider),
                Set.copyOf(vanillaHumanoidTypes),
                Set.copyOf(extendedHumanoidTypes),
                Set.copyOf(vanillaSpiderTypes)
        );
    }

    /**
     * Stores the renderer targets that actually passed client-side preparation.
     * Dedicated-server login reports reuse this immutable snapshot rather than
     * rerunning model conversion and mutating live renderer/model state.
     */
    public static void updateServerReportSnapshot(ScanSnapshot snapshot) {
        serverReportSnapshot = snapshot == null ? ScanSnapshot.empty() : snapshot;
    }

    /** Called only after the renderer reload has prepared its new validated snapshot. */
    public static void requestServerRescanAfterReload() {
        if (!PostureServerConfig.isLocalAutomaticCompatibilityEnabled()) return;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.getConnection() != null && !minecraft.hasSingleplayerServer()) {
            BridgeNetwork.sendToServer(new HumanoidDiscoveryRefreshPacket());
        }
    }

    public static void handleServerRequest(UUID nonce) {
        if (!PostureServerConfig.isLocalAutomaticCompatibilityEnabled()) return;
        ScanSnapshot scan = serverReportSnapshot;
        Map<ResourceLocation, HumanoidJointPositions> scaledSkeletons = withMeasuredRenderScales(scan.extendedSkeletons());
        String fingerprint = HumanoidEnvironmentFingerprint.current();
        List<RendererDiscoveryUpload.Chunk<ResourceLocation>> chunks;
        try {
            chunks = RendererDiscoveryUpload.split(scan.inspected(), scan.vanillaHumanoid(),
                    scan.extendedHumanoid(), scan.vanillaSpider(), scaledSkeletons,
                    ResourceLocation::toString, RendererDiscoveryUpload.CHUNK_ID_BYTE_BUDGET);
        } catch (IllegalArgumentException tooLarge) {
            LOGGER.warn("EFPI could not send its renderer discovery report: {}", tooLarge.getMessage());
            return;
        }
        for (RendererDiscoveryUpload.Chunk<ResourceLocation> chunk : chunks) {
            BridgeNetwork.sendToServer(new HumanoidDiscoveryUploadPacket(nonce, fingerprint, chunk));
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
        var renderers = mc.getEntityRenderDispatcher().renderers;
        Map<ResourceLocation, HumanoidJointPositions> result = new java.util.HashMap<>(skeletons.size() * 2 + 1);
        for (Map.Entry<ResourceLocation, HumanoidJointPositions> entry : skeletons.entrySet()) {
            ResourceLocation id = entry.getKey();
            HumanoidJointPositions pos = entry.getValue();
            EntityType<?> type = net.minecraftforge.registries.ForgeRegistries.ENTITY_TYPES.getValue(id);
            EntityRenderer<?> renderer = type == null ? null : renderers.get(type);
            if (type != null && renderer instanceof LivingEntityRenderer<?, ?> livingRenderer
                    && livingRenderer instanceof dev.nire9734.epicfightposture.mixin.client.LivingEntityRendererScaleInvoker invoker) {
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

    private static void collectOverlap(
            Set<ResourceLocation> target,
            Set<ResourceLocation> first,
            Set<ResourceLocation> second) {
        Set<ResourceLocation> overlap = new HashSet<>(first);
        overlap.retainAll(second);
        target.addAll(overlap);
    }

    public record ScanSnapshot(
            Set<ResourceLocation> inspected,
            Set<ResourceLocation> vanillaHumanoid,
            Set<ResourceLocation> extendedHumanoid,
            Set<ResourceLocation> vanillaSpider,
            Set<EntityType<?>> vanillaHumanoidTypes,
            Set<EntityType<?>> extendedHumanoidTypes,
            Set<EntityType<?>> vanillaSpiderTypes,
            Map<ResourceLocation, HumanoidJointPositions> extendedSkeletons) {
        public ScanSnapshot(
                Set<ResourceLocation> inspected,
                Set<ResourceLocation> vanillaHumanoid,
                Set<ResourceLocation> extendedHumanoid,
                Set<ResourceLocation> vanillaSpider,
                Set<EntityType<?>> vanillaHumanoidTypes,
                Set<EntityType<?>> extendedHumanoidTypes,
                Set<EntityType<?>> vanillaSpiderTypes) {
            this(inspected, vanillaHumanoid, extendedHumanoid, vanillaSpider,
                    vanillaHumanoidTypes, extendedHumanoidTypes, vanillaSpiderTypes, Map.of());
        }

        public ScanSnapshot {
            inspected = inspected == null ? Set.of() : Set.copyOf(inspected);
            vanillaHumanoid = vanillaHumanoid == null ? Set.of() : Set.copyOf(vanillaHumanoid);
            extendedHumanoid = extendedHumanoid == null ? Set.of() : Set.copyOf(extendedHumanoid);
            vanillaSpider = vanillaSpider == null ? Set.of() : Set.copyOf(vanillaSpider);
            vanillaHumanoidTypes = vanillaHumanoidTypes == null ? Set.of() : Set.copyOf(vanillaHumanoidTypes);
            extendedHumanoidTypes = extendedHumanoidTypes == null ? Set.of() : Set.copyOf(extendedHumanoidTypes);
            vanillaSpiderTypes = vanillaSpiderTypes == null ? Set.of() : Set.copyOf(vanillaSpiderTypes);
            extendedSkeletons = extendedSkeletons == null || extendedSkeletons.isEmpty()
                    ? Map.of() : Map.copyOf(extendedSkeletons);
        }

        public Set<ResourceLocation> humanoid() {
            Set<ResourceLocation> combined = new HashSet<>(vanillaHumanoid);
            combined.addAll(extendedHumanoid);
            return Set.copyOf(combined);
        }

        public Set<ResourceLocation> automaticTargets() {
            Set<ResourceLocation> combined = new HashSet<>(humanoid());
            combined.addAll(vanillaSpider);
            return Set.copyOf(combined);
        }

        public static ScanSnapshot empty() {
            return new ScanSnapshot(Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), Set.of());
        }
    }

    private HumanoidClientDiscovery() {
    }
}
