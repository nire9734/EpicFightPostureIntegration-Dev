package dev.nire9734.epicfightposture;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

/**
 * Loader-independent state machine governing multipart parent admission,
 * quarantine, execution-placement gating, neutral-pose part binding, atomic
 * same-tick part follow rollback, and memory-safe lifecycle cleanup.
 *
 * <p>Shared identically between Forge 1.20.1 and NeoForge 1.21.1 so both
 * loaders enforce the exact same M-01..M-16R3 and production-gating invariants
 * without code duplication or drift.</p>
 */
public final class MultipartRuntimeController {
    public static final double NEUTRAL_MAX_PITCH_DEG = 5.0;
    public static final double NEUTRAL_MAX_HEAD_YAW_DIFF_DEG = 10.0;
    public static final double NEUTRAL_MAX_HORIZ_SPEED_SQ = 0.01;
    public static final double NEUTRAL_MAX_PART_DRIFT = 0.15;
    public static final int NEUTRAL_MIN_STABLE_TICKS = 2;
    /**
     * Consecutive ticks (2.0s) a live entity may remain in owner MISSING/UNKNOWN
     * before escalating from transient hold (e.g. world-leave teardown) to
     * terminal quarantine.
     */
    public static final long OWNER_UNAVAILABLE_QUARANTINE_TICKS = 40L;

    public record TrackKey(boolean clientSide, long levelToken, String levelKey, UUID parentUuid) {}

    public record FollowSnapshot(
            long nowTick,
            long skeletonGeneration,
            double entityHeight,
            MultipartJointBinder.Vec3 entityPos,
            double bodyYawDeg,
            boolean neutralPose,
            boolean specialActive,
            List<MultipartJointBinder.PartSample> parts,
            Map<Integer, Integer> meshOwnerHints
    ) {}

    public interface PartMutator {
        int partId();
        boolean isStillOwned();
        double x();
        double y();
        double z();
        void setPos(double x, double y, double z);
    }

    public record FollowOutcome(
            boolean boundNow,
            boolean updatedParts,
            boolean rejectedProductionEvidence,
            MultipartJointBinder.BindingResult binding
    ) {}

    private static final class FollowState {
        MultipartJointBinder.BindingResult binding;
        int neutralStableTicks;
        long lastNeutralTick = Long.MIN_VALUE;
        boolean pausedByHold;
        List<MultipartJointBinder.Vec3> lastIdleLocalCenters = List.of();
        List<MultipartJointBinder.PartIdentity> lastIdleTopology = List.of();
        boolean loggedBound;
    }

    private record MutatedPart(PartMutator mutator, double prevX, double prevY, double prevZ) {}

    private final MultipartParentObserver observer = new MultipartParentObserver();
    private final Set<TrackKey> failedAttach = ConcurrentHashMap.newKeySet();
    private final Set<TrackKey> quarantined = ConcurrentHashMap.newKeySet();
    private final Set<TrackKey> everAdmitted = ConcurrentHashMap.newKeySet();
    private final Map<TrackKey, WeakReference<Object>> admittedEntities = new ConcurrentHashMap<>();
    private final Map<TrackKey, FollowState> followStates = new ConcurrentHashMap<>();
    private final Map<TrackKey, WeakReference<Object>> followEntities = new ConcurrentHashMap<>();
    private final Map<TrackKey, Long> ownerUnavailableSinceTick = new ConcurrentHashMap<>();

    // Collision-free monotonic tokens replacing System.identityHashCode for Level, Part, and Armature identity.
    private final AtomicLong nextToken = new AtomicLong(1L);
    private final Map<Object, Long> instanceTokens = Collections.synchronizedMap(new WeakHashMap<>());

    public long tokenOf(Object obj) {
        if (obj == null) return 0L;
        synchronized (instanceTokens) {
            return instanceTokens.computeIfAbsent(obj, ignored -> nextToken.getAndIncrement());
        }
    }

    public TrackKey keyOf(boolean clientSide, Object level, String levelKey, UUID parentUuid) {
        return new TrackKey(clientSide, tokenOf(level), levelKey == null ? "null" : levelKey, parentUuid);
    }

