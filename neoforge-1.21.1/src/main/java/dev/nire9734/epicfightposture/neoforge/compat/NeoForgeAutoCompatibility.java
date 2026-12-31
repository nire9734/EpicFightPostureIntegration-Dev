package dev.nire9734.epicfightposture.neoforge.compat;

import com.mojang.logging.LogUtils;
import dev.nire9734.epicfightposture.AutomaticPatchSafety;
import dev.nire9734.epicfightposture.ExecutionTaskState;
import dev.nire9734.epicfightposture.ExecutionVictimProtection;
import dev.nire9734.epicfightposture.MoreHitboxesMultipartCompatibility;
import dev.nire9734.epicfightposture.PatchAdmissionDiagnostics;
import dev.nire9734.epicfightposture.compat.humanoid.HumanoidJointPositions;
import dev.nire9734.epicfightposture.compat.humanoid.RendererDiscoveryRuntime;
import dev.nire9734.epicfightposture.compat.humanoid.RendererDiscoveryStore;
import dev.nire9734.epicfightposture.compat.humanoid.SyncedArmatureState;
import dev.nire9734.epicfightposture.compat.humanoid.SyncedArmatureStatus;
import dev.nire9734.epicfightposture.compat.humanoid.runtime.epicfight.SyncedArmatureValidator;
import dev.nire9734.epicfightposture.neoforge.NeoForgeServerSettings;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.LivingEntity;
import org.slf4j.Logger;
import yesman.epicfight.api.event.EpicFightEventHooks;
import yesman.epicfight.api.event.types.registry.EntityPatchRegistryEvent;
import yesman.epicfight.gameasset.Armatures;
import yesman.epicfight.api.asset.AssetAccessor;
import yesman.epicfight.api.model.Armature;
import yesman.epicfight.world.capabilities.provider.CommonEntityPatchProvider;

import java.lang.reflect.Field;
import java.util.Map;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.HashSet;
import java.util.HashMap;
import java.util.Collections;
import java.util.function.Function;
import net.minecraft.world.entity.Entity;
import yesman.epicfight.world.capabilities.entitypatch.EntityPatch;
import dev.nire9734.epicfightposture.neoforge.discovery.NeoForgeRendererDiscoveryServer;
import dev.nire9734.epicfightposture.compat.humanoid.RendererDiscoveryReportProcessor;


/**
 * Low-priority ownership-aware Epic Fight 21.17 registry extension.
 *
 * Verified client renderers and trusted operator reports expand this registry
 * without taking ownership of existing Epic Fight or datapack providers.
 */
public final class NeoForgeAutoCompatibility {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Set<EntityType<?>> OWNED = new HashSet<>();
    private static final Set<EntityType<?>> SPIDER_OWNED = new HashSet<>();
    private static final Set<EntityType<?>> RUNTIME_REJECTED = new HashSet<>();
    private static final Set<EntityType<?>> EXTERNALLY_PATCHED = new HashSet<>();
    /** Dedicated-server registrations requiring a currently conflict-free OP observation. */
    private static final Map<EntityType<?>, RendererDiscoveryRuntime.Kind> TRUSTED_DEDICATED = new IdentityHashMap<>();
    // Exact factories installed by EFPI, retained across integrated-server
    // world switches. This distinguishes our patches from addon replacements.
    private static final Map<EntityType<?>, Set<Object>> PREVIOUS_FACTORIES = new IdentityHashMap<>();
    private static final Map<EntityType<?>, AssetAccessor<? extends Armature>> RUNTIME_ARMATURES = new IdentityHashMap<>();
    private static final Map<EntityType<?>, String> RUNTIME_ARMATURE_HASHES = new IdentityHashMap<>();
    private static final SyncedArmatureState ARMATURE_STATE = new SyncedArmatureState();
    private static volatile boolean localServerRunning;

    public static void setLocalServerRunning(boolean running) {
        localServerRunning = running;
    }
    private static final ClassValue<Boolean> STRUCTURAL_MULTIPART = new ClassValue<>() {
        @Override protected Boolean computeValue(Class<?> type) {
            return MoreHitboxesMultipartCompatibility.hasCustomMultipartContract(type, Entity.class, Mob.class);
        }
    };
    private static boolean subscribed;

    public static synchronized void register() {
        if (subscribed) return;
        subscribed = true;
        EpicFightEventHooks.Registry.ENTITY_PATCH.registerEvent(
                NeoForgeAutoCompatibility::onPatchRegistry,
                "epicfight_posture_integration:auto_compatibility", -10000);
    }

