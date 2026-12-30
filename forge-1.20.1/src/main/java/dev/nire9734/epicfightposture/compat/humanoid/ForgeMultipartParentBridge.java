package dev.nire9734.epicfightposture.compat.humanoid;

import com.mojang.logging.LogUtils;
import dev.nire9734.epicfightposture.ExecutionRange;
import dev.nire9734.epicfightposture.ExecutionVictimProtection;
import dev.nire9734.epicfightposture.HookGuard;
import dev.nire9734.epicfightposture.MultipartJointBinder;
import dev.nire9734.epicfightposture.MultipartParentObserver;
import dev.nire9734.epicfightposture.MultipartParentPolicy;
import dev.nire9734.epicfightposture.PatchAdmissionDiagnostics;
import dev.nire9734.epicfightposture.PostureManager;
import dev.nire9734.epicfightposture.client.ClientExecutionProtection;
import dev.nire9734.epicfightposture.client.ClientPostureStore;
import dev.nire9734.epicfightposture.sync.PostureSyncEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.entity.PartEntity;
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
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Forge bridge connecting live multipart parent entities to
 * {@link MultipartParentObserver}.
 *
 * <p>Strictly gated by {@link MultipartParentPolicy#DIAGNOSTIC_ALLOW_PROPERTY}
 * ({@code -Defpi.diagnosticMultipartParent=true}). When disabled (the default),
 * production behavior remains completely unchanged and rejects structural
 * multipart entities conservatively.</p>
 *
 * <p>M-04R: Post-attach anomalies quarantine the entity (actually disabling
 * {@link LightweightHumanoidPatch} combat/stun/render overrides) without
 * erasing its observer entry, preventing repeated re-stabilization loops.<br>
 * M-05: All per-entity sets ({@code FAILED_ATTACH}, {@code QUARANTINED}) are
 * scoped by {@code (clientSide, levelGeneration, levelKey, parentUuid)}.<br>
 * M-06: Runs live patch refresh on both Server and Client sides.</p>
 */
public final class ForgeMultipartParentBridge {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int MAX_PARTS = 64;
    private static final MultipartParentObserver OBSERVER = new MultipartParentObserver();

    private record TrackKey(boolean clientSide, int levelGeneration, String levelKey, UUID parentUuid) {}

    private record EvalOutcome(
            MultipartParentPolicy.EligibilityDecision decision,
            long tick,
            int parts,
            double maxPartDist,
            String partOffsetSample,
            int stable,
            EpicFightPatchOwnership.State ownerState
    ) {
        boolean allowed() {
            return decision == MultipartParentPolicy.EligibilityDecision.ALLOWED_DIAGNOSTIC_ONLY;
        }

        boolean isTransientHold() {
            return decision == MultipartParentPolicy.EligibilityDecision.HOLD_STABILIZING;
        }
    }

    public static final String DIAGNOSTIC_FOLLOW_PROPERTY = "efpi.diagnosticMultipartFollow";

    private static final Set<TrackKey> FAILED_ATTACH = ConcurrentHashMap.newKeySet();
    private static final Set<TrackKey> QUARANTINED = ConcurrentHashMap.newKeySet();
    private static final Set<TrackKey> ADMITTED = ConcurrentHashMap.newKeySet();
    private static final Map<TrackKey, FollowState> FOLLOW_STATES = new ConcurrentHashMap<>();
    private static final Map<TrackKey, java.lang.ref.WeakReference<Mob>> FOLLOW_ENTITIES = new ConcurrentHashMap<>();

    private static final class FollowState {
        MultipartJointBinder.BindingResult binding;
        boolean overriding;
        final Map<Integer, MultipartJointBinder.Vec3> savedNativeCenters = new HashMap<>();
    }

    static {
        // M-09: restrict diagnostic multipart execution placement strictly to
        // EFPI-owned, non-quarantined, actively admitted entities.
        ExecutionRange.installDiagnosticMultipartAdmitted(ForgeMultipartParentBridge::isDiagnosticExecutionPlacementAllowed);
    }

    private ForgeMultipartParentBridge() {}

    public static boolean isDiagnosticFollowEnabled() {
        return MultipartParentPolicy.isDiagnosticOptInEnabled()
                && Boolean.getBoolean(DIAGNOSTIC_FOLLOW_PROPERTY);
    }

    /** M-09 admission gate for diagnostic multipart execution placement. */
    public static boolean isDiagnosticExecutionPlacementAllowed(LivingEntity target) {
        if (!MultipartParentPolicy.isDiagnosticOptInEnabled() || target == null || target.level() == null) {
            return false;
        }
        if (!VanillaHumanoidCompat.isStructuralMultipart(target.getClass())) {
            return false;
        }
        TrackKey key = keyOf(target);
        if (QUARANTINED.contains(key) || !ADMITTED.contains(key)) {
            return false;
        }
        if (EpicFightPatchOwnership.state(target.getType()) != EpicFightPatchOwnership.State.OWNED) {
            return false;
        }
        EntityPatch<?> patch = EpicFightCapabilities.getEntityPatch(target, EntityPatch.class);
        return patch instanceof LightweightHumanoidPatch;
    }

    private static TrackKey keyOf(LivingEntity entity) {
        var level = entity.level();
        boolean clientSide = level != null && level.isClientSide();
        int generation = level == null ? 0 : System.identityHashCode(level);
        String levelKey = level == null ? "null" : level.dimension().location().toString();
        return new TrackKey(clientSide, generation, levelKey, entity.getUUID());
    }

    /** True when this exact entity lifecycle instance has been quarantined for multipart anomaly. */
    public static boolean isQuarantined(LivingEntity entity) {
        if (!MultipartParentPolicy.isDiagnosticOptInEnabled() || entity == null) {
            return false;
        }
        return QUARANTINED.contains(keyOf(entity));
    }

    public static boolean evaluateDiagnostic(LivingEntity parent, boolean externallyOwned) {
        if (!MultipartParentPolicy.isDiagnosticOptInEnabled() || parent == null) {
            return false;
        }
        EpicFightPatchOwnership.State ownerState = externallyOwned
                ? EpicFightPatchOwnership.state(parent.getType())
                : EpicFightPatchOwnership.State.OWNED;
        EvalOutcome outcome = evaluateOutcome(parent, ownerState);
        return outcome != null && outcome.allowed();
    }

    private static EvalOutcome evaluateOutcome(LivingEntity parent, EpicFightPatchOwnership.State ownerState) {
        if (!MultipartParentPolicy.isDiagnosticOptInEnabled() || parent == null) {
            return null;
        }
        TrackKey key = keyOf(parent);
        if (QUARANTINED.contains(key)) {
            return null;
        }
        var level = parent.level();
        long tick = level == null ? 0L : level.getGameTime();
        boolean externallyOwned = ownerState != EpicFightPatchOwnership.State.OWNED;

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
                        offsetSample = String.format(java.util.Locale.ROOT, "(%.2f, %.2f, %.2f) d=%.2f owned=%s",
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
                key.levelGeneration(),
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

        var decision = OBSERVER.observe(
                MultipartParentPolicy.AdmissionMode.DIAGNOSTIC,
                key.clientSide(),
                key.levelKey(),
                key.parentUuid(),
                snap,
                externallyOwned,
                false, // generalProdApproved is ALWAYS false here
                true
        );
        int stable = OBSERVER.consecutiveStableTicks(key.clientSide(), key.levelGeneration(), key.levelKey(), key.parentUuid());

        if (PatchAdmissionDiagnostics.first("multipart-diag " + key.clientSide() + " " + key.parentUuid() + " " + decision)) {
            LOGGER.info("EFPI MULTIPART DIAG side={} id={} uuid={} level={} tick={} parts={} stable={} owner={} maxPart={} decision={}",
                    key.clientSide() ? "CLIENT" : "SERVER", parent.getId(), key.parentUuid(), key.levelKey(), tick, parts.size(),
                    stable, ownerState, offsetSample, decision);
        }
        return new EvalOutcome(decision, tick, parts.size(), maxDist, offsetSample, stable, ownerState);
    }

    public static void tickDiagnostic(LivingEntity entity) {
        if (!MultipartParentPolicy.isDiagnosticOptInEnabled() || entity == null || entity.level() == null) {
            return;
        }
        if (!VanillaHumanoidCompat.isStructuralMultipart(entity.getClass())) {
            return;
        }
        TrackKey key = keyOf(entity);
        if (QUARANTINED.contains(key)) {
            return;
        }
        EpicFightPatchOwnership.State ownerState = EpicFightPatchOwnership.state(entity.getType());
        EvalOutcome outcome = evaluateOutcome(entity, ownerState);
        if (outcome == null || !(entity instanceof Mob mob)) {
            return;
        }
        EntityPatch<?> existing = EpicFightCapabilities.getEntityPatch(mob, EntityPatch.class);
        if (outcome.allowed() && (existing == null || existing.getClass() == GlobalMobPatch.class)) {
            if (FAILED_ATTACH.contains(key)) {
                return;
            }
            // Multipart diagnostic opt-in is strictly limited to humanoid compatibility.
            // Never expand spider compatibility through this bridge.
            if (VanillaHumanoidCompat.isRegisteredSpider(mob.getType())) {
                FAILED_ATTACH.add(key);
                LOGGER.warn("EFPI MULTIPART DIAG SKIPPED spider patch type={} uuid={}", mob.getType(), key.parentUuid());
                return;
            }
            boolean refreshed = ForgeExistingPatchRefresh.refreshSingle(mob, entity.level());
            if (refreshed) {
                ADMITTED.add(key);
                if (!key.clientSide()) {
                    // M-08: PlayerEvent.StartTracking already ran before dynamic attach and saw no patch.
                    // Push an initial pristine snapshot so already-tracking clients show the Posture HUD immediately.
                    HookGuard.run("multipart initial posture sync", () -> PostureSyncEvents.syncInitialNow(mob));
                }
                if (PatchAdmissionDiagnostics.first("multipart-attach " + key.clientSide() + " " + key.parentUuid())) {
                    LOGGER.info("EFPI MULTIPART DIAG ATTACHED live patch side={} type={} uuid={} tick={} partOffset={}",
                            key.clientSide() ? "CLIENT" : "SERVER", mob.getType(), key.parentUuid(),
                            outcome.tick(), outcome.partOffsetSample());
                }
            } else {
                FAILED_ATTACH.add(key);
            }
        } else if (outcome.allowed() && existing instanceof LightweightHumanoidPatch humanoid) {
            ADMITTED.add(key);
            if (isDiagnosticFollowEnabled()) {
                // Keep bind-pose association fresh before native tick; actual override
                // runs in tickPostEntityFollow() AFTER native entity tick (e.g. setHeadPart).
                FOLLOW_ENTITIES.put(key, new java.lang.ref.WeakReference<>(mob));
            }
        } else if (!outcome.allowed() && existing instanceof LightweightHumanoidPatch) {
            if (outcome.isTransientHold()) {
                // Non-terminal tick jitter (e.g., client gameTime sync packet) should not
                // permanently quarantine an otherwise healthy live patch.
                if (PatchAdmissionDiagnostics.first("multipart-hold-post " + key.clientSide() + " " + key.parentUuid())) {
                    LOGGER.info("EFPI MULTIPART DIAG POST_ATTACH_HOLD side={} type={} uuid={} tick={} parts={} stable={} owner={} partOffset={} decision={}",
                            key.clientSide() ? "CLIENT" : "SERVER", mob.getType(), key.parentUuid(),
                            outcome.tick(), outcome.parts(), outcome.stable(), outcome.ownerState(),
                            outcome.partOffsetSample(), outcome.decision());
                }
                return;
            }
            // M-04R2: terminal anomaly quarantines immediately (disabling stun/hit/render
            // overrides AND releasing active EFPI posture/protection/HUD/neutralize state
            // via existing cleanup mechanisms) without deleting the observer entry.
            if (QUARANTINED.add(key)) {
                ADMITTED.remove(key);
                restoreAndClearFollow(key, mob);
                quarantineCleanup(mob, existing, key.clientSide());
                LOGGER.warn("EFPI MULTIPART DIAG QUARANTINED side={} type={} uuid={} tick={} parts={} stable={} owner={} partOffset={} decision={}; disabled overrides and released EFPI state",
                        key.clientSide() ? "CLIENT" : "SERVER", mob.getType(), key.parentUuid(),
                        outcome.tick(), outcome.parts(), outcome.stable(), outcome.ownerState(),
                        outcome.partOffsetSample(), outcome.decision());
            }
        }
    }

    private static void updateDiagnosticPartFollow(
            TrackKey key, Mob mob, LightweightHumanoidPatch patch, boolean clientSide) {
        Armature arm = patch.getArmature();
        PartEntity<?>[] rawParts = mob.getParts();
        if (arm == null || rawParts == null || rawParts.length == 0) {
            restoreAndClearFollow(key, mob);
            return;
        }
        long skelGen = System.identityHashCode(arm);
        List<MultipartJointBinder.PartSample> samples = new ArrayList<>(rawParts.length);
        Map<Integer, PartEntity<?>> partMap = new HashMap<>(rawParts.length * 2);
        for (PartEntity<?> p : rawParts) {
            if (p == null || p.isRemoved() || p.getParent() != mob) {
                restoreAndClearFollow(key, mob);
                return;
            }
            AABB box = p.getBoundingBox();
            var c = box.getCenter();
            samples.add(new MultipartJointBinder.PartSample(
                    p.getId(), System.identityHashCode(p),
                    new MultipartJointBinder.Vec3(c.x, c.y, c.z),
                    0.5 * box.getXsize(), 0.5 * box.getYsize(), 0.5 * box.getZsize()));
            partMap.put(p.getId(), p);
        }

        boolean specialActive = clientSide
                ? HumanoidRenderState.shouldOverride(mob)
                : ExecutionVictimProtection.active(mob);
        FollowState state = FOLLOW_STATES.computeIfAbsent(key, ignored -> new FollowState());

        if (!specialActive) {
            if (state.overriding) {
                restoreSavedParts(state, partMap);
                state.overriding = false;
            }
            // Capture clean bind-pose association while NOT in special state.
            if (state.binding == null || state.binding.skeletonGeneration() != skelGen) {
                var bindJoints = collectArmatureJoints(arm, new Pose());
                var entityPos = new MultipartJointBinder.Vec3(mob.getX(), mob.getY(), mob.getZ());
                state.binding = MultipartJointBinder.bind(
                        skelGen, mob.getBbHeight(), entityPos, mob.yBodyRot, samples, bindJoints).orElse(null);
            }
            return;
        }

        if (state.binding == null) {
            return;
        }
        if (!state.overriding) {
            state.savedNativeCenters.clear();
            for (var s : samples) {
                state.savedNativeCenters.put(s.partEntityId(), s.worldCenter());
            }
            state.overriding = true;
        }
        var animJoints = collectArmatureJoints(arm, patch.getAnimator().getPose(0));
        var entityPos = new MultipartJointBinder.Vec3(mob.getX(), mob.getY(), mob.getZ());
        var targets = MultipartJointBinder.computeFollowTargets(
                skelGen, state.binding, samples, animJoints, entityPos, mob.yBodyRot,
                MultipartParentPolicy.DEFAULT_MAX_RELATIVE_OFFSET);
        if (targets.isEmpty()) {
            restoreAndClearFollow(key, mob);
            return;
        }
        for (var t : targets.get()) {
            PartEntity<?> part = partMap.get(t.partEntityId());
            if (part == null) continue;
            // Translate center only; preserve AABB dimensions, hurt(), multipliers, and AI.
            part.setPos(t.worldCenter().x(), t.worldCenter().y() - 0.5 * part.getBbHeight(), t.worldCenter().z());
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

    private static void restoreSavedParts(FollowState state, Map<Integer, PartEntity<?>> partMap) {
        for (var entry : state.savedNativeCenters.entrySet()) {
            PartEntity<?> part = partMap.get(entry.getKey());
            if (part != null && !part.isRemoved()) {
                var c = entry.getValue();
                part.setPos(c.x(), c.y() - 0.5 * part.getBbHeight(), c.z());
            }
        }
        state.savedNativeCenters.clear();
    }

    /**
     * Runs at {@code LevelTickEvent.Phase.END}, strictly AFTER each entity's
     * native {@code tick()} has completed, so diagnostic follow is not immediately
     * overwritten by the source mod's part-update call (e.g. {@code setHeadPart}).
     * O(1) no-op unless {@link #DIAGNOSTIC_FOLLOW_PROPERTY} is enabled and an
     * admitted multipart parent is tracked.
     */
    public static void tickPostEntityFollow(net.minecraft.world.level.Level level) {
        if (!isDiagnosticFollowEnabled() || level == null || FOLLOW_ENTITIES.isEmpty()) {
            return;
        }
        boolean clientSide = level.isClientSide();
        int gen = System.identityHashCode(level);
        var it = FOLLOW_ENTITIES.entrySet().iterator();
        while (it.hasNext()) {
            var entry = it.next();
            TrackKey key = entry.getKey();
            if (key.clientSide() != clientSide || key.levelGeneration() != gen) {
                continue;
            }
            Mob mob = entry.getValue().get();
            if (mob == null || mob.isRemoved() || mob.level() != level || QUARANTINED.contains(key)) {
                if (mob != null) restoreAndClearFollow(key, mob);
                else FOLLOW_STATES.remove(key);
                it.remove();
                continue;
            }
            EntityPatch<?> patch = EpicFightCapabilities.getEntityPatch(mob, EntityPatch.class);
            if (!(patch instanceof LightweightHumanoidPatch humanoid)) {
                restoreAndClearFollow(key, mob);
                it.remove();
                continue;
            }
            HookGuard.run("multipart diagnostic post-tick follow",
                    () -> updateDiagnosticPartFollow(key, mob, humanoid, clientSide));
        }
    }

    private static void restoreAndClearFollow(TrackKey key, Mob mob) {
        FOLLOW_ENTITIES.remove(key);
        FollowState state = FOLLOW_STATES.remove(key);
        if (state == null || !state.overriding || mob == null) return;
        PartEntity<?>[] rawParts = mob.getParts();
        if (rawParts == null) return;
        Map<Integer, PartEntity<?>> partMap = new HashMap<>(rawParts.length * 2);
        for (PartEntity<?> p : rawParts) {
            if (p != null) partMap.put(p.getId(), p);
        }
        restoreSavedParts(state, partMap);
    }

    private static void quarantineCleanup(Mob mob, EntityPatch<?> existing, boolean clientSide) {
        if (clientSide) {
            HookGuard.run("multipart quarantine client posture", () -> ClientPostureStore.remove(mob.getId(), mob.getUUID()));
            HookGuard.run("multipart quarantine client protection", () -> ClientExecutionProtection.receive(mob.getId(), mob.getUUID(), false));
        } else {
            // Release any active guard-break/execution protection lease (lifting AI/goal/damage/projectile
            // suppression and syncing active=false to tracking clients), forget Posture state
            // (clearing pending attacks, execution epoch, and sending present=false HUD removal),
            // and explicitly remove any pristine-only HUD entry in LAST_SENT.
            HookGuard.run("multipart quarantine server posture", () -> PostureManager.forgetState(mob, true));
            HookGuard.run("multipart quarantine server hud remove", () -> PostureSyncEvents.removeNow(mob));
            HookGuard.run("multipart quarantine server protection", () -> ExecutionVictimProtection.onLeave(mob));
        }
        if (existing instanceof LivingEntityPatch<?> livingPatch) {
            HookGuard.run("multipart quarantine stop neutralize", () -> {
                var animator = livingPatch.getAnimator();
                if (animator != null) {
                    animator.stopPlaying(Animations.BIPED_COMMON_NEUTRALIZED);
                }
            });
        }
    }

    public static void onEntityLeave(Entity entity) {
        if (entity == null || entity.level() == null) return;
        var level = entity.level();
        TrackKey key = new TrackKey(level.isClientSide(), System.identityHashCode(level),
                level.dimension().location().toString(), entity.getUUID());
        if (entity instanceof Mob mob) {
            restoreAndClearFollow(key, mob);
        } else {
            FOLLOW_STATES.remove(key);
        }
        FAILED_ATTACH.remove(key);
        QUARANTINED.remove(key);
        ADMITTED.remove(key);
        OBSERVER.invalidate(key.clientSide(), key.levelGeneration(), key.levelKey(), key.parentUuid());
    }

    public static void clearAll() {
        FAILED_ATTACH.clear();
        QUARANTINED.clear();
        ADMITTED.clear();
        FOLLOW_STATES.clear();
        FOLLOW_ENTITIES.clear();
        OBSERVER.clearAll();
    }
}