    public static int observerGen(TrackKey key) {
        return (int) (key.levelToken() & 0x7FFF_FFFFL);
    }

    public boolean hasQuarantined() {
        return !quarantined.isEmpty();
    }

    public boolean isQuarantined(TrackKey key) {
        return key != null && quarantined.contains(key);
    }

    public boolean isFailedAttach(TrackKey key) {
        return key != null && failedAttach.contains(key);
    }

    public void markFailedAttach(TrackKey key) {
        if (key != null) failedAttach.add(key);
    }

    public boolean markQuarantined(TrackKey key) {
        if (key == null) return false;
        admittedEntities.remove(key);
        everAdmitted.remove(key);
        ownerUnavailableSinceTick.remove(key);
        clearFollow(key);
        return quarantined.add(key);
    }

    public boolean hasOwnerUnavailable() {
        return !ownerUnavailableSinceTick.isEmpty();
    }

    public boolean isOwnerUnavailable(TrackKey key) {
        return key != null && ownerUnavailableSinceTick.containsKey(key);
    }

    /**
     * Records a tick where patch ownership is {@code MISSING} or {@code UNKNOWN}.
     * Always pauses part follow immediately (fail-closed) and returns {@code true}
     * once the unavailable duration reaches {@link #OWNER_UNAVAILABLE_QUARANTINE_TICKS},
     * distinguishing normal 1–2 tick world-leave teardown from persistent loss.
     */
    public boolean recordOwnerUnavailable(TrackKey key, long nowTick) {
        if (key == null) return false;
        pauseFollowForHold(key);
        Long since = ownerUnavailableSinceTick.get(key);
        if (since == null || nowTick < since) {
            ownerUnavailableSinceTick.put(key, nowTick);
            return false;
        }
        return (nowTick - since) >= OWNER_UNAVAILABLE_QUARANTINE_TICKS;
    }

    public void clearOwnerUnavailable(TrackKey key) {
        if (key != null) {
            ownerUnavailableSinceTick.remove(key);
        }
    }

    /**
     * Distinguishes a fresh entity waiting for initial server discovery/registration
     * from a previously admitted or currently patched entity that lost ownership (FIX.3).
     *
     * <p>Returns {@code true} ONLY when ownership is {@code MISSING} (never
     * {@code FOREIGN} or {@code UNKNOWN}), the entity has no live EFPI patch,
     * has not been approved by discovery yet, is not quarantined, and has never
     * been admitted before. Callers keep Posture, follow, and overrides disabled
     * without escalating to terminal quarantine.</p>
     */
    public boolean isAwaitingInitialRegistration(
            TrackKey key,
            boolean ownerMissing,
            boolean hasLiveEfpiPatch,
            boolean alreadyApprovedByDiscovery
    ) {
        if (key == null || !ownerMissing || hasLiveEfpiPatch || alreadyApprovedByDiscovery) {
            return false;
        }
        return !quarantined.contains(key)
                && !admittedEntities.containsKey(key)
                && !everAdmitted.contains(key)
                && !ownerUnavailableSinceTick.containsKey(key);
    }

    public void markAdmitted(TrackKey key, Object entityInstance, boolean trackFollow) {
        if (key == null || entityInstance == null) return;
        everAdmitted.add(key);
        admittedEntities.put(key, new WeakReference<>(entityInstance));
        FollowState fs = followStates.get(key);
        if (fs != null) fs.pausedByHold = false;
        if (trackFollow) {
            followEntities.put(key, new WeakReference<>(entityInstance));
        }
    }

    public void pauseFollowForHold(TrackKey key) {
        FollowState fs = followStates.get(key);
        if (fs != null) fs.pausedByHold = true;
    }

    public boolean isAdmittedInstance(TrackKey key, Object entityInstance) {
        if (key == null || entityInstance == null || quarantined.contains(key)) return false;
        WeakReference<Object> ref = admittedEntities.get(key);
        return ref != null && ref.get() == entityInstance;
    }