    @SuppressWarnings("deprecation")
    private static synchronized void onPatchRegistry(EntityPatchRegistryEvent event) {
        if (FMLEnvironment.dist == Dist.DEDICATED_SERVER) {
            RendererDiscoveryReportProcessor.invalidateRuntimeValidation();
        }
        Set<EntityType<?>> previousOwned = new HashSet<>(OWNED);
        Set<EntityType<?>> previousSpiders = new HashSet<>(SPIDER_OWNED);
        Set<EntityType<?>> previousRejected = new HashSet<>(RUNTIME_REJECTED);
        Map<EntityType<?>, RendererDiscoveryRuntime.Kind> previousTrusted =
                new IdentityHashMap<>(TRUSTED_DEDICATED);
        OWNED.clear();
        SPIDER_OWNED.clear();
        RUNTIME_REJECTED.clear();
        EXTERNALLY_PATCHED.clear();
        TRUSTED_DEDICATED.clear();
        EXTERNALLY_PATCHED.addAll(event.getTypeEntry().keySet());
        for (EntityType<?> type : previousOwned) {
            if (isOurFactory(type, event.getTypeEntry().get(type))) {
                OWNED.add(type);
                if (previousSpiders.contains(type)) SPIDER_OWNED.add(type);
                selectRig(type, SPIDER_OWNED.contains(type) ? Armatures.SPIDER
                        : RUNTIME_ARMATURES.getOrDefault(type, Armatures.BIPED));
                if (previousTrusted.containsKey(type)) {
                    TRUSTED_DEDICATED.put(type, previousTrusted.get(type));
                }
                EXTERNALLY_PATCHED.remove(type);
            } else {
                // Self-audit fix #7: clear stale armature tracking when ownership is lost.
                ResourceLocation lostId = BuiltInRegistries.ENTITY_TYPE.getKey(type);
                RUNTIME_ARMATURES.remove(type);
                RUNTIME_ARMATURE_HASHES.remove(type);
                if (lostId != null) {
                    ARMATURE_STATE.clear(lostId);
                    broadcastRemove(net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer(), lostId);
                }
            }
        }
        if (!NeoForgeServerSettings.hasRegistryCandidates()) return;

        // Respect datapack-owned providers even if they are not exposed by
        // getTypeEntry(). Failure to inspect ownership disables this feature.
        Map<?, ?> datapackOverrides;
        try {
            Field field = CommonEntityPatchProvider.class.getDeclaredField("datapackCapabilities");
            field.setAccessible(true);
            Object value = field.get(CommonEntityPatchProvider.INSTANCE);
            if (!(value instanceof Map<?, ?> map)) {
                LOGGER.warn("EFPI NeoForge compatibility disabled: datapack provider registry is not a Map");
                return;
            }
            datapackOverrides = map;
        } catch (ReflectiveOperationException | RuntimeException exception) {
            LOGGER.warn("EFPI NeoForge compatibility disabled: cannot inspect existing datapack patch ownership",
                    exception);
            return;
        }

        // A new integrated-server world may dispatch this registry event
        // without dispatching another client renderer scan. Retain previously
        // verified targets so the client login hook can restore missing
        // physical providers. Never retain one taken over by an addon.
        for (EntityType<?> type : previousOwned) {
            if (OWNED.contains(type) || event.getTypeEntry().containsKey(type)
                    || datapackOverrides.containsKey(type)
                    || !NeoForgeServerSettings.canRegister(BuiltInRegistries.ENTITY_TYPE.getKey(type))
                    || isLocallyExcluded(BuiltInRegistries.ENTITY_TYPE.getKey(type))) continue;
            try {
                Map<EntityType<?>, Function<Entity, EntityPatch<?>>> providers = providerMap("capabilities");
                if (providers == null || (providers.containsKey(type)
                        && !isOurFactory(type, providers.get(type)))) continue;
                OWNED.add(type);
                if (previousSpiders.contains(type)) SPIDER_OWNED.add(type);
                selectRig(type, SPIDER_OWNED.contains(type) ? Armatures.SPIDER
                        : RUNTIME_ARMATURES.getOrDefault(type, Armatures.BIPED));
                if (previousTrusted.containsKey(type)) {
                    TRUSTED_DEDICATED.put(type, previousTrusted.get(type));
                }
            } catch (ReflectiveOperationException | RuntimeException exception) {
                LOGGER.debug("EFPI could not preserve renderer patch ownership for {}", type, exception);
            }
        }

        // These two models use the normal humanoid skeletal layout in vanilla
        // 1.21.1; they are not in Epic Fight's built-in patch registration list.
        registerCandidate(event, EntityType.BOGGED, datapackOverrides);
        registerCandidate(event, EntityType.GIANT, datapackOverrides);
        // These are previous-start, conflict-free observations from a
        // permissioned operator; the model is not inferred on the server.
        java.util.Set<ResourceLocation> approved = new java.util.HashSet<>();
        approved.addAll(NeoForgeRendererDiscoveryServer.activeHumanoids());
        approved.addAll(NeoForgeRendererDiscoveryServer.activeExtended());
        approved.addAll(NeoForgeRendererDiscoveryServer.activeSpiders());
        for (ResourceLocation id : approved) {
            EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
            if (type == null || type == EntityType.PLAYER
                    || OWNED.contains(type) || EXTERNALLY_PATCHED.contains(type)
                    || event.getTypeEntry().containsKey(type) || datapackOverrides.containsKey(type)
                    || !NeoForgeServerSettings.canRegister(id)
                    || isLocallyExcluded(id)) continue;
            try {
                boolean spider = NeoForgeRendererDiscoveryServer.activeSpiders().contains(id);
                if (spider) {
                    Armatures.registerEntityTypeArmature(type, Armatures.SPIDER);
                    event.getTypeEntry().put(type, entity -> entity instanceof LivingEntity mob
                            && isSafePatchTarget(mob)
                            ? new NeoForgeLightweightSpiderPatch<>(mob) : null);
                    SPIDER_OWNED.add(type);
                } else {
                    AssetAccessor<? extends Armature> selected = Armatures.BIPED;
                    if (FMLEnvironment.dist == Dist.DEDICATED_SERVER
                            && NeoForgeRendererDiscoveryServer.activeExtended().contains(id)) {
                        HumanoidJointPositions synced = RendererDiscoveryStore.approvedSkeleton(id);
                        if (synced != null) {
                            var dims = type.getDimensions();
                            String dimErr = synced.validateForEntity(dims.width(), dims.height());
                            if (dimErr == null) {
                                var built = SyncedArmatureValidator.buildAndValidate(id, synced, Armatures.BIPED.get());
                                if (built.valid()) {
                                    selected = built.accessor();
                                    RUNTIME_ARMATURES.put(type, selected);
                                    RUNTIME_ARMATURE_HASHES.put(type, built.hash());
                                    ARMATURE_STATE.recordApplied(id, built.hash(), synced);
                                    ARMATURE_STATE.recordContractHash(id,
                                            SyncedArmatureValidator.contractOf(built.armature()).contractHash());
                                    LOGGER.info("EFPI synced armature restored side=SERVER id={} hash={} gen={} joints={}",
                                            id, built.hash(), ARMATURE_STATE.generation(id), HumanoidJointPositions.JOINT_COUNT);
                                } else {
                                    ARMATURE_STATE.recordRejectedInvalid(id, false, built.error());
                                    LOGGER.warn("EFPI rejected NeoForge persisted synced armature for {}: {}", id, built.error());
                                }
                            } else {
                                ARMATURE_STATE.recordRejectedInvalid(id, false, dimErr);
                                LOGGER.warn("EFPI rejected NeoForge persisted synced armature for {}: {}", id, dimErr);
                            }
                        } else if (RendererDiscoveryStore.skeletonConflicts().contains(id)) {
                            ARMATURE_STATE.recordWithheldConflict(id, false, "persisted_conflict");
                        } else {
                            ARMATURE_STATE.recordApplied(id, "canonical", null);
                            ARMATURE_STATE.recordContractHash(id,
                                    SyncedArmatureValidator.contractOf(Armatures.BIPED.get()).contractHash());
                        }
                    }
                    Armatures.registerEntityTypeArmature(type, selected);
                    event.getTypeEntry().put(type, entity -> entity instanceof LivingEntity mob
                            && isSafePatchTarget(mob)
                            ? new NeoForgeLightweightHumanoidPatch<>(mob) : null);
                    rememberFactory(type, event.getTypeEntry().get(type));
                    OWNED.add(type);
                    selectRig(type, selected);
                }
                if (spider) {
                    rememberFactory(type, event.getTypeEntry().get(type));
                    OWNED.add(type);
                    selectRig(type, Armatures.SPIDER);
                }
                if (FMLEnvironment.dist == Dist.DEDICATED_SERVER) {
                    TRUSTED_DEDICATED.put(type, spider ? RendererDiscoveryRuntime.Kind.VANILLA_SPIDER
                            : NeoForgeRendererDiscoveryServer.activeExtended().contains(id)
                                ? RendererDiscoveryRuntime.Kind.EXTENDED_HUMANOID
                                : RendererDiscoveryRuntime.Kind.VANILLA_HUMANOID);
                }
                LOGGER.info("EFPI activated trusted dedicated-server {} renderer target {}",
                        spider ? "spider" : "humanoid", id);
            } catch (RuntimeException | LinkageError exception) {
                event.getTypeEntry().remove(type);
                OWNED.remove(type);
                SPIDER_OWNED.remove(type);
                TRUSTED_DEDICATED.remove(type);
                LOGGER.warn("EFPI skipped unsafe trusted compatibility target {}", id, exception);
            }
        }
        RUNTIME_REJECTED.addAll(previousRejected);
        LOGGER.info("EFPI registered {} NeoForge automatic compatibility target(s)", OWNED.size());
    }

