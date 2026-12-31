package dev.nire9734.epicfightposture.compat.humanoid;

import com.mojang.logging.LogUtils;
import dev.nire9734.epicfightposture.AutomaticPatchSafety;
import dev.nire9734.epicfightposture.ExecutionTaskState;
import dev.nire9734.epicfightposture.ExecutionVictimProtection;
import dev.nire9734.epicfightposture.MoreHitboxesMultipartCompatibility;
import dev.nire9734.epicfightposture.PatchAdmissionDiagnostics;
import dev.nire9734.epicfightposture.EpicFightPostureIntegration;
import dev.nire9734.epicfightposture.PostureServerConfig;
import dev.nire9734.epicfightposture.compat.humanoid.runtime.epicfight.SyncedArmatureValidator;
import dev.nire9734.epicfightposture.compat.spider.LightweightSpiderPatch;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;
import yesman.epicfight.api.asset.AssetAccessor;
import yesman.epicfight.api.forgeevent.EntityPatchRegistryEvent;
import yesman.epicfight.api.model.Armature;
import yesman.epicfight.gameasset.Armatures;
import yesman.epicfight.world.capabilities.entitypatch.EntityPatch;
import yesman.epicfight.world.capabilities.provider.EntityPatchProvider;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;

/** Lightweight EF patch registration for automatically detected renderer-compatible entities. */
@Mod.EventBusSubscriber(
        modid = EpicFightPostureIntegration.MODID,
        bus = Mod.EventBusSubscriber.Bus.MOD
)
public final class VanillaHumanoidCompat {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static volatile Map<ResourceLocation, CompatibilityKind> cachedDetected = Map.of();
    private static volatile Set<ResourceLocation> externallyPatched = Set.of();
    private static final Map<ResourceLocation, CompatibilityKind> registeredByEfpi = new HashMap<>();
    private static final Map<ResourceLocation, AssetAccessor<? extends Armature>> runtimeArmatures = new HashMap<>();
    private static final Map<ResourceLocation, String> runtimeArmatureHashes = new HashMap<>();
    private static final SyncedArmatureState armatureState = new SyncedArmatureState();
    private static final Set<ResourceLocation> runtimeRejected = new HashSet<>();
    private static volatile boolean localServerRunning;

    public static void setLocalServerRunning(boolean running) {
        localServerRunning = running;
    }
    private static final ClassValue<Boolean> STRUCTURAL_MULTIPART = new ClassValue<>() {
        @Override protected Boolean computeValue(Class<?> type) {
            return MoreHitboxesMultipartCompatibility.hasCustomMultipartContract(type, Entity.class, Mob.class);
        }
    };

    public enum CompatibilityKind {
        VANILLA_HUMANOID,
        EXTENDED_HUMANOID,
        VANILLA_SPIDER
    }