    /**
     * Returns {@code true} ONLY when the entity is admitted, neither quarantined
     * nor owner-unavailable, not paused by hold, holds a non-empty part binding
     * matching {@code expectedSkeletonGeneration}, and satisfies production
     * evidence requirements when {@code mode == PRODUCTION}.
     *
     * <p>Intentionally distinct from skeleton eligibility: an entity whose
     * Armature matches the approved contract still returns {@code false} until
     * neutral-pose part binding succeeds and remains active and unheld.</p>
     */
    public boolean isFollowEstablished(
            TrackKey key,
            Object entityInstance,
            MultipartParentPolicy.AdmissionMode mode,
            long expectedSkeletonGeneration
    ) {
        if (key == null || entityInstance == null || expectedSkeletonGeneration <= 0L) {
            return false;
        }
        if (!isAdmittedInstance(key, entityInstance) || ownerUnavailableSinceTick.containsKey(key)) {
            return false;
        }
        FollowState fs = followStates.get(key);
        if (fs == null || fs.pausedByHold || fs.binding == null) {
            return false;
        }
        if (fs.binding.skeletonGeneration() != expectedSkeletonGeneration) {
            return false;
        }
        if (fs.binding.bindings().isEmpty()) {
            return false;
        }
        return mode != MultipartParentPolicy.AdmissionMode.PRODUCTION
                || fs.binding.isProductionFollowEligible();
    }

    public MultipartParentPolicy.EligibilityDecision observe(
            MultipartParentPolicy.AdmissionMode mode,
            TrackKey key,
            MultipartParentPolicy.GenerationSnapshot snapshot,
            boolean externallyOwned,
            boolean generalProdApproved,
            boolean diagnosticOptIn
    ) {
        return observer.observe(
                mode,
                key.clientSide(),
                key.levelKey(),
                key.parentUuid(),
                snapshot,
                externallyOwned,
                generalProdApproved,
                diagnosticOptIn
        );
    }

    public int consecutiveStableTicks(TrackKey key) {
        return observer.consecutiveStableTicks(key.clientSide(), observerGen(key), key.levelKey(), key.parentUuid());
    }

    /** Zero-side-effect query returning the latest observed eligibility decision. */
    public MultipartParentPolicy.EligibilityDecision lastDecision(TrackKey key) {
        if (key == null) return null;
        return observer.lastDecision(key.clientSide(), observerGen(key), key.levelKey(), key.parentUuid());
    }

    public Set<Map.Entry<TrackKey, WeakReference<Object>>> followEntries() {
        return followEntities.entrySet();
    }

    public void removeFollowEntry(TrackKey key) {
        followEntities.remove(key);
        followStates.remove(key);
    }

    public void clearFollow(TrackKey key) {
        followEntities.remove(key);
        followStates.remove(key);
    }

    public boolean shouldLogBound(TrackKey key) {
        FollowState fs = followStates.get(key);
        if (fs == null || fs.loggedBound) return false;
        fs.loggedBound = true;
        return true;
    }

    public int neutralStableTicks(TrackKey key) {
        FollowState fs = followStates.get(key);
        return fs == null ? 0 : fs.neutralStableTicks;
    }

