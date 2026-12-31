package dev.nire9734.epicfightposture.neoforge.compat;

import com.mojang.logging.LogUtils;
import dev.nire9734.epicfightposture.ExecutionRange;
import dev.nire9734.epicfightposture.ExecutionVictimProtection;
import dev.nire9734.epicfightposture.HookGuard;
import dev.nire9734.epicfightposture.MultipartJointBinder;
import dev.nire9734.epicfightposture.MultipartParentPolicy;
import dev.nire9734.epicfightposture.MultipartRuntimeController;
import dev.nire9734.epicfightposture.NeoForgePostureServerEvents;
import dev.nire9734.epicfightposture.PatchAdmissionDiagnostics;
import dev.nire9734.epicfightposture.client.ClientExecutionProtection;
import dev.nire9734.epicfightposture.client.ClientPostureStore;
import dev.nire9734.epicfightposture.compat.humanoid.runtime.epicfight.SyncedArmatureValidator;
import dev.nire9734.epicfightposture.neoforge.network.NeoForgePostureSync;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.entity.PartEntity;
import org.slf4j.Logger;
import yesman.epicfight.api.animation.Joint;
import yesman.epicfight.api.animation.Pose;
import yesman.epicfight.api.model.Armature;
import yesman.epicfight.api.utils.math.OpenMatrix4f;
import yesman.epicfight.gameasset.Animations;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.EntityPatch;
import yesman.epicfight.world.capabilities.entitypatch.GlobalMobPatch;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Thin NeoForge 1.21.1 adapter connecting live multipart parent entities to the
 * shared loader-independent {@link MultipartRuntimeController}.
 *
 * <p>Default production behavior remains completely unchanged and rejects
 * structural multipart entities unless either
 * {@link MultipartParentPolicy#PRODUCTION_CANDIDATE_PROPERTY} or
 * {@link MultipartParentPolicy#DIAGNOSTIC_ALLOW_PROPERTY} is explicitly set.</p>
 */
public final class NeoForgeMultipartParentBridge {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int MAX_PARTS = 64;
    public static final String DIAGNOSTIC_FOLLOW_PROPERTY = "efpi.diagnosticMultipartFollow";

    private static final MultipartRuntimeController CONTROLLER = new MultipartRuntimeController();
    private static final dev.nire9734.epicfightposture.compat.humanoid.EntityFollowGate.ServerTracker SERVER_FOLLOW_GATE =
            new dev.nire9734.epicfightposture.compat.humanoid.EntityFollowGate.ServerTracker();

    private static void syncFollowGate(Mob mob, boolean allowed, boolean forceSend) {
        long approvalGen = NeoForgeAutoCompatibility.armatureGeneration(mob.getType());
        var msg = SERVER_FOLLOW_GATE.prepareUpdate(mob.getId(), mob.getUUID(), approvalGen, allowed, forceSend);
        if (msg != null) {
            net.neoforged.neoforge.network.PacketDistributor.sendToPlayersTrackingEntityAndSelf(
                    mob, new dev.nire9734.epicfightposture.neoforge.network.EntityFollowGatePayload(msg));
        }
    }

    private static void revokeFollowGate(Mob mob) {
        var deny = SERVER_FOLLOW_GATE.prepareDenyAndForget(mob.getId(), mob.getUUID());
        if (deny != null) {
            net.neoforged.neoforge.network.PacketDistributor.sendToPlayersTrackingEntityAndSelf(
                    mob, new dev.nire9734.epicfightposture.neoforge.network.EntityFollowGatePayload(deny));
        }
    }

    private static void syncFollowGateToPlayer(net.minecraft.server.level.ServerPlayer player, Mob mob, boolean allowed) {
        if (!allowed) {
            // If previously allowed, revoke for all existing trackers too.
            revokeFollowGate(mob);
        }
        long approvalGen = NeoForgeAutoCompatibility.armatureGeneration(mob.getType());
        var msg = SERVER_FOLLOW_GATE.prepareUpdate(mob.getId(), mob.getUUID(), approvalGen, allowed, true);
        if (msg != null) {
            net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(
                    player, new dev.nire9734.epicfightposture.neoforge.network.EntityFollowGatePayload(msg));
        }
    }

    private static boolean hasValidOwnedParts(Mob mob, PartEntity<?>[] rawParts) {
        if (rawParts == null || rawParts.length == 0 || rawParts.length > MAX_PARTS) {
            return false;
        }
        for (PartEntity<?> p : rawParts) {
            Entity asEntity = p;
            if (p == null || p.isRemoved() || p.getParent() != mob || p.level() != mob.level()
                    || (asEntity instanceof LivingEntity)) {
                return false;
            }
        }
        return true;
    }

    /** Sends the current server-side follow establishment state when a player starts tracking. */
    public static void onStartTracking(net.minecraft.server.level.ServerPlayer player, LivingEntity entity) {
        if (!MultipartParentPolicy.isAnyAdmissionEnabled() || player == null
                || !(entity instanceof Mob mob) || entity.level() == null || entity.level().isClientSide()) {
            return;
        }
        if (!NeoForgeAutoCompatibility.isStructuralMultipart(mob.getClass())) {
            return;
        }
        if (!isFollowEnabled()) {
            syncFollowGateToPlayer(player, mob, false);
            return;
        }
        EntityPatch<?> patch = EpicFightCapabilities.getEntityPatch(mob, EntityPatch.class);
        if (!(patch instanceof NeoForgeLightweightHumanoidPatch<?> humanoid)) {
            syncFollowGateToPlayer(player, mob, false);
            return;
        }
        Armature arm = humanoid.getArmature();
        boolean ownershipOwned = NeoForgeAutoCompatibility.isOwnedByEfpi(mob.getType());
        boolean partsValid = hasValidOwnedParts(mob, mob.getParts());
        boolean followEstablished = arm != null && partsValid
                && CONTROLLER.isFollowEstablished(
                        keyOf(mob), mob, MultipartParentPolicy.activeMode(), CONTROLLER.tokenOf(arm));
        boolean armatureEligible = arm != null
                && NeoForgeAutoCompatibility.evaluateFollowEligibility(
                        mob.getType(), arm, false, mob.getId(), mob.getUUID()).allowed();
        boolean allowed = mob.isAlive() && !mob.isRemoved()
                && ownershipOwned
                && followEstablished
                && armatureEligible;
        syncFollowGateToPlayer(player, mob, allowed);
    }

    private record EvalOutcome(
            MultipartParentPolicy.EligibilityDecision decision,
            MultipartParentPolicy.AdmissionMode mode,
            long tick,
            int parts,
            String partOffsetSample,
            int stable,
            boolean externallyOwned
    ) {
        boolean allowed() {
            return MultipartParentPolicy.isAllowed(decision);
        }

        boolean isTransientHold() {
            return decision == MultipartParentPolicy.EligibilityDecision.HOLD_STABILIZING;
        }
    }

    static {
        ExecutionRange.installDiagnosticMultipartAdmitted(NeoForgeMultipartParentBridge::isExecutionPlacementAllowed);
    }

    private NeoForgeMultipartParentBridge() {}

    public static boolean isFollowEnabled() {
        return MultipartParentPolicy.isProductionCandidateEnabled()
                || (MultipartParentPolicy.isDiagnosticOptInEnabled()
                && Boolean.getBoolean(DIAGNOSTIC_FOLLOW_PROPERTY));
    }

    public static boolean isExecutionPlacementAllowed(LivingEntity target) {
        if (!MultipartParentPolicy.isAnyAdmissionEnabled()
                || target == null || target.level() == null
                || !target.isAlive() || target.isRemoved()) {
            return false;
        }
        if (!NeoForgeAutoCompatibility.isStructuralMultipart(target.getClass())) {
            return false;
        }
        MultipartRuntimeController.TrackKey key = keyOf(target);
        if (!CONTROLLER.isAdmittedInstance(key, target)) {
            return false;
        }
        if (!NeoForgeAutoCompatibility.isOwnedByEfpi(target.getType())) {
            return false;
        }
        EntityPatch<?> patch = EpicFightCapabilities.getEntityPatch(target, EntityPatch.class);
        return patch instanceof NeoForgeLightweightHumanoidPatch<?>;
    }

    private static MultipartRuntimeController.TrackKey keyOf(LivingEntity entity) {
        Level level = entity.level();
        boolean clientSide = level != null && level.isClientSide();
        String levelKey = level == null ? "null" : level.dimension().location().toString();
        return CONTROLLER.keyOf(clientSide, level, levelKey, entity.getUUID());
    }

    public static boolean isQuarantined(LivingEntity entity) {
        if (entity == null || !CONTROLLER.hasQuarantined()) {
            return false;
        }
        return CONTROLLER.isQuarantined(keyOf(entity));
    }

    /**
     * Zero-side-effect check distinguishing transient {@code HOLD_STABILIZING}
     * from genuine attach failures, quarantine, or external ownership (FIX.5).
     */
    public static boolean isTransientHoldStabilizing(LivingEntity entity) {
        if (!MultipartParentPolicy.isAnyAdmissionEnabled() || entity == null || entity.level() == null) {
            return false;
        }
        if (!NeoForgeAutoCompatibility.isStructuralMultipart(entity.getClass())) {
            return false;
        }
        MultipartRuntimeController.TrackKey key = keyOf(entity);
        return !CONTROLLER.isQuarantined(key)
                && !CONTROLLER.isOwnerUnavailable(key)
                && NeoForgeAutoCompatibility.isOwnedByEfpi(entity.getType())
                && CONTROLLER.lastDecision(key) == MultipartParentPolicy.EligibilityDecision.HOLD_STABILIZING;
    }

    /** M-19: quarantine an entity when patch rollback itself could not complete cleanly. */
    static void quarantineFailedRefresh(Mob mob) {
        if (mob == null || mob.level() == null) return;
        MultipartRuntimeController.TrackKey key = keyOf(mob);
        CONTROLLER.markFailedAttach(key);
        if (CONTROLLER.markQuarantined(key)) {
            EntityPatch<?> existing = EpicFightCapabilities.getEntityPatch(mob, EntityPatch.class);
            quarantineCleanup(mob, existing, key.clientSide());
        }
    }

    public static boolean evaluateParent(LivingEntity parent, boolean externallyOwned) {
        if (!MultipartParentPolicy.isAnyAdmissionEnabled() || parent == null) {
            return false;
        }
        EvalOutcome outcome = evaluateOutcome(parent, externallyOwned);
        return outcome != null && outcome.allowed();
    }

    private static EvalOutcome evaluateOutcome(LivingEntity parent, boolean externallyOwned) {
        if (!MultipartParentPolicy.isAnyAdmissionEnabled() || parent == null) {
            return null;
        }
        MultipartRuntimeController.TrackKey key = keyOf(parent);
        if (CONTROLLER.isQuarantined(key)) {
            return null;
        }
        Level level = parent.level();
        long tick = level == null ? 0L : level.getGameTime();
        MultipartParentPolicy.AdmissionMode mode = MultipartParentPolicy.activeMode();

        List<MultipartParentPolicy.PartObservation> parts = new ArrayList<>();
        double maxDist = 0.0;
        String offsetSample = "none";
        try {
            PartEntity<?>[] rawParts = parent.getParts();
            if (rawParts != null && rawParts.length > 0 && rawParts.length <= MAX_PARTS) {
                for (PartEntity<?> child : rawParts) {
                    if (child == null) {
                        parts.clear();
                        break;
                    }
                    Entity asEntity = child;
                    boolean owned = !(asEntity instanceof LivingEntity)
                            && child.getParent() == parent
                            && child.level() == level
                            && !child.isRemoved()
                            && !child.isMultipartEntity();
                    AABB box = child.getBoundingBox();
                    var obs = new MultipartParentPolicy.PartObservation(
                            child.getId(),
                            owned ? parent.getId() : -1,
                            owned,
                            box.minX, box.minY, box.minZ,
                            box.maxX, box.maxY, box.maxZ
                    );
                    double dist = obs.distanceFromParent(parent.getX(), parent.getY(), parent.getZ());
                    if (dist >= maxDist) {
                        maxDist = dist;
                        offsetSample = String.format(Locale.ROOT, "(%.2f, %.2f, %.2f) d=%.2f owned=%s",
                                obs.centerX() - parent.getX(),
                                obs.centerY() - parent.getY(),
                                obs.centerZ() - parent.getZ(),
                                dist, owned);
                    }
                    parts.add(obs);
                }
            }
        } catch (RuntimeException | LinkageError failure) {
            parts.clear();
        }

        var snap = new MultipartParentPolicy.GenerationSnapshot(
                tick,
                MultipartRuntimeController.observerGen(key),
                parent.getId(),
                true,
                parent.isAlive(),
                parent.isRemoved(),
                parent.getX(),
                parent.getY(),
                parent.getZ(),
                0,
                parts
        );
        var decision = CONTROLLER.observe(
                mode,
                key,
                snap,
                externallyOwned,
                MultipartParentPolicy.isProductionCandidateEnabled(),
                MultipartParentPolicy.isDiagnosticOptInEnabled()
        );
        int stable = CONTROLLER.consecutiveStableTicks(key);

        if (PatchAdmissionDiagnostics.first("neo-multipart-diag " + key.clientSide() + " " + key.parentUuid() + " " + decision)) {
            LOGGER.info("EFPI NEOFORGE MULTIPART DIAG mode={} side={} id={} uuid={} level={} tick={} parts={} stable={} external={} maxPart={} decision={}",
                    mode, key.clientSide() ? "CLIENT" : "SERVER", parent.getId(), key.parentUuid(), key.levelKey(),
                    tick, parts.size(), stable, externallyOwned, offsetSample, decision);
        }
        return new EvalOutcome(decision, mode, tick, parts.size(), offsetSample, stable, externallyOwned);
    }

    public static void tickEntity(LivingEntity entity) {
        if (!MultipartParentPolicy.isAnyAdmissionEnabled() || entity == null || entity.level() == null) {
            return;
        }
        if (!NeoForgeAutoCompatibility.isStructuralMultipart(entity.getClass())) {
            return;
        }
        MultipartRuntimeController.TrackKey key = keyOf(entity);
        if (CONTROLLER.isQuarantined(key)) {
            return;
        }
        boolean ownedByEfpi = NeoForgeAutoCompatibility.isOwnedByEfpi(entity.getType());
        boolean foreignOwner = NeoForgeAutoCompatibility.isExternallyPatched(entity.getType());
        long nowTick = entity.level().getGameTime();
        if (!ownedByEfpi && !foreignOwner) {
            EntityPatch<?> current = EpicFightCapabilities.getEntityPatch(entity, EntityPatch.class);
            boolean isOurPatch = current instanceof NeoForgeLightweightHumanoidPatch<?>;
            // FIX.3: On Dedicated Server before initial OP discovery registers this EntityType,
            // keep Posture/follow/overrides disabled WITHOUT escalating to terminal quarantine.
            boolean dedicatedServer = !key.clientSide()
                    && net.neoforged.fml.loading.FMLEnvironment.dist == net.neoforged.api.distmarker.Dist.DEDICATED_SERVER;
            var typeId = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
            boolean alreadyApproved = !dedicatedServer
                    || dev.nire9734.epicfightposture.compat.humanoid.RendererDiscoveryStore.isRuntimeApproved(typeId);
            if (dedicatedServer && CONTROLLER.isAwaitingInitialRegistration(
                    key, true, isOurPatch, alreadyApproved)) {
                CONTROLLER.pauseFollowForHold(key);
                if (entity instanceof Mob heldMob) {
                    revokeFollowGate(heldMob);
                }
                if (PatchAdmissionDiagnostics.first("neo-multipart-await-init " + key.parentUuid())) {
                    LOGGER.info("EFPI NEOFORGE MULTIPART HOLD_AWAITING_INITIAL_REGISTRATION side=SERVER type={} uuid={} owner=MISSING; waiting for discovery approval",
                            entity.getType(), key.parentUuid());
                }
                return;
            }
            boolean escalate = CONTROLLER.recordOwnerUnavailable(key, nowTick);
            if (!key.clientSide() && entity instanceof Mob heldMob) {
                revokeFollowGate(heldMob);
            }
            if (escalate && entity instanceof Mob mob) {
                // M-20: release EFPI-owned state even when the patch itself disappeared or reverted
                // to GlobalMobPatch; never stop animations on a foreign mod's patch.
                boolean isForeignPatch = current != null && !isOurPatch && current.getClass() != GlobalMobPatch.class;
                if (CONTROLLER.markQuarantined(key)) {
                    quarantineCleanup(mob, isOurPatch ? current : null, key.clientSide());
                    LOGGER.warn("EFPI NEOFORGE MULTIPART QUARANTINED side={} type={} uuid={} tick={} foreignPatch={} decision=OWNER_UNAVAILABLE_TIMEOUT",
                            key.clientSide() ? "CLIENT" : "SERVER", mob.getType(), key.parentUuid(), nowTick, isForeignPatch);
                }
            } else if (PatchAdmissionDiagnostics.first("neo-multipart-owner-missing " + key.clientSide() + " " + key.parentUuid())) {
                LOGGER.info("EFPI NEOFORGE MULTIPART HOLD_OWNER_UNAVAILABLE side={} type={} uuid={}; follow and overrides paused",
                        key.clientSide() ? "CLIENT" : "SERVER", entity.getType(), key.parentUuid());
            }
            return;
        }
        CONTROLLER.clearOwnerUnavailable(key);
        EvalOutcome outcome = evaluateOutcome(entity, foreignOwner);
        if (outcome == null || !(entity instanceof Mob mob)) {
            return;
        }
        EntityPatch<?> existing = EpicFightCapabilities.getEntityPatch(mob, EntityPatch.class);
        if (outcome.allowed() && (existing == null || existing.getClass() == GlobalMobPatch.class)) {
            if (CONTROLLER.isFailedAttach(key)) {
                return;
            }
            if (NeoForgeAutoCompatibility.isRegisteredSpider(mob.getType())) {
                CONTROLLER.markFailedAttach(key);
                return;
            }
            boolean refreshed = NeoForgeExistingPatchRefresh.refreshSingle(mob, entity.level());
            if (refreshed) {
                CONTROLLER.markAdmitted(key, mob, isFollowEnabled());
                if (!key.clientSide()) {
                    HookGuard.run("neoforge multipart initial posture sync", () -> NeoForgePostureSync.syncInitialNow(mob));
                }
            } else {
                CONTROLLER.markFailedAttach(key);
            }
        } else if (outcome.allowed() && existing instanceof NeoForgeLightweightHumanoidPatch<?>) {
            CONTROLLER.markAdmitted(key, mob, isFollowEnabled());
        } else if (!outcome.allowed() && existing instanceof NeoForgeLightweightHumanoidPatch<?>) {
            if (outcome.isTransientHold()) {
                CONTROLLER.pauseFollowForHold(key);
                if (!key.clientSide()) {
                    revokeFollowGate(mob);
                }
                return;
            }
            if (CONTROLLER.markQuarantined(key)) {
                quarantineCleanup(mob, existing, key.clientSide());
                LOGGER.warn("EFPI NEOFORGE MULTIPART QUARANTINED side={} type={} uuid={} tick={} parts={} stable={} external={} partOffset={} decision={}",
                        key.clientSide() ? "CLIENT" : "SERVER", mob.getType(), key.parentUuid(),
                        outcome.tick(), outcome.parts(), outcome.stable(), outcome.externallyOwned(),
                        outcome.partOffsetSample(), outcome.decision());
            }
        }
    }

    private static void updatePartFollow(
            MultipartRuntimeController.TrackKey key, Mob mob, NeoForgeLightweightHumanoidPatch<?> patch, boolean clientSide) {
        if (!mob.isAlive() || mob.isRemoved()) {
            CONTROLLER.clearFollow(key);
            if (clientSide) {
                dev.nire9734.epicfightposture.compat.humanoid.EntityFollowGate.CLIENT.remove(mob.getId(), mob.getUUID());
            } else {
                revokeFollowGate(mob);
            }
            return;
        }
        Armature arm = patch.getArmature();
        // Skeleton eligibility check (distinct from actual Part binding/follow state below).
        var followDecision = NeoForgeAutoCompatibility.evaluateFollowEligibility(
                mob.getType(), arm, clientSide, mob.getId(), mob.getUUID());
        if (!followDecision.allowed()) {
            CONTROLLER.clearFollow(key);
            if (!clientSide) {
                revokeFollowGate(mob);
            }
            if (PatchAdmissionDiagnostics.first("neo-multipart-follow-ineligible " + clientSide + " "
                    + key.parentUuid() + " " + followDecision.reason())) {
                var entry = NeoForgeAutoCompatibility.armatureStateEntry(mob.getType());
                LOGGER.warn("EFPI NEOFORGE MULTIPART FOLLOW PAUSED side={} type={} uuid={} role={} reason={} status={} requestedHash={} appliedHash={}",
                        clientSide ? "CLIENT" : "SERVER", mob.getType(), key.parentUuid(),
                        followDecision.role(), followDecision.reason(),
                        entry == null ? "NONE" : entry.status(),
                        entry == null ? "canonical" : entry.requestedHash(),
                        entry == null ? "canonical" : entry.appliedHash());
            }
            return;
        }
        PartEntity<?>[] rawParts = mob.getParts();
        if (arm == null || rawParts == null || rawParts.length == 0 || rawParts.length > MAX_PARTS) {
            CONTROLLER.clearFollow(key);
            if (!clientSide) {
                revokeFollowGate(mob);
            }
            return;
        }
        long skelGen = CONTROLLER.tokenOf(arm);
        var entityPos = new MultipartJointBinder.Vec3(mob.getX(), mob.getY(), mob.getZ());
        List<MultipartJointBinder.PartSample> samples = new ArrayList<>(rawParts.length);
        Map<Integer, MultipartRuntimeController.PartMutator> mutators = new HashMap<>(rawParts.length * 2);
        for (PartEntity<?> p : rawParts) {
            Entity asEntity = p;
            if (p == null || p.isRemoved() || p.getParent() != mob || p.level() != mob.level()
                    || (asEntity instanceof LivingEntity)) {
                CONTROLLER.clearFollow(key);
                if (!clientSide) {
                    revokeFollowGate(mob);
                }
                return;
            }
            AABB box = p.getBoundingBox();
            var c = box.getCenter();
            var worldCenter = new MultipartJointBinder.Vec3(c.x, c.y, c.z);
            samples.add(new MultipartJointBinder.PartSample(
                    p.getId(), CONTROLLER.tokenOf(p), worldCenter,
                    0.5 * box.getXsize(), 0.5 * box.getYsize(), 0.5 * box.getZsize()));
            mutators.put(p.getId(), new MultipartRuntimeController.PartMutator() {
                @Override public int partId() { return p.getId(); }
                @Override public boolean isStillOwned() { return !p.isRemoved() && p.getParent() == mob; }
                @Override public double x() { return p.getX(); }
                @Override public double y() { return p.getY() + 0.5 * p.getBbHeight(); }
                @Override public double z() { return p.getZ(); }
                @Override public void setPos(double x, double y, double z) {
                    p.setPos(x, y - 0.5 * p.getBbHeight(), z);
                }
            });
        }

        boolean specialActive = clientSide
                ? NeoForgeHumanoidRenderGate.shouldOverride(mob)
                : ExecutionVictimProtection.active(mob);
        boolean neutral = MultipartRuntimeController.isNeutralPose(
                mob.getXRot(), mob.yHeadRot, mob.yBodyRot, mob.getDeltaMovement().horizontalDistanceSqr());
        var snap = new MultipartRuntimeController.FollowSnapshot(
                mob.level().getGameTime(),
                skelGen,
                mob.getBbHeight(),
                entityPos,
                mob.yBodyRot,
                neutral,
                specialActive,
                samples,
                Map.of()
        );
        MultipartParentPolicy.AdmissionMode mode = MultipartParentPolicy.activeMode();
        final MultipartRuntimeController.FollowOutcome outcome;
        try {
            outcome = CONTROLLER.updateFollow(
                    key,
                    mode,
                    snap,
                    () -> collectArmatureJoints(arm, new Pose()),
                    () -> collectArmatureJoints(arm, patch.getAnimator().getPose(0)),
                    mutators,
                    MultipartParentPolicy.DEFAULT_MAX_RELATIVE_OFFSET
            );
        } catch (RuntimeException | Error failure) {
            if (!clientSide) {
                revokeFollowGate(mob);
            }
            throw failure;
        }
        if (!clientSide) {
            boolean ownershipOwned = NeoForgeAutoCompatibility.isOwnedByEfpi(mob.getType());
            boolean actualFollowAllowed = ownershipOwned
                    && !outcome.rejectedProductionEvidence()
                    && outcome.binding() != null
                    && !outcome.binding().bindings().isEmpty()
                    && CONTROLLER.isFollowEstablished(key, mob, mode, skelGen);
            if (actualFollowAllowed) {
                syncFollowGate(mob, true, false);
            } else {
                revokeFollowGate(mob);
            }
        }
        if (outcome.boundNow() && outcome.binding() != null && CONTROLLER.shouldLogBound(key)) {
            var liveSig = SyncedArmatureValidator.describeLiveArmature(arm);
            var stateEntry = NeoForgeAutoCompatibility.armatureStateEntry(mob.getType());
            var role = followDecision.role();
            String liveBindDelta = "n/a";
            if (stateEntry != null && stateEntry.appliedPositions() != null) {
                float delta = SyncedArmatureValidator.maxBindJointDelta(arm, stateEntry.appliedPositions());
                liveBindDelta = Float.isFinite(delta) ? String.format(Locale.ROOT, "%.4f", delta) : "inf";
            }
            LOGGER.info("EFPI NEOFORGE MULTIPART FOLLOW BOUND (evidence={}) side={} type={} uuid={} mapped={} unmapped={} neutralTicks={} role={} skelStatus={} requestedHash={} appliedHash={} skelHash={} patchJoints={} patchHierarchy={} patchPosHash={} liveBindDelta={} patchGen={}",
                    outcome.binding().evidence(), clientSide ? "CLIENT" : "SERVER", mob.getType(), key.parentUuid(),
                    outcome.binding().bindings().size(), outcome.binding().unmappedPartIds().size(),
                    CONTROLLER.neutralStableTicks(key), role,
                    stateEntry == null ? (clientSide ? "CLIENT_PREPARED" : "CANONICAL") : stateEntry.status(),
                    stateEntry == null ? "canonical" : stateEntry.requestedHash(),
                    stateEntry == null ? NeoForgeAutoCompatibility.armatureHash(mob.getType()) : stateEntry.appliedHash(),
                    NeoForgeAutoCompatibility.armatureHash(mob.getType()),
                    liveSig.jointCount(), liveSig.hierarchyHash(), liveSig.positionHash(), liveBindDelta, skelGen);
        } else if (outcome.rejectedProductionEvidence()
                && PatchAdmissionDiagnostics.first("neo-multipart-prod-follow-reject " + key.clientSide() + " " + key.parentUuid())) {
            LOGGER.warn("EFPI NEOFORGE MULTIPART FOLLOW SKIPPED in PRODUCTION mode: insufficient evidence={} side={} type={} uuid={}",
                    outcome.binding() == null ? "NONE" : outcome.binding().evidence(),
                    clientSide ? "CLIENT" : "SERVER", mob.getType(), key.parentUuid());
        }
    }

    private static List<MultipartJointBinder.JointPose> collectArmatureJoints(Armature arm, Pose pose) {
        OpenMatrix4f[] models = arm.getPoseAsTransformMatrix(pose, false);
        List<MultipartJointBinder.JointPose> out = new ArrayList<>();
        collectJoint(arm.rootJoint, models, out);
        return out;
    }

    private static void collectJoint(Joint j, OpenMatrix4f[] models, List<MultipartJointBinder.JointPose> out) {
        OpenMatrix4f m = models[j.getId()];
        double[] rot = {
                m.m00, m.m10, m.m20,
                m.m01, m.m11, m.m21,
                m.m02, m.m12, m.m22
        };
        out.add(new MultipartJointBinder.JointPose(j.getId(), new MultipartJointBinder.Vec3(m.m30, m.m31, m.m32), rot));
        for (Joint child : j.getSubJoints()) collectJoint(child, models, out);
    }

    public static void tickPostEntityFollow(Level level) {
        if (!isFollowEnabled() || level == null) {
            return;
        }
        boolean clientSide = level.isClientSide();
        long levelToken = CONTROLLER.tokenOf(level);
        var it = CONTROLLER.followEntries().iterator();
        while (it.hasNext()) {
            var entry = it.next();
            MultipartRuntimeController.TrackKey key = entry.getKey();
            if (key.clientSide() != clientSide || key.levelToken() != levelToken) {
                continue;
            }
            Object raw = entry.getValue().get();
            if (!(raw instanceof Mob mob) || !mob.isAlive() || mob.isRemoved()
                    || mob.level() != level || CONTROLLER.isQuarantined(key)) {
                if (!clientSide && raw instanceof Mob staleMob) {
                    revokeFollowGate(staleMob);
                }
                CONTROLLER.removeFollowEntry(key);
                continue;
            }
            EntityPatch<?> patch = EpicFightCapabilities.getEntityPatch(mob, EntityPatch.class);
            if (!(patch instanceof NeoForgeLightweightHumanoidPatch<?> humanoid)
                    || !NeoForgeAutoCompatibility.isOwnedByEfpi(mob.getType())) {
                if (!clientSide) {
                    revokeFollowGate(mob);
                }
                CONTROLLER.removeFollowEntry(key);
                continue;
            }
            HookGuard.run("neoforge multipart post-tick follow",
                    () -> updatePartFollow(key, mob, humanoid, clientSide));
        }
    }

    private static void quarantineCleanup(Mob mob, EntityPatch<?> existing, boolean clientSide) {
        if (clientSide) {
            dev.nire9734.epicfightposture.compat.humanoid.EntityFollowGate.CLIENT.remove(mob.getId(), mob.getUUID());
            HookGuard.run("neoforge multipart quarantine client posture", () -> ClientPostureStore.remove(mob.getId(), mob.getUUID()));
            HookGuard.run("neoforge multipart quarantine client protection", () -> ClientExecutionProtection.receive(mob.getId(), mob.getUUID(), false));
        } else {
            HookGuard.run("neoforge multipart quarantine server follow gate", () -> revokeFollowGate(mob));
            HookGuard.run("neoforge multipart quarantine server posture", () -> NeoForgePostureServerEvents.forget(mob));
            HookGuard.run("neoforge multipart quarantine server hud remove", () -> NeoForgePostureSync.removeNow(mob));
            HookGuard.run("neoforge multipart quarantine server protection", () -> ExecutionVictimProtection.onLeave(mob));
        }
        if (existing instanceof LivingEntityPatch<?> livingPatch) {
            HookGuard.run("neoforge multipart quarantine stop neutralize", () -> {
                var animator = livingPatch.getAnimator();
                if (animator != null) {
                    animator.stopPlaying(Animations.BIPED_COMMON_NEUTRALIZED);
                }
            });
        }
    }

    public static void onEntityLeave(Entity entity) {
        if (entity == null || entity.level() == null) return;
        Level level = entity.level();
        if (level.isClientSide()) {
            dev.nire9734.epicfightposture.compat.humanoid.EntityFollowGate.CLIENT.remove(entity.getId(), entity.getUUID());
        } else {
            var deny = SERVER_FOLLOW_GATE.prepareDenyAndForget(entity.getId(), entity.getUUID());
            if (deny != null) {
                net.neoforged.neoforge.network.PacketDistributor.sendToPlayersTrackingEntityAndSelf(
                        entity, new dev.nire9734.epicfightposture.neoforge.network.EntityFollowGatePayload(deny));
            }
        }
        CONTROLLER.onEntityLeave(level.isClientSide(), level,
                level.dimension().location().toString(), entity.getUUID());
    }

    public static void onLevelUnload(Level level) {
        if (level == null) return;
        if (level.isClientSide()) {
            dev.nire9734.epicfightposture.compat.humanoid.EntityFollowGate.CLIENT.clear();
        }
        CONTROLLER.onLevelUnload(level.isClientSide(), level);
    }

    public static void clearAll() {
        SERVER_FOLLOW_GATE.clear();
        dev.nire9734.epicfightposture.compat.humanoid.EntityFollowGate.CLIENT.clear();
        CONTROLLER.clearAll();
    }
}