    @SuppressWarnings("deprecation")
    private static <T extends Mob> void registerCandidate(EntityPatchRegistryEvent event,
                                                           EntityType<T> type, Map<?, ?> overrides) {
        ResourceLocation id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
        if (!NeoForgeServerSettings.canRegister(id) || isLocallyExcluded(id)) return;
        if (event.getTypeEntry().containsKey(type) || overrides.containsKey(type)) {
            LOGGER.debug("EFPI skipped {} because another Epic Fight patch already owns it", id);
            return;
        }
        try {
            Armatures.registerEntityTypeArmature(type, Armatures.BIPED);
            event.getTypeEntry().put(type, entity -> entity instanceof LivingEntity mob
                    && isSafePatchTarget(mob)
                    ? new NeoForgeLightweightHumanoidPatch<>(mob) : null);
            rememberFactory(type, event.getTypeEntry().get(type));
            OWNED.add(type);
            selectRig(type, Armatures.BIPED);
            LOGGER.debug("EFPI registered non-invasive NeoForge compatibility for {}", id);
        } catch (RuntimeException | LinkageError exception) {
            event.getTypeEntry().remove(type);
            OWNED.remove(type);
            LOGGER.warn("EFPI skipped unsafe automatic compatibility target {}", id, exception);
        }
    }

    /** Hot-disable the EFPI-owned patch when config/blacklist changes. */
    public static synchronized boolean isEnabled(EntityType<?> type) {
        ResourceLocation id = type == null ? null : BuiltInRegistries.ENTITY_TYPE.getKey(type);
        return isOwnedByEfpi(type) && !RUNTIME_REJECTED.contains(type) && !CLIENT_PENDING.contains(type)
                && !isLocallyExcluded(id)
                && (FMLEnvironment.dist != Dist.DEDICATED_SERVER
                    || !TRUSTED_DEDICATED.containsKey(type)
                    || RendererDiscoveryStore.isRuntimeApproved(id, TRUSTED_DEDICATED.get(type)))
                && NeoForgeServerSettings.allows(id);
    }

    /** Applies an authenticated, conflict-free discovery on the server without replacing addon patches. */
    public static synchronized boolean registerTrustedDedicatedTarget(
            ResourceLocation id, RendererDiscoveryRuntime.Kind kind) {
        return registerTrustedDedicatedTarget(null, id, kind);
    }

    /**
     * Dedicated-server activation with validated 17-joint synced armature support
     * and combat-active overwrite protection.
     */
    public static synchronized boolean registerTrustedDedicatedTarget(
            MinecraftServer server, ResourceLocation id, RendererDiscoveryRuntime.Kind kind) {
        if (FMLEnvironment.dist != Dist.DEDICATED_SERVER || id == null || kind == null
                || !RendererDiscoveryStore.isRuntimeApproved(id, kind)
                || !NeoForgeServerSettings.canRegister(id)) return false;
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
        if (type == null || type == EntityType.PLAYER) return false;
        RendererDiscoveryRuntime.Kind previous = TRUSTED_DEDICATED.get(type);
        if (previous != null && previous != kind) return false;
        if (kind == RendererDiscoveryRuntime.Kind.VANILLA_SPIDER) {
            boolean registered = registerVerifiedRuntimeSpider(type);
            if (registered) TRUSTED_DEDICATED.put(type, kind);
            return registered;
        }

        AssetAccessor<? extends Armature> armatureOverride = null;
        HumanoidJointPositions appliedPositions = null;
        String requestedHash = "canonical";
        if (kind == RendererDiscoveryRuntime.Kind.EXTENDED_HUMANOID) {
            HumanoidJointPositions synced = RendererDiscoveryStore.approvedSkeleton(id);
            if (synced != null) {
                requestedHash = synced.canonicalHash();
                var dims = type.getDimensions();
                String dimErr = synced.validateForEntity(dims.width(), dims.height());
                if (dimErr != null) {
                    LOGGER.warn("EFPI refused NeoForge synced armature for {}: {}", id, dimErr);
                    boolean combatDeferred = server != null && OWNED.contains(type)
                            && hasActiveCombatEntity(server, type);
                    ARMATURE_STATE.recordRejectedInvalid(id, combatDeferred, dimErr);
                    broadcastUpsert(server, id);
                    return false;
                }
                String currentHash = RUNTIME_ARMATURE_HASHES.get(type);
                if (synced.canonicalHash().equals(currentHash)
                        && RUNTIME_ARMATURES.containsKey(type)
                        && isOwnedByEfpi(type)) {
                    armatureOverride = RUNTIME_ARMATURES.get(type);
                    appliedPositions = synced;
                } else if (server != null && OWNED.contains(type)
                        && hasActiveCombatEntity(server, type)) {
                    // M-24: record explicitly as DEFERRED_IN_COMBAT (never as applied success!).
                    ARMATURE_STATE.recordDeferred(id, requestedHash, "active_combat_new_or_updated");
                    broadcastUpsert(server, id);
                    if (PatchAdmissionDiagnostics.first("neo-armature-defer " + id + " " + requestedHash)) {
                        LOGGER.info("EFPI deferred NeoForge synced armature update for {} (requestedHash={} appliedHash={}) while entity is in active combat",
                                id, requestedHash, ARMATURE_STATE.appliedHash(id));
                    }
                    return false;
                } else {
                    var built = SyncedArmatureValidator.buildAndValidate(id, synced, Armatures.BIPED.get());
                    if (!built.valid()) {
                        LOGGER.warn("EFPI refused NeoForge synced armature build for {}: {}", id, built.error());
                        boolean combatDeferred = server != null && OWNED.contains(type)
                                && hasActiveCombatEntity(server, type);
                        ARMATURE_STATE.recordRejectedInvalid(id, combatDeferred, built.error());
                        broadcastUpsert(server, id);
                        return false;
                    }
                    armatureOverride = built.accessor();
                    appliedPositions = synced;
                }
            } else if (RendererDiscoveryStore.skeletonConflicts().contains(id)) {
                // M-25: disqualify follow immediately; defer reverting live Armature if in combat.
                boolean combatDeferred = server != null && RUNTIME_ARMATURES.containsKey(type)
                        && hasActiveCombatEntity(server, type);
                if (combatDeferred) {
                    ARMATURE_STATE.recordWithheldConflict(id, true, "op_skeleton_conflict_or_missing");
                    broadcastUpsert(server, id);
                    if (PatchAdmissionDiagnostics.first("neo-armature-conflict " + id)) {
                        LOGGER.warn("EFPI withheld NeoForge custom armature for {} due to conflicting or missing synced skeletons (deferred=true)", id);
                    }
                    return false;
                }
            } else if (server != null && RUNTIME_ARMATURES.containsKey(type) && hasActiveCombatEntity(server, type)) {
                ARMATURE_STATE.recordDeferred(id, "canonical", "revoke_or_clear_deferred");
                broadcastUpsert(server, id);
                return false;
            }
        }

        boolean registered = registerVerifiedRuntimeHumanoid(type, armatureOverride);
        if (registered) {
            TRUSTED_DEDICATED.put(type, kind);
            if (armatureOverride != null && appliedPositions != null) {
                String targetHash = appliedPositions.canonicalHash();
                String prevHash = RUNTIME_ARMATURE_HASHES.put(type, targetHash);
                var prevEntry = ARMATURE_STATE.entry(id);
                ARMATURE_STATE.recordApplied(id, requestedHash, appliedPositions);
                String contractHash = SyncedArmatureValidator.contractOf(armatureOverride.get()).contractHash();
                ARMATURE_STATE.recordContractHash(id, contractHash);
                if (prevEntry == null || prevEntry.status() != SyncedArmatureState.Status.APPLIED
                        || !targetHash.equals(prevHash)) {
                    broadcastUpsert(server, id);
                }
                if (!targetHash.equals(prevHash)) {
                    LOGGER.info("EFPI synced armature applied side=SERVER id={} hash={} contract={} gen={} joints={}",
                            id, targetHash, contractHash, ARMATURE_STATE.generation(id), HumanoidJointPositions.JOINT_COUNT);
                }
            } else {
                RUNTIME_ARMATURE_HASHES.remove(type);
                if (kind == RendererDiscoveryRuntime.Kind.EXTENDED_HUMANOID) {
                    // Self-audit fix #3: update state ONLY after revert actually succeeded.
                    if (RendererDiscoveryStore.skeletonConflicts().contains(id)) {
                        armatureConflictUpdate(server, id);
                    } else {
                        ARMATURE_STATE.recordApplied(id, "canonical", null);
                        ARMATURE_STATE.recordContractHash(id,
                                SyncedArmatureValidator.contractOf(Armatures.BIPED.get()).contractHash());
                        broadcastUpsert(server, id);
                    }
                }
            }
        }
        return registered;
    }