    public static void bootstrap() {
        if (FMLEnvironment.dist == Dist.DEDICATED_SERVER) {
            RendererDiscoveryStore.ActiveTargets active =
                    RendererDiscoveryStore.bootstrap(HumanoidEnvironmentFingerprint.current(),
                            FMLPaths.CONFIGDIR.get());
            cachedDetected = buildKindMap(
                    active.vanillaHumanoid(),
                    active.extendedHumanoid(),
                    active.vanillaSpider()
            );
        } else {
            // Client renderer compatibility is rediscovered and validated every launch.
            // The current result stays in memory only; no client discovery file is needed.
            cachedDetected = Map.of();
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static synchronized void onEntityPatchRegistry(EntityPatchRegistryEvent event) {
        if (FMLEnvironment.dist == Dist.DEDICATED_SERVER) {
            RendererDiscoveryReportProcessor.invalidateRuntimeValidation();
        }
        Map<ResourceLocation, CompatibilityKind> previousOwnership = new HashMap<>(registeredByEfpi);
        registeredByEfpi.clear();
        runtimeRejected.clear();

        // Snapshot everything that already owns an Epic Fight patch before EFPI
        // adds its lightweight compatibility patches. At LOWEST priority this also
        // includes patches registered by other mods during the same registry event.
        Set<ResourceLocation> existingPatchIds = new HashSet<>();
        for (EntityType<?> entityType : event.getTypeEntry().keySet()) {
            ResourceLocation id = EntityType.getKey(entityType);
            if (id != null) {
                existingPatchIds.add(id);
            }
        }

        for (Map.Entry<ResourceLocation, CompatibilityKind> target : cachedDetected.entrySet()) {
            ResourceLocation entityId = target.getKey();
            CompatibilityKind kind = target.getValue();
            if (isLocallyExcluded(entityId)
                    || PostureServerConfig.isBlacklisted(entityId)
                    || !PostureServerConfig.isAutomaticCompatibilityAllowed(entityId)
                    || !compatibilityKindEnabled(kind)) {
                continue;
            }

            EntityType<?> entityType = ForgeRegistries.ENTITY_TYPES.getValue(entityId);
            if (entityType == null || entityType == EntityType.PLAYER) {
                continue;
            }

            if (event.getTypeEntry().containsKey(entityType)) {
                // Epic Fight can recreate this event without restarting Minecraft.
                // Its map may still hold our previous entry; it is not an addon.
                if (previousOwnership.get(entityId) == kind
                        && EpicFightPatchOwnership.isOwnedEventRegistration(
                                entityType, event.getTypeEntry().get(entityType))) {
                    registeredByEfpi.put(entityId, kind);
                    existingPatchIds.remove(entityId);
                }
                continue;
            }

            EpicFightPatchOwnership.State state = EpicFightPatchOwnership.state(entityType);
            if (previousOwnership.get(entityId) == kind
                    && state == EpicFightPatchOwnership.State.OWNED) {
                // A custom runtime provider from the previous world is still
                // installed. Keep its ownership rather than classing it as foreign.
                registeredByEfpi.put(entityId, kind);
                existingPatchIds.remove(entityId);
                continue;
            }
            if (existingPatchIds.contains(entityId) || state != EpicFightPatchOwnership.State.MISSING) {
                continue;
            }

            // Epic Fight 1.20.1 does not expose CUSTOM_CAPABILITIES through
            // getPatchedEntities(). Respect addon-owned custom patches explicitly;
            // replacing one can invalidate the addon's patched renderer contract.
            if (EpicFightPatchOwnership.hasCustomPatch(entityType)) {
                existingPatchIds.add(entityId);
                LOGGER.debug("EFPI skipped automatic compatibility for {} because an Epic Fight custom patch is already registered",
                        entityId);
                continue;
            }

            try {
                registerIntoEvent(event, entityType, kind);
                EpicFightPatchOwnership.recordEventRegistration(
                        entityType, event.getTypeEntry().get(entityType));
                registeredByEfpi.put(entityId, kind);
            } catch (RuntimeException | LinkageError exception) {
                // A broken third-party type must not abort Epic Fight's entire
                // registration event and prevent the world from starting.
                event.getTypeEntry().remove(entityType);
                LOGGER.warn("EFPI skipped unsafe automatic patch registry target {}", entityId, exception);
            }
        }
        externallyPatched = Set.copyOf(existingPatchIds);
    }

    /** True only when EFPI actually owns the active lightweight registration in this JVM. */
    public static synchronized boolean isRegisteredByEfpi(ResourceLocation id) {
        if (id == null || !registeredByEfpi.containsKey(id)) return false;
        EntityType<?> type = net.minecraftforge.registries.ForgeRegistries.ENTITY_TYPES.getValue(id);
        return EpicFightPatchOwnership.state(type) == EpicFightPatchOwnership.State.OWNED;
    }

    /** True when EFPI registered this entity type under the vanilla spider compatibility path. */
    public static synchronized boolean isRegisteredSpider(EntityType<?> type) {
        if (type == null) return false;
        ResourceLocation id = EntityType.getKey(type);
        return id != null && registeredByEfpi.get(id) == CompatibilityKind.VANILLA_SPIDER;
    }

    public static boolean isStructuralMultipart(Class<?> entityClass) {
        return entityClass != null && STRUCTURAL_MULTIPART.get(entityClass);
    }

    /** True when Epic Fight or another mod already owned a patch before EFPI registration. */
    public static boolean isExternallyPatched(ResourceLocation id) {
        return id != null && externallyPatched.contains(id);
    }

    /** Immutable snapshot used by client renderer discovery to exclude existing patches entirely. */
    public static Set<ResourceLocation> externallyPatchedIds() {
        return externallyPatched;
    }

    /** Returns whether server-authoritative settings permit this EFPI-owned lightweight patch. */
    public static synchronized boolean isCompatibilityEnabled(ResourceLocation id) {
        if (id == null || runtimeRejected.contains(id) || isLocallyExcluded(id)) {
            return false;
        }
        CompatibilityKind kind = registeredByEfpi.get(id);
        return kind != null && isRegisteredByEfpi(id)
                && (FMLEnvironment.dist != Dist.DEDICATED_SERVER
                    || RendererDiscoveryStore.isRuntimeApproved(id, RendererDiscoveryRuntime.Kind.valueOf(kind.name())))
                && !PostureServerConfig.isExplicitlyBlacklisted(id)
                && PostureServerConfig.isAutomaticCompatibilityAllowed(id)
                && compatibilityKindEnabled(kind);
    }

    public static boolean isCompatibilityEnabled(EntityType<?> entityType) {
        return entityType != null && isCompatibilityEnabled(EntityType.getKey(entityType));
    }

    /** Only an authenticated OP discovery report may activate a dedicated-server provider at runtime. */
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
                || PostureServerConfig.isExplicitlyBlacklisted(id)
                || !PostureServerConfig.isAutomaticCompatibilityAllowed(id)) {
            return false;
        }
        CompatibilityKind target = CompatibilityKind.valueOf(kind.name());
        if (!compatibilityKindEnabled(target)) return false;
        EntityType<?> type = ForgeRegistries.ENTITY_TYPES.getValue(id);
        if (type == null || type == EntityType.PLAYER) return false;

        AssetAccessor<? extends Armature> armatureOverride = null;
        HumanoidJointPositions appliedPositions = null;
        String requestedHash = "canonical";
        if (kind == RendererDiscoveryRuntime.Kind.EXTENDED_HUMANOID) {
            HumanoidJointPositions synced = RendererDiscoveryStore.approvedSkeleton(id);
            if (synced != null) {
                requestedHash = synced.canonicalHash();
                var dims = type.getDimensions();
                String dimErr = synced.validateForEntity(dims.width, dims.height);
                if (dimErr != null) {
                    LOGGER.warn("EFPI refused synced armature for {}: {}", id, dimErr);
                    boolean combatDeferred = server != null && registeredByEfpi.containsKey(id)
                            && hasActiveCombatEntity(server, type);
                    armatureState.recordRejectedInvalid(id, combatDeferred, dimErr);
                    broadcastUpsert(server, id);
                    return false;
                }
                String currentHash = runtimeArmatureHashes.get(id);
                if (synced.canonicalHash().equals(currentHash)
                        && runtimeArmatures.containsKey(id)
                        && EpicFightPatchOwnership.state(type) == EpicFightPatchOwnership.State.OWNED) {
                    armatureOverride = runtimeArmatures.get(id);
                    appliedPositions = synced;
                } else if (server != null && registeredByEfpi.containsKey(id)
                        && hasActiveCombatEntity(server, type)) {
                    // M-24: record explicitly as DEFERRED_IN_COMBAT (never as applied success!).
                    armatureState.recordDeferred(id, requestedHash, "active_combat_new_or_updated");
                    broadcastUpsert(server, id);
                    if (PatchAdmissionDiagnostics.first("forge-armature-defer " + id + " " + requestedHash)) {
                        LOGGER.info("EFPI deferred synced armature update for {} (requestedHash={} appliedHash={}) while entity is in active combat",
                                id, requestedHash, armatureState.appliedHash(id));
                    }
                    return false;
                } else {
                    var built = SyncedArmatureValidator.buildAndValidate(id, synced,
                            yesman.epicfight.gameasset.Armatures.BIPED.get());
                    if (!built.valid()) {
                        LOGGER.warn("EFPI refused synced armature build for {}: {}", id, built.error());
                        boolean combatDeferred = server != null && registeredByEfpi.containsKey(id)
                                && hasActiveCombatEntity(server, type);
                        armatureState.recordRejectedInvalid(id, combatDeferred, built.error());
                        broadcastUpsert(server, id);
                        return false;
                    }
                    armatureOverride = built.accessor();
                    appliedPositions = synced;
                }
            } else if (RendererDiscoveryStore.skeletonConflicts().contains(id)) {
                // M-25: disqualify follow immediately; defer reverting live Armature if in combat.
                boolean combatDeferred = server != null && runtimeArmatures.containsKey(id)
                        && hasActiveCombatEntity(server, type);
                if (combatDeferred) {
                    armatureState.recordWithheldConflict(id, true, "op_skeleton_conflict_or_missing");
                    broadcastUpsert(server, id);
                    if (PatchAdmissionDiagnostics.first("forge-armature-conflict " + id)) {
                        LOGGER.warn("EFPI withheld custom armature for {} due to conflicting or missing synced skeletons (deferred=true)", id);
                    }
                    return false;
                }
            } else if (server != null && runtimeArmatures.containsKey(id) && hasActiveCombatEntity(server, type)) {
                // M-25: revert-to-canonical after revoke deferred while in combat; follow paused.
                armatureState.recordDeferred(id, "canonical", "revoke_or_clear_deferred");
                broadcastUpsert(server, id);
                return false;
            }
        }

        boolean ok = registerDiscoveredAtRuntime(type, target, armatureOverride);
        if (ok) {
            if (armatureOverride != null && appliedPositions != null) {
                String targetHash = appliedPositions.canonicalHash();
                String prev = runtimeArmatureHashes.put(id, targetHash);
                var prevEntry = armatureState.entry(id);
                armatureState.recordApplied(id, requestedHash, appliedPositions);
                String contractHash = SyncedArmatureValidator.contractOf(armatureOverride.get()).contractHash();
                armatureState.recordContractHash(id, contractHash);
                if (prevEntry == null || prevEntry.status() != SyncedArmatureState.Status.APPLIED
                        || !targetHash.equals(prev)) {
                    broadcastUpsert(server, id);
                }
                if (!targetHash.equals(prev)) {
                    LOGGER.info("EFPI synced armature applied side=SERVER id={} hash={} contract={} gen={} joints={}",
                            id, targetHash, contractHash, armatureState.generation(id), HumanoidJointPositions.JOINT_COUNT);
                }
            } else {
                runtimeArmatureHashes.remove(id);
                if (kind == RendererDiscoveryRuntime.Kind.EXTENDED_HUMANOID) {
                    // Self-audit fix #3: update state ONLY after revert actually succeeded.
                    if (RendererDiscoveryStore.skeletonConflicts().contains(id)) {
                        armatureState.recordWithheldConflict(id, false, "op_skeleton_conflict_or_missing");
                        broadcastUpsert(server, id);
                        if (PatchAdmissionDiagnostics.first("forge-armature-conflict " + id)) {
                            LOGGER.warn("EFPI withheld custom armature for {} due to conflicting or missing synced skeletons (deferred=false)", id);
                        }
                    } else {
                        armatureState.recordApplied(id, "canonical", null);
                        armatureState.recordContractHash(id,
                                SyncedArmatureValidator.contractOf(Armatures.BIPED.get()).contractHash());
                        broadcastUpsert(server, id);
                    }
                }
            }
        }
        return ok;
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
            if (!runtimeArmatures.containsKey(id) && !armatureState.hasPendingUpdate(id)
                    && armatureState.status(id) == SyncedArmatureState.Status.CANONICAL) {
                continue;
            }
            EntityType<?> type = ForgeRegistries.ENTITY_TYPES.getValue(id);
            if (type == null) {
                runtimeArmatures.remove(id);
                runtimeArmatureHashes.remove(id);
                armatureState.clear(id);
                continue;
            }
            revertToCanonicalOrDefer(server, id, type, "report_withdrawn");
        }
    }

    private static boolean revertToCanonicalOrDefer(
            MinecraftServer server, ResourceLocation id, EntityType<?> type, String reason) {
        if (EpicFightPatchOwnership.state(type) == EpicFightPatchOwnership.State.FOREIGN) {
            runtimeArmatures.remove(id);
            runtimeArmatureHashes.remove(id);
            armatureState.clear(id);
            broadcastRemove(server, id);
            return false;
        }
        if (server != null && runtimeArmatures.containsKey(id) && hasActiveCombatEntity(server, type)) {
            armatureState.recordDeferred(id, "canonical", reason);
            broadcastUpsert(server, id);
            return false;
        }
        if (EpicFightPatchOwnership.state(type) == EpicFightPatchOwnership.State.OWNED) {
            Armatures.registerEntityTypeArmature(type, Armatures.BIPED);
        }
        runtimeArmatures.remove(id);
        runtimeArmatureHashes.remove(id);
        armatureState.clear(id);
        broadcastRemove(server, id);
        LOGGER.info("EFPI reverted withdrawn synced armature to canonical BIPED side=SERVER id={} reason={}", id, reason);
        return true;
    }

    /** M-24: retries deferred Armature updates once entities exit combat (zero cost when idle). */
    public static synchronized void tickPendingArmatureUpdates(MinecraftServer server) {
        if (FMLEnvironment.dist != Dist.DEDICATED_SERVER || server == null
                || !server.isSameThread() || !armatureState.hasAnyPending()) {
            return;
        }
        if (server.getTickCount() % 20 != 0) {
            return;
        }
        for (ResourceLocation id : armatureState.pendingIds()) {
            EntityType<?> type = ForgeRegistries.ENTITY_TYPES.getValue(id);
            if (type == null) {
                runtimeArmatures.remove(id);
                runtimeArmatureHashes.remove(id);
                armatureState.clear(id);
                continue;
            }
            if (hasActiveCombatEntity(server, type)) {
                continue;
            }
            if (!RendererDiscoveryStore.isRuntimeApproved(id, RendererDiscoveryRuntime.Kind.EXTENDED_HUMANOID)) {
                revertToCanonicalOrDefer(server, id, type, "withdrawn_after_combat");
                dev.nire9734.epicfightposture.sync.PostureSyncEvents.removeWithdrawnTypes(server, Set.of(id));
                continue;
            }
            boolean applied = registerTrustedDedicatedTarget(server, id, RendererDiscoveryRuntime.Kind.EXTENDED_HUMANOID);
            if (applied) {
                LOGGER.info("EFPI deferred synced armature resolved side=SERVER id={} status={} appliedHash={} gen={}",
                        id, armatureState.status(id), armatureState.appliedHash(id), armatureState.generation(id));
                if (!armatureState.hasPendingUpdate(id)) {
                    ForgeExistingPatchRefresh.resyncApprovedType(server, id);
                }
            }
        }
    }

    public static synchronized boolean hasPendingArmatureUpdate(ResourceLocation id) {
        return armatureState.hasPendingUpdate(id);
    }

    /** Full S2C snapshot sent to every joining client (OP and non-OP). */
    public static synchronized SyncedArmatureStatus.Message armatureStatusSnapshot() {
        return armatureState.snapshotMessage();
    }

    /** Size-bounded S2C snapshot packets safe for large modpacks. */
    public static synchronized java.util.List<SyncedArmatureStatus.Message> armatureStatusSnapshots() {
        return armatureState.snapshotMessages();
    }

    private static void broadcastUpsert(MinecraftServer server, ResourceLocation id) {
        if (FMLEnvironment.dist != Dist.DEDICATED_SERVER || server == null || id == null) {
            return;
        }
        dev.nire9734.epicfightposture.network.BridgeNetwork.sendAll(
                server, new dev.nire9734.epicfightposture.network.SyncedArmatureStatusPacket(
                        armatureState.upsertDelta(id)));
    }

    private static void broadcastRemove(MinecraftServer server, ResourceLocation id) {
        if (FMLEnvironment.dist != Dist.DEDICATED_SERVER || server == null || id == null) {
            return;
        }
        dev.nire9734.epicfightposture.network.BridgeNetwork.sendAll(
                server, new dev.nire9734.epicfightposture.network.SyncedArmatureStatusPacket(
                        armatureState.removeDelta(id)));
    }

    /** Returns the current authoritative approval generation for this type. */
    public static synchronized long armatureGeneration(EntityType<?> type) {
        if (type == null) return 0L;
        ResourceLocation id = EntityType.getKey(type);
        return id == null ? 0L : armatureState.generation(id);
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
        ResourceLocation id = EntityType.getKey(type);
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
                SyncedArmatureStatus.Entry remote = SyncedArmatureStatus.CLIENT.entry(id);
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
                    return new SyncedArmatureState.FollowDecision(
                            false, role, remote.status().name());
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
                if (!EntityFollowGate.CLIENT.isAllowed(entityId, entityUuid, remote.generation())) {
                    String deny = EntityFollowGate.CLIENT.denyReason(entityId, entityUuid, remote.generation());
                    return new SyncedArmatureState.FollowDecision(
                            false, SyncedArmatureState.EntityRole.STALE_EXISTING, deny);
                }
                return new SyncedArmatureState.FollowDecision(
                        true, SyncedArmatureState.EntityRole.CURRENT_MATCH,
                        remote.status() == SyncedArmatureState.Status.APPLIED ? "REMOTE_SYNCED_MATCH" : "REMOTE_CANONICAL_MATCH");
            }
            // Integrated-server client checks authoritative server eligibility without comparing custom
            // client rig positions against canonical BIPED.
            SyncedArmatureState.Entry e = id == null ? null : armatureState.entry(id);
            boolean serverEligible = e == null || e.followEligible();
            if (!serverEligible) {
                return armatureState.evaluateFollow(id, true, liveRigValid, true);
            }
            return new SyncedArmatureState.FollowDecision(
                    liveRigValid,
                    liveRigValid ? SyncedArmatureState.EntityRole.CURRENT_MATCH
                            : SyncedArmatureState.EntityRole.STALE_EXISTING,
                    liveRigValid ? "INTEGRATED_CLIENT_VALID" : "INVALID_LIVE_ARMATURE");
        }
        SyncedArmatureState.Entry entry = id == null ? null : armatureState.entry(id);
        String expectedKey = "srv:" + id + ":" + (entry == null ? "none" : entry.status() + ":" + entry.generation());
        boolean matchesExpectedRig;
        if (entry != null && entry.isSyncedApplied()) {
            AssetAccessor<? extends Armature> expectedAcc = runtimeArmatures.get(id);
            Armature expectedArm = expectedAcc == null ? null : expectedAcc.get();
            matchesExpectedRig = expectedArm != null
                    && SyncedArmatureValidator.matchesCachedContract(liveArm, expectedArm, expectedKey);
        } else {
            // M-29 / M-31: canonical state MUST match full Armatures.BIPED deformation contract!
            matchesExpectedRig = SyncedArmatureValidator.matchesCachedContract(
                    liveArm, Armatures.BIPED.get(), expectedKey);
        }
        return armatureState.evaluateFollow(id, true, liveRigValid, matchesExpectedRig);
    }

    public static synchronized SyncedArmatureState.Entry armatureStateEntry(EntityType<?> type) {
        if (type == null) return null;
        ResourceLocation id = EntityType.getKey(type);
        return id == null ? null : armatureState.entry(id);
    }

    /** Records the client's verified canonical 17-joint hash for Server/Client consistency checks. */
    public static synchronized void recordClientArmatureHash(ResourceLocation id, String hash) {
        if (id != null && hash != null) {
            runtimeArmatureHashes.put(id, hash);
        }
    }

    /** Returns the active canonical 17-joint hash for this type, or {@code "canonical"}. */
    public static synchronized String armatureHash(EntityType<?> type) {
        if (type == null) return "canonical";
        ResourceLocation id = EntityType.getKey(type);
        return id == null ? "canonical" : runtimeArmatureHashes.getOrDefault(id, "canonical");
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

    public static synchronized boolean registerDiscoveredAtRuntime(
            EntityType<?> entityType,
            CompatibilityKind kind) {
        return registerDiscoveredAtRuntime(entityType, kind, null);
    }

    /**
     * Installs a client/runtime automatic-compatibility patch with an optional
     * model-specific armature. Dedicated-server registry bootstrap intentionally
     * keeps using the canonical BIPED/SPIDER armatures until body-profile data is
     * part of the trusted discovery protocol.
     */
    public static synchronized boolean registerDiscoveredAtRuntime(
            EntityType<?> entityType,
            CompatibilityKind kind,
            AssetAccessor<? extends Armature> armatureOverride) {
        if (entityType == null || entityType == EntityType.PLAYER || kind == null) {
            return false;
        }

        ResourceLocation id = EntityType.getKey(entityType);
        // Client discovery happens before a multiplayer server can synchronize its
        // policy. Prepare every safe renderer target now; synchronized settings
        // decide whether the lightweight patch is allowed to act after login.
        if (id == null || !PostureServerConfig.mayPrepareAutomaticCompatibility(id)
                || isLocallyExcluded(id) || externallyPatched.contains(id)) {
            traceRegistry(id, "POLICY_OR_EXTERNAL", kind);
            return false;
        }

        EpicFightPatchOwnership.State state = EpicFightPatchOwnership.state(entityType);
        traceRegistry(id, "BEFORE_" + state.name(), kind);
        if (state == EpicFightPatchOwnership.State.UNKNOWN) {
            return false;
        }
        // An addon may have replaced an EFPI patch between world loads.
        // Identity-based ownership checking ensures we never overwrite it.
        if (state == EpicFightPatchOwnership.State.FOREIGN) {
            Set<ResourceLocation> updatedExternal = new HashSet<>(externallyPatched);
            updatedExternal.add(id);
            externallyPatched = Set.copyOf(updatedExternal);
            runtimeArmatures.remove(id);
            runtimeArmatureHashes.remove(id);
            armatureState.clear(id);
            broadcastRemove(net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer(), id);
            LOGGER.debug("EFPI skipped automatic compatibility for {} because another Epic Fight patch owns it",
                    id);
            return false;
        }

        CompatibilityKind previous = registeredByEfpi.get(id);
        if (previous != null && previous != kind && state == EpicFightPatchOwnership.State.OWNED) {
            // The patch class/armature is tied to the earlier renderer kind.
            runtimeRejected.add(id);
            return false;
        }

        try {
            if (state == EpicFightPatchOwnership.State.MISSING) {
                registerRuntime(entityType, kind, armatureOverride);
                if (!EpicFightPatchOwnership.recordRuntimeRegistration(entityType)) {
                    traceRegistry(id, "OWNERSHIP_RECORD_FAILED", kind);
                    runtimeRejected.add(id);
                    return false;
                }
            } else {
                Armatures.registerEntityTypeArmature(entityType,
                        kind == CompatibilityKind.VANILLA_SPIDER ? Armatures.SPIDER
                                : armatureOverride != null ? armatureOverride : Armatures.BIPED);
            }
            registeredByEfpi.put(id, kind);
            runtimeRejected.remove(id);
            if (armatureOverride != null) {
                runtimeArmatures.put(id, armatureOverride);
            } else {
                // A successful null override selected the canonical armature,
                // including EXTENDED_HUMANOID. Never recover an older custom rig.
                runtimeArmatures.remove(id);
            }

            Map<ResourceLocation, CompatibilityKind> updated = new HashMap<>(cachedDetected);
            CompatibilityKind previousDetected = updated.put(id, kind);
            if (previousDetected != null && previousDetected != kind) {
                LOGGER.debug("EFPI renderer compatibility kind changed for {} from {} to {}; using the latest scan",
                        id, previousDetected, kind);
            }
            cachedDetected = Map.copyOf(updated);
            traceRegistry(id, "REGISTERED", kind);
            return true;
        } catch (Throwable throwable) {
            LOGGER.warn("Failed to install runtime automatic compatibility patch for {}", id, throwable);
            return false;
        }
    }

    /** Revalidate provider ownership and recover it if a world reload cleared it. */
    public static synchronized boolean refreshRuntimeArmature(
            EntityType<?> entityType,
            CompatibilityKind kind,
            AssetAccessor<? extends Armature> armatureOverride) {
        if (entityType == null || entityType == EntityType.PLAYER
                || kind == null || armatureOverride == null) {
            return false;
        }

        ResourceLocation id = EntityType.getKey(entityType);
        if (id == null || externallyPatched.contains(id) || registeredByEfpi.get(id) != kind) {
            return false;
        }

        return registerDiscoveredAtRuntime(entityType, kind, armatureOverride);
    }

    /**
     * Epic Fight can rebuild its provider maps on integrated-server world
     * changes without rebuilding the client renderers. Rebind only a missing
     * EFPI-owned provider; never replace an unknown or addon-owned one.
     */
    public static synchronized void recoverClientRegistrationsOnWorldJoin() {
        if (FMLEnvironment.dist != Dist.CLIENT
                || !PostureServerConfig.isLocalAutomaticCompatibilityEnabled()) {
            return;
        }
        for (Map.Entry<ResourceLocation, CompatibilityKind> entry : Map.copyOf(registeredByEfpi).entrySet()) {
            ResourceLocation id = entry.getKey();
            if (runtimeRejected.contains(id)) {
                continue;
            }
            EntityType<?> type = ForgeRegistries.ENTITY_TYPES.getValue(id);
            if (type == null) {
                continue;
            }
            EpicFightPatchOwnership.State state = EpicFightPatchOwnership.state(type);
            if (state == EpicFightPatchOwnership.State.MISSING
                    || state == EpicFightPatchOwnership.State.OWNED) {
                if (!registerDiscoveredAtRuntime(type, entry.getValue(), runtimeArmatures.get(id))) {
                    runtimeRejected.add(id);
                }
            } else if (state == EpicFightPatchOwnership.State.FOREIGN
                    || state == EpicFightPatchOwnership.State.UNKNOWN) {
                runtimeRejected.add(id);
            }
        }
    }

    /**
     * Called before Epic Fight constructs an entity's capability. Its provider
     * captures the patch at construction time; restoring the registry only on
     * player login is too late for mobs loaded from a saved world.
     *
     * <p>Keep the expensive armature/registry work on the exceptional missing-
     * provider path. Newly spawned mobs with an intact provider are untouched.</p>
     */
    public static synchronized void recoverClientProviderBeforeEntityAttachment(EntityType<?> entityType) {
        if (FMLEnvironment.dist != Dist.CLIENT || entityType == null
                || !PostureServerConfig.isLocalAutomaticCompatibilityEnabled()) {
            return;
        }
        ResourceLocation id = EntityType.getKey(entityType);
        CompatibilityKind kind = registeredByEfpi.get(id);
        if (kind == null || runtimeRejected.contains(id)) {
            return;
        }
        EpicFightPatchOwnership.State state = EpicFightPatchOwnership.state(entityType);
        if (state == EpicFightPatchOwnership.State.MISSING) {
            if (!registerDiscoveredAtRuntime(entityType, kind, runtimeArmatures.get(id))) {
                runtimeRejected.add(id);
            }
        } else if (state == EpicFightPatchOwnership.State.FOREIGN
                || state == EpicFightPatchOwnership.State.UNKNOWN) {
            runtimeRejected.add(id);
        }
    }

    /**
     * Leaves an already-installed EFPI patch physically registered but inert.
     * This is used when a later renderer scan cannot safely rebuild the matching
     * runtime armature. Retaining ownership lets a subsequent scan retry cleanly.
     */
    public static synchronized void rejectRuntimeCompatibility(EntityType<?> entityType) {
        if (entityType == null) {
            return;
        }
        ResourceLocation id = EntityType.getKey(entityType);
        if (id != null && registeredByEfpi.containsKey(id)) {
            runtimeRejected.add(id);
        }
    }

    /**
     * Match client-owned lightweight patches to the renderers that actually passed
     * this scan. A previous failed/replaced model stays inert, while a later
     * successful renderer scan can reactivate an existing EFPI-owned patch.
     *
     * <p>Only used on the client. Server-side authority and ownership are unchanged.</p>
     */
    public static synchronized void reconcileClientRuntimeCompatibility(
            Set<ResourceLocation> verified) {
        ClientRuntimeCompatibilityReconciler.reconcile(
                registeredByEfpi.keySet(), verified, runtimeRejected);
    }

    public static boolean isCompatibilityBlacklisted(EntityType<?> entityType) {
        return entityType == null || PostureServerConfig.isBlacklisted(EntityType.getKey(entityType));
    }

    /** Stores renderer targets that passed the current client compatibility preparation in memory. */
    public static synchronized void replaceDetectedCache(
            Set<ResourceLocation> vanillaHumanoid,
            Set<ResourceLocation> extendedHumanoid,
            Set<ResourceLocation> vanillaSpider) {
        cachedDetected = buildKindMap(vanillaHumanoid, extendedHumanoid, vanillaSpider);
    }

    private static boolean compatibilityKindEnabled(CompatibilityKind kind) {
        return switch (kind) {
            case VANILLA_HUMANOID -> PostureServerConfig.vanillaHumanoidCompatibilityEnabled();
            case EXTENDED_HUMANOID -> PostureServerConfig.extendedHumanoidCompatibilityEnabled();
            case VANILLA_SPIDER -> PostureServerConfig.vanillaSpiderCompatibilityEnabled();
        };
    }

    private static Map<ResourceLocation, CompatibilityKind> buildKindMap(
            Set<ResourceLocation> vanillaHumanoid,
            Set<ResourceLocation> extendedHumanoid,
            Set<ResourceLocation> vanillaSpider) {
        Set<ResourceLocation> vanilla = vanillaHumanoid == null ? Set.of() : vanillaHumanoid;
        Set<ResourceLocation> extended = extendedHumanoid == null ? Set.of() : extendedHumanoid;
        Set<ResourceLocation> spider = vanillaSpider == null ? Set.of() : vanillaSpider;

        Set<ResourceLocation> ambiguous = new HashSet<>();
        collectOverlap(ambiguous, vanilla, extended);
        collectOverlap(ambiguous, vanilla, spider);
        collectOverlap(ambiguous, extended, spider);
        if (!ambiguous.isEmpty()) {
            LOGGER.warn("EFPI ignored {} target(s) with ambiguous renderer classification", ambiguous.size());
        }

        Map<ResourceLocation, CompatibilityKind> result = new HashMap<>();
        addKind(result, vanilla, ambiguous, CompatibilityKind.VANILLA_HUMANOID);
        addKind(result, extended, ambiguous, CompatibilityKind.EXTENDED_HUMANOID);
        addKind(result, spider, ambiguous, CompatibilityKind.VANILLA_SPIDER);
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

    private static void addKind(
            Map<ResourceLocation, CompatibilityKind> result,
            Set<ResourceLocation> ids,
            Set<ResourceLocation> ambiguous,
            CompatibilityKind kind) {
        for (ResourceLocation id : ids) {
            if (id != null && !ambiguous.contains(id)) {
                result.put(id, kind);
            }
        }
    }

    private static void registerRuntime(
            EntityType<?> entityType,
            CompatibilityKind kind,
            AssetAccessor<? extends Armature> armatureOverride) {
        switch (kind) {
            case VANILLA_HUMANOID, EXTENDED_HUMANOID -> {
                Armatures.registerEntityTypeArmature(
                        entityType,
                        armatureOverride != null ? armatureOverride : Armatures.BIPED
                );
                EntityPatchProvider.putCustomEntityPatch(entityType, guardedHumanoidFactory());
            }
            case VANILLA_SPIDER -> {
                Armatures.registerEntityTypeArmature(entityType, Armatures.SPIDER);
                EntityPatchProvider.putCustomEntityPatch(entityType, guardedSpiderFactory());
            }
        }
    }

    private static void registerIntoEvent(
            EntityPatchRegistryEvent event,
            EntityType<?> entityType,
            CompatibilityKind kind) {
        switch (kind) {
            case VANILLA_HUMANOID, EXTENDED_HUMANOID -> {
                AssetAccessor<? extends Armature> selected = Armatures.BIPED;
                if (FMLEnvironment.dist == Dist.DEDICATED_SERVER && kind == CompatibilityKind.EXTENDED_HUMANOID) {
                    ResourceLocation id = EntityType.getKey(entityType);
                    HumanoidJointPositions synced = RendererDiscoveryStore.approvedSkeleton(id);
                    if (synced != null) {
                        var dims = entityType.getDimensions();
                        String dimErr = synced.validateForEntity(dims.width, dims.height);
                        if (dimErr == null) {
                            var built = SyncedArmatureValidator.buildAndValidate(id, synced, Armatures.BIPED.get());
                            if (built.valid()) {
                                selected = built.accessor();
                                runtimeArmatures.put(id, selected);
                                runtimeArmatureHashes.put(id, built.hash());
                                armatureState.recordApplied(id, built.hash(), synced);
                                armatureState.recordContractHash(id,
                                        SyncedArmatureValidator.contractOf(built.armature()).contractHash());
                                LOGGER.info("EFPI synced armature restored side=SERVER id={} hash={} gen={} joints={}",
                                        id, built.hash(), armatureState.generation(id), HumanoidJointPositions.JOINT_COUNT);
                            } else {
                                // M-26: persisted cache entry failed armature build verification.
                                armatureState.recordRejectedInvalid(id, false, built.error());
                                LOGGER.warn("EFPI rejected persisted synced armature for {}: {}", id, built.error());
                            }
                        } else {
                            // M-26: persisted cache entry failed EntityType dimension consistency.
                            armatureState.recordRejectedInvalid(id, false, dimErr);
                            LOGGER.warn("EFPI rejected persisted synced armature for {}: {}", id, dimErr);
                        }
                    } else if (RendererDiscoveryStore.skeletonConflicts().contains(id)) {
                        armatureState.recordWithheldConflict(id, false, "persisted_conflict");
                    } else {
                        armatureState.recordApplied(id, "canonical", null);
                        armatureState.recordContractHash(id,
                                SyncedArmatureValidator.contractOf(Armatures.BIPED.get()).contractHash());
                    }
                }
                Armatures.registerEntityTypeArmature(entityType, selected);
                event.getTypeEntry().put(entityType, guardedHumanoidFactory());
            }
            case VANILLA_SPIDER -> {
                Armatures.registerEntityTypeArmature(entityType, Armatures.SPIDER);
                event.getTypeEntry().put(entityType, guardedSpiderFactory());
            }
        }
    }

    /**
     * Epic Fight selects a provider by EntityType, but Forge PartEntity instances
     * carry the same type as their multipart parent. Never construct a living
     * patch for one of those children (or for an unsupported multipart parent).
     * Returning a null patch makes EntityPatchProvider.hasCapability() false.
     */
    private static Function<Entity, Supplier<EntityPatch<?>>> guardedHumanoidFactory() {
        return entity -> canPreparePatch(entity)
                ? LightweightHumanoidPatch::new : () -> null;
    }

    private static Function<Entity, Supplier<EntityPatch<?>>> guardedSpiderFactory() {
        return entity -> canPreparePatch(entity)
                ? LightweightSpiderPatch::new : () -> null;
    }

    private static boolean canPreparePatch(Entity entity) {
        if (!(entity instanceof LivingEntity)) {
            traceFactory(entity, AutomaticPatchSafety.AttachmentDecision.NOT_LIVING, false);
            return false;
        }
        AutomaticPatchSafety.AttachmentDecision decision = AutomaticPatchSafety.attachmentDecision(
                true, STRUCTURAL_MULTIPART.get(entity.getClass()), entity::isMultipartEntity);
        boolean allowed = decision == AutomaticPatchSafety.AttachmentDecision.ALLOWED
                && PostureServerConfig.canPrepareAutomaticPatch(EntityType.getKey(entity.getType()));
        if (!allowed && decision == AutomaticPatchSafety.AttachmentDecision.STRUCTURAL_MULTIPART
                && entity instanceof LivingEntity living
                && PostureServerConfig.canPrepareAutomaticPatch(EntityType.getKey(entity.getType()))
                && ForgeMultipartParentBridge.evaluateDiagnostic(living,
                        EpicFightPatchOwnership.state(living.getType()) != EpicFightPatchOwnership.State.OWNED)) {
            allowed = true;
        }
        traceFactory(entity, decision, allowed);
        return allowed;
    }

    private static void traceRegistry(ResourceLocation id, String stage, CompatibilityKind kind) {
        try {
            if (PatchAdmissionDiagnostics.first("forge registry " + id + " " + stage + " " + kind))
                LOGGER.info("EFPI PATCH TRACE forge registry id={} stage={} kind={}", id, stage, kind);
        } catch (RuntimeException | LinkageError ignored) {}
    }

    private static void traceFactory(Entity entity, AutomaticPatchSafety.AttachmentDecision decision, boolean allowed) {
        if (entity == null) return;
        try {
            ResourceLocation id = EntityType.getKey(entity.getType());
            String cls = entity.getClass().getName();
            if (PatchAdmissionDiagnostics.first("forge factory " + id + " " + cls + " " + decision + " " + allowed + " " + Thread.currentThread().getName())) {
                LOGGER.info("EFPI PATCH TRACE forge factory id={} class={} safety={} allowed={} {}",
                        id, cls, decision, allowed, MoreHitboxesMultipartCompatibility.describe(
                                entity.getClass(), Entity.class, Mob.class));
            }
        } catch (RuntimeException | LinkageError ignored) {}
    }

    /** Observe a missing capability even when the provider factory was never called. */
    public static void traceMissingPatch(LivingEntity entity) {
        try {
            ResourceLocation id = EntityType.getKey(entity.getType());
            String cls = entity.getClass().getName();
            if (!PatchAdmissionDiagnostics.first("forge missing " + id + " " + cls)) return;
            LOGGER.info("EFPI PATCH TRACE forge missing id={} class={} provider={} tracked={} enabled={} {}",
                    id, cls, EpicFightPatchOwnership.state(entity.getType()), isRegisteredByEfpi(id),
                    isCompatibilityEnabled(id), MoreHitboxesMultipartCompatibility.describe(
                            entity.getClass(), Entity.class, Mob.class));
        } catch (RuntimeException | LinkageError ignored) {}
    }

    private static boolean isLocallyExcluded(ResourceLocation id) {
        return PostureServerConfig.isLocalSafetyExcluded(id);
    }

    private VanillaHumanoidCompat() {
    }
}