    /**
     * Evaluates bind-pose stabilization (M-15R strict consecutive ticks) and
     * applies atomic same-tick follow updates (M-16R1 isolated per-part rollback,
     * M-16R2 pause while held). In {@link MultipartParentPolicy.AdmissionMode#PRODUCTION},
     * bindings lacking verified evidence ({@link MultipartJointBinder.BindingEvidence#PROXIMITY_ONLY_DIAGNOSTIC})
     * are NOT allowed to move parts.
     */
    public FollowOutcome updateFollow(
            TrackKey key,
            MultipartParentPolicy.AdmissionMode mode,
            FollowSnapshot snap,
            Supplier<List<MultipartJointBinder.JointPose>> bindJointsSupplier,
            Supplier<List<MultipartJointBinder.JointPose>> animJointsSupplier,
            Map<Integer, PartMutator> partMutators,
            double maxRelativeOffset
    ) {
        if (key == null || snap == null || snap.parts() == null || snap.parts().isEmpty()) {
            clearFollow(key);
            return new FollowOutcome(false, false, false, null);
        }
        FollowState state = followStates.computeIfAbsent(key, ignored -> new FollowState());
        if (state.pausedByHold) {
            return new FollowOutcome(false, false, false, state.binding);
        }

        List<MultipartJointBinder.PartIdentity> curTopology = new ArrayList<>(snap.parts().size());
        List<MultipartJointBinder.Vec3> curLocalCenters = new ArrayList<>(snap.parts().size());
        for (MultipartJointBinder.PartSample s : snap.parts()) {
            curTopology.add(s.identity());
            curLocalCenters.add(MultipartJointBinder.worldToLocal(s.worldCenter(), snap.entityPos(), snap.bodyYawDeg()));
        }

        if (!snap.specialActive()) {
            if (state.binding == null
                    || state.binding.skeletonGeneration() != snap.skeletonGeneration()
                    || !curTopology.equals(state.lastIdleTopology)) {
                if (!snap.neutralPose()) {
                    state.neutralStableTicks = 0;
                    state.lastNeutralTick = Long.MIN_VALUE;
                    state.lastIdleTopology = List.of();
                    state.lastIdleLocalCenters = List.of();
                    return new FollowOutcome(false, false, false, null);
                }
                if (state.lastNeutralTick == snap.nowTick()) {
                    return new FollowOutcome(false, false, false, null);
                }
                boolean consecutive = state.lastNeutralTick == snap.nowTick() - 1L;
                boolean matchesPrev = consecutive
                        && curTopology.equals(state.lastIdleTopology)
                        && curLocalCenters.size() == state.lastIdleLocalCenters.size();
                if (matchesPrev) {
                    for (int i = 0; i < curLocalCenters.size(); i++) {
                        if (curLocalCenters.get(i).distanceTo(state.lastIdleLocalCenters.get(i)) > NEUTRAL_MAX_PART_DRIFT) {
                            matchesPrev = false;
                            break;
                        }
                    }
                }
                state.neutralStableTicks = matchesPrev ? state.neutralStableTicks + 1 : 1;
                state.lastNeutralTick = snap.nowTick();
                state.lastIdleTopology = curTopology;
                state.lastIdleLocalCenters = curLocalCenters;
                if (state.neutralStableTicks >= NEUTRAL_MIN_STABLE_TICKS) {
                    List<MultipartJointBinder.JointPose> bindJoints = bindJointsSupplier.get();
                    state.binding = MultipartJointBinder.bind(
                            snap.skeletonGeneration(),
                            snap.entityHeight(),
                            snap.entityPos(),
                            snap.bodyYawDeg(),
                            snap.parts(),
                            bindJoints,
                            snap.meshOwnerHints() == null ? Map.of() : snap.meshOwnerHints()
                    ).orElse(null);
                    if (state.binding != null) {
                        return new FollowOutcome(true, false, false, state.binding);
                    }
                }
            }
            return new FollowOutcome(false, false, false, state.binding);
        }

        if (state.binding == null) {
            return new FollowOutcome(false, false, false, null);
        }
        // Production safety invariant: NEVER move parts on proximity-only diagnostic evidence.
        if (mode == MultipartParentPolicy.AdmissionMode.PRODUCTION
                && !state.binding.isProductionFollowEligible()) {
            return new FollowOutcome(false, false, true, state.binding);
        }

        List<MultipartJointBinder.JointPose> animJoints = animJointsSupplier.get();
        var targets = MultipartJointBinder.computeFollowTargets(
                snap.skeletonGeneration(),
                state.binding,
                snap.parts(),
                animJoints,
                snap.entityPos(),
                snap.bodyYawDeg(),
                maxRelativeOffset
        );
        if (targets.isEmpty()) {
            clearFollow(key);
            return new FollowOutcome(false, false, false, null);
        }

        List<MutatedPart> mutatedThisTick = new ArrayList<>(targets.get().size());
        try {
            for (MultipartJointBinder.FollowTarget t : targets.get()) {
                PartMutator mutator = partMutators.get(t.partEntityId());
                if (mutator == null || !mutator.isStillOwned()) {
                    throw new IllegalStateException("Part ownership changed during follow update");
                }
                mutatedThisTick.add(new MutatedPart(mutator, mutator.x(), mutator.y(), mutator.z()));
                mutator.setPos(t.worldCenter().x(), t.worldCenter().y(), t.worldCenter().z());
            }
            return new FollowOutcome(false, true, false, state.binding);
        } catch (RuntimeException | Error failure) {
            // M-16R1: isolate each individual restoration so one failure never aborts the rest.
            try {
                for (int i = mutatedThisTick.size() - 1; i >= 0; i--) {
                    MutatedPart m = mutatedThisTick.get(i);
                    try {
                        if (m.mutator().isStillOwned()) {
                            m.mutator().setPos(m.prevX(), m.prevY(), m.prevZ());
                        }
                    } catch (RuntimeException | Error ignored) {
                        // Caller logs or handles; continue restoring remaining parts and stop follow.
                    }
                }
            } finally {
                clearFollow(key);
            }
            throw failure;
        }
    }