    private static void armatureConflictUpdate(MinecraftServer server, ResourceLocation id) {
        ARMATURE_STATE.recordWithheldConflict(id, false, "op_skeleton_conflict_or_missing");
        broadcastUpsert(server, id);
        if (PatchAdmissionDiagnostics.first("neo-armature-conflict " + id)) {
            LOGGER.warn("EFPI withheld NeoForge custom armature for {} due to conflicting or missing synced skeletons (deferred=false)", id);
        }
    }

    /**
     * Self-audit fix #1/#2: shared revert path for withdrawn or revoked
     * extended-humanoid targets so Armatures actually reverts to BIPED once
     * combat ends instead of leaving a stale custom rig installed.
     */
    public static synchronized void reconcileWithdrawnArmatures(
            MinecraftServer server,
            Set<ResourceLocation> previousExtended,
            Set<ResourceLocation> currentExtended) {
        if (FMLEnvironment.dist != Dist.DEDICATED_SERVER || previousExtended == null) {
            return;
        }
        for (ResourceLocation id : previousExtended) {
            if (currentExtended != null && currentExtended.contains(id)) {
                continue;
            }
            EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
            if (type == null) {
                ARMATURE_STATE.clear(id);
                continue;
            }
            if (!RUNTIME_ARMATURES.containsKey(type) && !ARMATURE_STATE.hasPendingUpdate(id)
                    && ARMATURE_STATE.status(id) == SyncedArmatureState.Status.CANONICAL) {
                continue;
            }
            revertToCanonicalOrDefer(server, id, type, "report_withdrawn");
        }
    }

    private static boolean revertToCanonicalOrDefer(
            MinecraftServer server, ResourceLocation id, EntityType<?> type, String reason) {
        if (isExternallyPatched(type)) {
            RUNTIME_ARMATURES.remove(type);
            RUNTIME_ARMATURE_HASHES.remove(type);
            ARMATURE_STATE.clear(id);
            broadcastRemove(server, id);
            return false;
        }
        if (server != null && RUNTIME_ARMATURES.containsKey(type) && hasActiveCombatEntity(server, type)) {
            ARMATURE_STATE.recordDeferred(id, "canonical", reason);
            broadcastUpsert(server, id);
            return false;
        }
        if (isOwnedByEfpi(type)) {
            Armatures.registerEntityTypeArmature(type, Armatures.BIPED);
            selectRig(type, Armatures.BIPED);
        }
        RUNTIME_ARMATURES.remove(type);
        RUNTIME_ARMATURE_HASHES.remove(type);
        ARMATURE_STATE.clear(id);
        broadcastRemove(server, id);
        LOGGER.info("EFPI reverted withdrawn NeoForge synced armature to canonical BIPED side=SERVER id={} reason={}", id, reason);
        return true;
    }

    /** M-24: retries deferred Armature updates once entities exit combat (zero cost when idle). */
    public static synchronized void tickPendingArmatureUpdates(MinecraftServer server) {
        if (FMLEnvironment.dist != Dist.DEDICATED_SERVER || server == null
                || !server.isSameThread() || !ARMATURE_STATE.hasAnyPending()) {
            return;
        }
        if (server.getTickCount() % 20 != 0) {
            return;
        }
        for (ResourceLocation id : ARMATURE_STATE.pendingIds()) {
            EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
            if (type == null) {
                ARMATURE_STATE.clear(id);
                continue;
            }
            if (hasActiveCombatEntity(server, type)) {
                continue;
            }
            if (!RendererDiscoveryStore.isRuntimeApproved(id, RendererDiscoveryRuntime.Kind.EXTENDED_HUMANOID)) {
                revertToCanonicalOrDefer(server, id, type, "withdrawn_after_combat");
                dev.nire9734.epicfightposture.neoforge.network.NeoForgePostureSync
                        .removeWithdrawnTypes(server, Set.of(id));
                continue;
            }
            boolean applied = registerTrustedDedicatedTarget(server, id, RendererDiscoveryRuntime.Kind.EXTENDED_HUMANOID);
            if (applied) {
                LOGGER.info("EFPI deferred NeoForge synced armature resolved side=SERVER id={} status={} appliedHash={} gen={}",
                        id, ARMATURE_STATE.status(id), ARMATURE_STATE.appliedHash(id), ARMATURE_STATE.generation(id));
                if (!ARMATURE_STATE.hasPendingUpdate(id)) {
                    NeoForgeExistingPatchRefresh.resyncApprovedType(server, id);
                }
            }
        }
    }

    public static synchronized boolean hasPendingArmatureUpdate(ResourceLocation id) {
        return ARMATURE_STATE.hasPendingUpdate(id);
    }

    /** Full S2C snapshot sent to every joining client (OP and non-OP). */
    public static synchronized SyncedArmatureStatus.Message armatureStatusSnapshot() {
        return ARMATURE_STATE.snapshotMessage();
    }

    /** Size-bounded S2C snapshot packets safe for large modpacks. */
    public static synchronized java.util.List<SyncedArmatureStatus.Message> armatureStatusSnapshots() {
        return ARMATURE_STATE.snapshotMessages();
    }

    private static void broadcastUpsert(MinecraftServer server, ResourceLocation id) {
        if (FMLEnvironment.dist != Dist.DEDICATED_SERVER || server == null || id == null) {
            return;
        }
        net.neoforged.neoforge.network.PacketDistributor.sendToAllPlayers(
                new dev.nire9734.epicfightposture.neoforge.network.SyncedArmatureStatusPayload(
                        ARMATURE_STATE.upsertDelta(id)));
    }

    private static void broadcastRemove(MinecraftServer server, ResourceLocation id) {
        if (FMLEnvironment.dist != Dist.DEDICATED_SERVER || server == null || id == null) {
            return;
        }
        net.neoforged.neoforge.network.PacketDistributor.sendToAllPlayers(
                new dev.nire9734.epicfightposture.neoforge.network.SyncedArmatureStatusPayload(
                        ARMATURE_STATE.removeDelta(id)));
    }

    /** Returns the current authoritative approval generation for this type. */
    public static synchronized long armatureGeneration(EntityType<?> type) {
        if (type == null) return 0L;
        ResourceLocation id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
        return id == null ? 0L : ARMATURE_STATE.generation(id);
    }

    /**
     * Single unified follow-eligibility evaluation for both Server and Client
     * (M-28 / M-29 / M-30 / M-31 + per-entity S2C follow gate).
     */
    public static synchronized SyncedArmatureState.FollowDecision evaluateFollowEligibility(
            EntityType<?> type, Armature liveArm, boolean clientSide) {
        return evaluateFollowEligibility(type, liveArm, clientSide, -1, null);
    }

    public static synchronized SyncedArmatureState.FollowDecision evaluateFollowEligibility(
            EntityType<?> type, Armature liveArm, boolean clientSide, int entityId, java.util.UUID entityUuid) {
        if (type == null) {
            return new SyncedArmatureState.FollowDecision(
                    false, SyncedArmatureState.EntityRole.STALE_EXISTING, "NULL_ENTITY_TYPE");
        }
        ResourceLocation id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
        var liveSig = SyncedArmatureValidator.contractOf(liveArm);
        boolean liveRigValid = liveSig.valid();
        if (clientSide) {
            // M-30: remote dedicated client MUST have received authoritative S2C state.
            if (!localServerRunning) {
                if (!liveRigValid) {
                    return new SyncedArmatureState.FollowDecision(
                            false, SyncedArmatureState.EntityRole.STALE_EXISTING, "INVALID_LIVE_ARMATURE");
                }
                if (!SyncedArmatureStatus.CLIENT.isSynced()) {
                    return new SyncedArmatureState.FollowDecision(
                            false, SyncedArmatureState.EntityRole.UNVERIFIED_REMOTE, "NO_SERVER_STATE_SYNC");
                }
                var remote = SyncedArmatureStatus.CLIENT.entry(id);
                if (remote == null) {
                    return new SyncedArmatureState.FollowDecision(
                            false, SyncedArmatureState.EntityRole.UNVERIFIED_REMOTE, "MISSING_SERVER_STATE");
                }
                if (!remote.followEligible()) {
                    SyncedArmatureState.EntityRole role = switch (remote.status()) {
                        case DEFERRED_IN_COMBAT -> SyncedArmatureState.EntityRole.DEFERRED;
                        case WITHHELD_CONFLICT -> SyncedArmatureState.EntityRole.CONFLICT_WITHHELD;
                        case REJECTED_INVALID -> SyncedArmatureState.EntityRole.INVALID_REJECTED;
                        default -> SyncedArmatureState.EntityRole.UNVERIFIED_REMOTE;
                    };
                    return new SyncedArmatureState.FollowDecision(false, role, remote.status().name());
                }
                // Client MUST pass its own live Armature contract verification even when server allows.
                String expectedKey = "remote:" + id + ":" + SyncedArmatureStatus.CLIENT.lastRevision()
                        + ":" + remote.contractHash();
                boolean matched = SyncedArmatureValidator.matchesCachedContractHash(
                        liveArm, expectedKey, remote.contractHash());
                if (!matched) {
                    return new SyncedArmatureState.FollowDecision(
                            false, SyncedArmatureState.EntityRole.STALE_EXISTING, "CLIENT_CONTRACT_MISMATCH");
                }
                // Per-entity S2C follow gate: prevents divergence when Server holds a stale rig on this entity.
                if (!dev.nire9734.epicfightposture.compat.humanoid.EntityFollowGate.CLIENT
                        .isAllowed(entityId, entityUuid, remote.generation())) {
                    String deny = dev.nire9734.epicfightposture.compat.humanoid.EntityFollowGate.CLIENT
                            .denyReason(entityId, entityUuid, remote.generation());
                    return new SyncedArmatureState.FollowDecision(
                            false, SyncedArmatureState.EntityRole.STALE_EXISTING, deny);
                }
                return new SyncedArmatureState.FollowDecision(
                        true, SyncedArmatureState.EntityRole.CURRENT_MATCH,
                        remote.status() == SyncedArmatureState.Status.APPLIED ? "REMOTE_SYNCED_MATCH" : "REMOTE_CANONICAL_MATCH");
            }
            SyncedArmatureState.Entry e = id == null ? null : ARMATURE_STATE.entry(id);
            boolean serverEligible = e == null || e.followEligible();
            if (!serverEligible) {
                return ARMATURE_STATE.evaluateFollow(id, true, liveRigValid, true);
            }
            return new SyncedArmatureState.FollowDecision(
                    liveRigValid,
                    liveRigValid ? SyncedArmatureState.EntityRole.CURRENT_MATCH
                            : SyncedArmatureState.EntityRole.STALE_EXISTING,
                    liveRigValid ? "INTEGRATED_CLIENT_VALID" : "INVALID_LIVE_ARMATURE");
        }
        SyncedArmatureState.Entry entry = id == null ? null : ARMATURE_STATE.entry(id);
        String expectedKey = "srv:" + id + ":" + (entry == null ? "none" : entry.status() + ":" + entry.generation());
        boolean matchesExpectedRig;
        if (entry != null && entry.isSyncedApplied()) {
            AssetAccessor<? extends Armature> expectedAcc = RUNTIME_ARMATURES.get(type);
            Armature expectedArm = expectedAcc == null ? null : expectedAcc.get();
            matchesExpectedRig = expectedArm != null
                    && SyncedArmatureValidator.matchesCachedContract(liveArm, expectedArm, expectedKey);
        } else {
            // M-29 / M-31: canonical state MUST match full Armatures.BIPED deformation contract!
            matchesExpectedRig = SyncedArmatureValidator.matchesCachedContract(
                    liveArm, Armatures.BIPED.get(), expectedKey);
        }
        return ARMATURE_STATE.evaluateFollow(id, true, liveRigValid, matchesExpectedRig);
    }