    public void onEntityLeave(boolean clientSide, Object level, String levelKey, UUID parentUuid) {
        if (level == null || parentUuid == null) return;
        TrackKey key = keyOf(clientSide, level, levelKey, parentUuid);
        clearFollow(key);
        failedAttach.remove(key);
        quarantined.remove(key);
        admittedEntities.remove(key);
        everAdmitted.remove(key);
        ownerUnavailableSinceTick.remove(key);
        observer.invalidate(key.clientSide(), observerGen(key), key.levelKey(), key.parentUuid());
    }

    /** Releases all state tied to an unloaded level (prevents stale entries across chunk/level unloads). */
    public void onLevelUnload(boolean clientSide, Object level) {
        if (level == null) return;
        long levelToken = tokenOf(level);
        failedAttach.removeIf(k -> k.clientSide() == clientSide && k.levelToken() == levelToken);
        quarantined.removeIf(k -> k.clientSide() == clientSide && k.levelToken() == levelToken);
        admittedEntities.keySet().removeIf(k -> k.clientSide() == clientSide && k.levelToken() == levelToken);
        everAdmitted.removeIf(k -> k.clientSide() == clientSide && k.levelToken() == levelToken);
        ownerUnavailableSinceTick.keySet().removeIf(k -> k.clientSide() == clientSide && k.levelToken() == levelToken);
        followStates.keySet().removeIf(k -> k.clientSide() == clientSide && k.levelToken() == levelToken);
        followEntities.keySet().removeIf(k -> k.clientSide() == clientSide && k.levelToken() == levelToken);
        synchronized (instanceTokens) {
            instanceTokens.remove(level);
        }
    }

    public void clearAll() {
        failedAttach.clear();
        quarantined.clear();
        admittedEntities.clear();
        everAdmitted.clear();
        ownerUnavailableSinceTick.clear();
        followStates.clear();
        followEntities.clear();
        observer.clearAll();
        synchronized (instanceTokens) {
            instanceTokens.clear();
        }
    }

    public int trackedEntityCount() {
        return admittedEntities.size() + quarantined.size() + failedAttach.size()
                + ownerUnavailableSinceTick.size() + followStates.size() + followEntities.size();
    }

    public static double wrapDegrees(double deg) {
        double d = deg % 360.0;
        if (d >= 180.0) d -= 360.0;
        if (d < -180.0) d += 360.0;
        return d;
    }

    public static boolean isNeutralPose(double pitchDeg, double headYawDeg, double bodyYawDeg, double horizSpeedSq) {
        return Math.abs(pitchDeg) <= NEUTRAL_MAX_PITCH_DEG
                && Math.abs(wrapDegrees(headYawDeg - bodyYawDeg)) <= NEUTRAL_MAX_HEAD_YAW_DIFF_DEG
                && horizSpeedSq <= NEUTRAL_MAX_HORIZ_SPEED_SQ;
    }
}