    public static synchronized SyncedArmatureState.Entry armatureStateEntry(EntityType<?> type) {
        if (type == null) return null;
        ResourceLocation id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
        return id == null ? null : ARMATURE_STATE.entry(id);
    }

    /** Records the client's verified canonical 17-joint hash for Server/Client consistency checks. */
    public static synchronized void recordClientArmatureHash(EntityType<?> type, String hash) {
        if (type != null && hash != null) {
            RUNTIME_ARMATURE_HASHES.put(type, hash);
        }
    }

    /** Returns the active canonical 17-joint hash for this type, or {@code "canonical"}. */
    public static synchronized String armatureHash(EntityType<?> type) {
        return type == null ? "canonical" : RUNTIME_ARMATURE_HASHES.getOrDefault(type, "canonical");
    }

    private static boolean hasActiveCombatEntity(MinecraftServer server, EntityType<?> type) {
        if (server == null || type == null || !server.isSameThread()) return false;
        for (ServerLevel level : server.getAllLevels()) {
            for (Entity entity : level.getAllEntities()) {
                if (entity instanceof Mob mob && mob.getType() == type && mob.isAlive() && !mob.isRemoved()) {
                    if (ExecutionTaskState.hasActiveTask(mob)
                            || ExecutionVictimProtection.active(mob)
                            || mob.hurtTime > 0
                            || mob.getTarget() != null
                            || mob.getLastHurtByMob() != null) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /** Only EFPI-owned registrations are subject to the automatic-policy gate. */
    public static synchronized boolean isOwnedByEfpi(EntityType<?> type) {
        if (type == null || !OWNED.contains(type)) return false;
        try {
            Map<EntityType<?>, Function<Entity, EntityPatch<?>>> providers = providerMap("capabilities");
            Map<EntityType<?>, Function<Entity, EntityPatch<?>>> datapacks = providerMap("datapackCapabilities");
            return providers != null && datapacks != null && !datapacks.containsKey(type)
                    && isOurFactory(type, providers.get(type));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            return false;
        }
    }

    /** Instance ownership is separate from type/provider ownership. */
    public static boolean ownsAttachedPatch(EntityPatch<?> patch) {
        return patch instanceof NeoForgeLightweightHumanoidPatch<?>
                || patch instanceof NeoForgeLightweightSpiderPatch<?>;
    }

    public static synchronized boolean ownsReadyAttachedPatch(EntityPatch<?> patch) {
        if (!(patch instanceof NeoForgeOwnedPatch owned) || !ownsAttachedPatch(patch)
                || !owned.initialization().ready() || patch.getOriginal() == null) return false;
        return isOwnedByEfpi(patch.getOriginal().getType())
                && yesman.epicfight.world.capabilities.EpicFightCapabilities.getEntityPatch(
                        patch.getOriginal(), EntityPatch.class) == patch;
    }

    public static boolean isStructuralMultipart(Class<?> entityClass) {
        return entityClass != null && STRUCTURAL_MULTIPART.get(entityClass);
    }

    public static synchronized boolean isRegisteredSpider(EntityType<?> type) {
        return type != null && SPIDER_OWNED.contains(type);
    }

    /** New stun/execution/render admission requires a compatible current rig. */
    public static synchronized boolean canUsePatch(EntityPatch<?> patch) {
        if (!ownsReadyAttachedPatch(patch)) return false;
        if (patch.getOriginal() instanceof LivingEntity living
                && NeoForgeMultipartParentBridge.isQuarantined(living)) return false;
        EntityType<?> type = patch.getOriginal().getType();
        if (!isEnabled(type)) return false;
        RigSelection selected = RIG_SELECTIONS.get(type);
        var proof = ((NeoForgeOwnedPatch) patch).rigProof();
        return selected != null && selected.generation == rigGeneration(type) && proof != null
                && proof.approve(((yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch<?>) patch).getArmature(),
                        selected.resolve(), selected.generation);
    }

    private static final Map<EntityType<?>, Long> RIG_GENERATIONS = new IdentityHashMap<>();
    private static final Map<EntityType<?>, RigSelection> RIG_SELECTIONS = new IdentityHashMap<>();
    private static final Set<EntityType<?>> CLIENT_PENDING = new HashSet<>();

    private static final class RigSelection {
        final long generation;
        final AssetAccessor<? extends Armature> accessor;
        Armature prototype;
        NeoForgeRigContract.Snapshot contract;
        RigSelection(long generation, AssetAccessor<? extends Armature> accessor) {
            this.generation = generation;
            this.accessor = accessor;
        }
        NeoForgeRigContract.Snapshot resolve() {
            try {
                if (accessor == null || accessor.isEmpty()) return null;
                Armature current = accessor.get();
                if (current == null) return null;
                // EF constructs patches from a deep copy. Freeze the verified
                // prototype and its actual copied bind contract for this generation.
                if (prototype == null) {
                    var candidate = NeoForgeRigContract.capture(current.deepCopy());
                    if (candidate == null) return null;
                    prototype = current;
                    contract = candidate;
                }
                // An unexpected asset replacement requires a new registration.
                return prototype == current ? contract : null;
            } catch (RuntimeException | LinkageError failure) { return null; }
        }
    }

    private static void selectRig(EntityType<?> type, AssetAccessor<? extends Armature> accessor) {
        long generation = ++rigSerial;
        RIG_GENERATIONS.put(type, generation);
        RIG_SELECTIONS.put(type, new RigSelection(generation, accessor));
    }

    /** Client preparation is not a completed registration. */
    public static synchronized void beginClientRigRegistration(EntityType<?> type) {
        if (type != null) CLIENT_PENDING.add(type);
    }

    public static synchronized boolean completeClientRigRegistration(EntityType<?> type) {
        RigSelection selected = RIG_SELECTIONS.get(type);
        if (!CLIENT_PENDING.contains(type) || !isOwnedByEfpi(type)
                || selected == null || selected.generation != rigGeneration(type) || selected.resolve() == null) {
            rejectRuntimeCompatibility(type);
            return false;
        }
        CLIENT_PENDING.remove(type);
        RUNTIME_REJECTED.remove(type);
        return true;
    }
    private static long rigSerial;
    public static synchronized long rigGeneration(EntityType<?> type) {
        return RIG_GENERATIONS.getOrDefault(type, 0L);
    }

    /** Snapshot from the registry event before EFPI added any patches. */
    public static synchronized boolean isExternallyPatched(EntityType<?> type) {
        if (type == null) return true;
        try {
            Map<EntityType<?>, Function<Entity, EntityPatch<?>>> providers = providerMap("capabilities");
            Map<EntityType<?>, Function<Entity, EntityPatch<?>>> datapacks = providerMap("datapackCapabilities");
            return providers == null || datapacks == null || datapacks.containsKey(type)
                    || (providers.containsKey(type) && !isOurFactory(type, providers.get(type)))
                    || EXTERNALLY_PATCHED.contains(type);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            return true;
        }
    }

    /** Invalidate previous renderer verifications on model/resource reload. */
    public static synchronized void beginClientRendererScan() {
        RUNTIME_REJECTED.addAll(OWNED);
        CLIENT_PENDING.clear();
        // A resource scan may replace the asset behind the same accessor.
        for (EntityType<?> type : OWNED) RIG_GENERATIONS.put(type, ++rigSerial);
    }

    /**
     * Renderer discovery runs during initial resource loading, before a server
     * can send its policy. Prepare a client-side superset at that point; the
     * actual patch and rendering gates still use the authoritative policy in
     * {@link #isEnabled(EntityType)}. This also avoids requiring a resource
     * reload and a second world join to discover modded renderers.
     */
    public static synchronized boolean mayPrepareRenderer(EntityType<?> type) {
        if (type == null || type == EntityType.PLAYER) return false;
        ResourceLocation id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
        return !isLocallyExcluded(id) && NeoForgeServerSettings.canRegister(id);
    }

    /** Only called on client after verifying renderer ownership and skin mesh. */
    public static synchronized boolean registerVerifiedRuntimeHumanoid(EntityType<?> type) {
        return registerVerifiedRuntimeHumanoid(type, null);
    }

    public static synchronized boolean registerVerifiedRuntimeHumanoid(
            EntityType<?> type, AssetAccessor<? extends Armature> armatureOverride) {
        if (type != null && OWNED.contains(type)) RUNTIME_REJECTED.add(type);
        if (!mayPrepareRenderer(type) || EXTERNALLY_PATCHED.contains(type)) return false;
        try {
            Map<EntityType<?>, Function<Entity, EntityPatch<?>>> providers =
                    providerMap("capabilities");
            Map<EntityType<?>, Function<Entity, EntityPatch<?>>> datapacks =
                    providerMap("datapackCapabilities");
            if (providers == null || datapacks == null || datapacks.containsKey(type)) return false;
            if (SPIDER_OWNED.contains(type)) return false;
            if (providers.containsKey(type)) {
                if (!isOurFactory(type, providers.get(type))) {
                    RUNTIME_REJECTED.add(type);
                    return false;
                }
            } else {
                // A renderer reload is not guaranteed when the integrated
                // server rebuilds Epic Fight's provider registry.
                Function<Entity, EntityPatch<?>> factory = entity -> entity instanceof LivingEntity mob
                        && isSafePatchTarget(mob)
                        ? new NeoForgeLightweightHumanoidPatch<>(mob) : null;
                providers.put(type, factory);
                rememberFactory(type, factory);
            }
            OWNED.add(type);
            Armatures.registerEntityTypeArmature(type,
                    armatureOverride == null ? Armatures.BIPED : armatureOverride);
            // Standard BIPED is a real selection, not an absent update.
            if (armatureOverride == null) RUNTIME_ARMATURES.remove(type);
            else RUNTIME_ARMATURES.put(type, armatureOverride);
            selectRig(type, armatureOverride == null ? Armatures.BIPED : armatureOverride);
            if (!CLIENT_PENDING.contains(type)) RUNTIME_REJECTED.remove(type);
            return true;
        } catch (ReflectiveOperationException | RuntimeException exception) {
            RUNTIME_REJECTED.add(type);
            LOGGER.warn("EFPI client runtime patch registration skipped for {}", type, exception);
            return false;
        }
    }

    public static synchronized boolean registerVerifiedRuntimeSpider(EntityType<?> type) {
        if (type != null && OWNED.contains(type)) RUNTIME_REJECTED.add(type);
        if (!mayPrepareRenderer(type) || EXTERNALLY_PATCHED.contains(type)) return false;
        try {
            Map<EntityType<?>, Function<Entity, EntityPatch<?>>> providers = providerMap("capabilities");
            Map<EntityType<?>, Function<Entity, EntityPatch<?>>> datapacks = providerMap("datapackCapabilities");
            if (providers == null || datapacks == null || datapacks.containsKey(type)) return false;
            if (OWNED.contains(type) && !SPIDER_OWNED.contains(type)) return false;
            if (providers.containsKey(type)) {
                if (!isOurFactory(type, providers.get(type))) {
                    RUNTIME_REJECTED.add(type);
                    return false;
                }
            } else {
                Function<Entity, EntityPatch<?>> factory = entity -> entity instanceof LivingEntity mob
                        && isSafePatchTarget(mob)
                        ? new NeoForgeLightweightSpiderPatch<>(mob) : null;
                providers.put(type, factory);
                rememberFactory(type, factory);
            }
            Armatures.registerEntityTypeArmature(type, Armatures.SPIDER);
            OWNED.add(type);
            SPIDER_OWNED.add(type);
            selectRig(type, Armatures.SPIDER);
            if (!CLIENT_PENDING.contains(type)) RUNTIME_REJECTED.remove(type);
            return true;
        } catch (ReflectiveOperationException | RuntimeException exception) {
            LOGGER.warn("EFPI spider patch registration skipped {}", type, exception);
            RUNTIME_REJECTED.add(type);
            return false;
        }
    }

    public static synchronized void rejectRuntimeCompatibility(EntityType<?> type) {
        if (type != null && OWNED.contains(type)) RUNTIME_REJECTED.add(type);
        CLIENT_PENDING.remove(type);
    }

    /** Restore only missing EFPI providers on a subsequent world join. */
    public static synchronized void recoverClientRegistrationsOnWorldJoin() {
        if (!NeoForgeServerSettings.isLocalAutomaticCompatibilityEnabled()) return;
        int recovered = 0;
        for (EntityType<?> type : new HashSet<>(OWNED)) {
            if (RUNTIME_REJECTED.contains(type) || CLIENT_PENDING.contains(type)) continue;
            try {
                Map<EntityType<?>, Function<Entity, EntityPatch<?>>> providers = providerMap("capabilities");
                Map<EntityType<?>, Function<Entity, EntityPatch<?>>> datapacks = providerMap("datapackCapabilities");
                if (providers == null || datapacks == null || datapacks.containsKey(type)) {
                    RUNTIME_REJECTED.add(type);
                    continue;
                }
                if (providers.containsKey(type)) {
                    if (!isOurFactory(type, providers.get(type))) {
                        RUNTIME_REJECTED.add(type);
                    } else if (SPIDER_OWNED.contains(type)) {
                        registerVerifiedRuntimeSpider(type);
                    } else {
                        registerVerifiedRuntimeHumanoid(type, RUNTIME_ARMATURES.get(type));
                    }
                    continue;
                }
                boolean restored = SPIDER_OWNED.contains(type)
                        ? registerVerifiedRuntimeSpider(type)
                        : registerVerifiedRuntimeHumanoid(type, RUNTIME_ARMATURES.get(type));
                if (restored) recovered++;
            } catch (ReflectiveOperationException | RuntimeException exception) {
                RUNTIME_REJECTED.add(type);
                LOGGER.warn("EFPI could not revalidate the patch provider for {} after world join", type, exception);
            }
        }
        if (recovered > 0) {
            LOGGER.info("EFPI recovered {} NeoForge compatibility provider(s) after world join", recovered);
        }
    }

    /**
     * Saved entities can enter the integrated-server level before client login.
     * Epic Fight's AttachmentEntityPatchProvider captures its EntityPatch on
     * first access, so restore missing EFPI providers before normal join hooks
     * have a chance to request that attachment.
     */
    public static synchronized void recoverClientProviderBeforeEntityJoin(EntityType<?> type) {
        if (type == null || !NeoForgeServerSettings.isLocalAutomaticCompatibilityEnabled()
                || !OWNED.contains(type) || RUNTIME_REJECTED.contains(type) || CLIENT_PENDING.contains(type)) return;
        try {
            Map<EntityType<?>, Function<Entity, EntityPatch<?>>> providers = providerMap("capabilities");
            Map<EntityType<?>, Function<Entity, EntityPatch<?>>> datapacks = providerMap("datapackCapabilities");
            if (providers == null || datapacks == null || datapacks.containsKey(type)) {
                RUNTIME_REJECTED.add(type);
                return;
            }
            if (providers.containsKey(type)) {
                if (!isOurFactory(type, providers.get(type))) RUNTIME_REJECTED.add(type);
                return;
            }
            boolean restored = SPIDER_OWNED.contains(type)
                    ? registerVerifiedRuntimeSpider(type)
                    : registerVerifiedRuntimeHumanoid(type, RUNTIME_ARMATURES.get(type));
            if (restored) {
                LOGGER.info("EFPI recovered NeoForge provider before saved entity joined: {}", type);
            } else {
                RUNTIME_REJECTED.add(type);
            }
        } catch (ReflectiveOperationException | RuntimeException exception) {
            RUNTIME_REJECTED.add(type);
            LOGGER.warn("EFPI could not recover provider before saved entity joined: {}", type, exception);
        }
    }

    private static void rememberFactory(EntityType<?> type, Object factory) {
        if (type == null || factory == null) return;
        PREVIOUS_FACTORIES.computeIfAbsent(type,
                unused -> Collections.newSetFromMap(new IdentityHashMap<>())).add(factory);
    }

    private static boolean isOurFactory(EntityType<?> type, Object factory) {
        return factory != null && PREVIOUS_FACTORIES.containsKey(type)
                && PREVIOUS_FACTORIES.get(type).contains(factory);
    }

    /** A client may opt out before the server's compatibility policy is available. */
    private static boolean isLocallyExcluded(ResourceLocation id) {
        return NeoForgeServerSettings.isLocalSafetyExcluded(id);
    }

    private static boolean isSafePatchTarget(LivingEntity entity) {
        AutomaticPatchSafety.AttachmentDecision decision = AutomaticPatchSafety.attachmentDecision(
                true, STRUCTURAL_MULTIPART.get(entity.getClass()), entity::isMultipartEntity);
        boolean allowed = decision == AutomaticPatchSafety.AttachmentDecision.ALLOWED
                && NeoForgeServerSettings.canPrepareAutomaticPatch(
                        BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()));
        if (!allowed && decision == AutomaticPatchSafety.AttachmentDecision.STRUCTURAL_MULTIPART
                && NeoForgeServerSettings.canPrepareAutomaticPatch(
                        BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()))
                && NeoForgeMultipartParentBridge.evaluateParent(entity, !isOwnedByEfpi(entity.getType()))) {
            allowed = true;
        }
        try {
            ResourceLocation id = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
            String cls = entity.getClass().getName();
            if (PatchAdmissionDiagnostics.first("neo factory " + id + " " + cls + " " + decision + " " + allowed + " " + Thread.currentThread().getName()))
                LOGGER.info("EFPI PATCH TRACE neoforge factory id={} class={} safety={} allowed={} {}",
                        id, cls, decision, allowed, MoreHitboxesMultipartCompatibility.describe(
                                entity.getClass(), Entity.class, Mob.class));
        } catch (RuntimeException | LinkageError ignored) {}
        return allowed;
    }

    private static final Map<String, Field> PROVIDER_FIELDS = new HashMap<>();

    @SuppressWarnings("unchecked")
    private static synchronized Map<EntityType<?>, Function<Entity, EntityPatch<?>>> providerMap(String name)
            throws ReflectiveOperationException {
        Field field = PROVIDER_FIELDS.get(name);
        if (field == null) {
            field = CommonEntityPatchProvider.class.getDeclaredField(name);
            field.setAccessible(true);
            PROVIDER_FIELDS.put(name, field);
        }
        Object object = field.get(CommonEntityPatchProvider.INSTANCE);
        return object instanceof Map<?, ?>
                ? (Map<EntityType<?>, Function<Entity, EntityPatch<?>>>) object : null;
    }

    private NeoForgeAutoCompatibility() {}
}
