package dev.nire9734.epicfightposture;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Automated lifecycle, isolation, rollback, and production-gating tests for the
 * shared {@link MultipartRuntimeController} used by both Forge and NeoForge.
 */
class MultipartRuntimeControllerTest {
    private static final int HEAD = 1;
    private static final int CHEST = 2;

    private static final class FakePart implements MultipartRuntimeController.PartMutator {
        final int id;
        boolean owned = true;
        boolean throwOnSet;
        boolean throwOnRollback;
        int setCalls;
        double x, y, z;

        FakePart(int id, double x, double y, double z) {
            this.id = id;
            this.x = x;
            this.y = y;
            this.z = z;
        }

        @Override public int partId() { return id; }
        @Override public boolean isStillOwned() { return owned; }
        @Override public double x() { return x; }
        @Override public double y() { return y; }
        @Override public double z() { return z; }

        @Override
        public void setPos(double nx, double ny, double nz) {
            setCalls++;
            if (throwOnSet) {
                throwOnSet = false;
                throw new IllegalStateException("injected mid-loop failure");
            }
            if (throwOnRollback) {
                throwOnRollback = false;
                throw new IllegalStateException("injected rollback failure");
            }
            this.x = nx;
            this.y = ny;
            this.z = nz;
        }
    }

    private static MultipartJointBinder.PartSample sample(int id, long token, double x, double y, double z, double half) {
        return new MultipartJointBinder.PartSample(id, token, new MultipartJointBinder.Vec3(x, y, z), half, half, half);
    }

    private static List<MultipartJointBinder.JointPose> bindJoints() {
        return List.of(
                MultipartJointBinder.JointPose.at(HEAD, 0.0, 3.0, 0.0),
                MultipartJointBinder.JointPose.at(CHEST, 0.0, 1.5, 0.0)
        );
    }

    @Test
    void enforcesStrictConsecutiveNeutralTicksAndPausesDuringHold() {
        var ctrl = new MultipartRuntimeController();
        Object level = new Object();
        Object mob = new Object();
        var key = ctrl.keyOf(false, level, "minecraft:overworld", UUID.randomUUID());
        ctrl.markAdmitted(key, mob, true);

        var parts = List.of(sample(10, 1L, 0.0, 3.2, 0.0, 0.5));
        var mutators = Map.<Integer, MultipartRuntimeController.PartMutator>of(10, new FakePart(10, 0.0, 3.2, 0.0));

        // Tick 10 neutral -> stable=1 (not bound yet)
        var s10 = new MultipartRuntimeController.FollowSnapshot(
                10L, 7L, 4.0, new MultipartJointBinder.Vec3(0, 0, 0), 180.0, true, false, parts, Map.of());
        assertFalse(ctrl.updateFollow(key, MultipartParentPolicy.AdmissionMode.DIAGNOSTIC,
                s10, MultipartRuntimeControllerTest::bindJoints, MultipartRuntimeControllerTest::bindJoints, mutators, 16.0).boundNow());

        // Gap to tick 12 -> MUST reset to 1 (M-15R), NOT bind!
        var s12 = new MultipartRuntimeController.FollowSnapshot(
                12L, 7L, 4.0, new MultipartJointBinder.Vec3(0, 0, 0), 180.0, true, false, parts, Map.of());
        assertFalse(ctrl.updateFollow(key, MultipartParentPolicy.AdmissionMode.DIAGNOSTIC,
                s12, MultipartRuntimeControllerTest::bindJoints, MultipartRuntimeControllerTest::bindJoints, mutators, 16.0).boundNow());

        // Strict consecutive tick 13 -> binds now!
        var s13 = new MultipartRuntimeController.FollowSnapshot(
                13L, 7L, 4.0, new MultipartJointBinder.Vec3(0, 0, 0), 180.0, true, false, parts, Map.of());
        var bound = ctrl.updateFollow(key, MultipartParentPolicy.AdmissionMode.DIAGNOSTIC,
                s13, MultipartRuntimeControllerTest::bindJoints, MultipartRuntimeControllerTest::bindJoints, mutators, 16.0);
        assertTrue(bound.boundNow());
        assertEquals(MultipartJointBinder.BindingEvidence.STRICT_GEOMETRY_PROXIMITY, bound.binding().evidence());

        // M-16R2: transient HOLD_STABILIZING pauses follow updates until re-admitted
        ctrl.pauseFollowForHold(key);
        var activeSnap = new MultipartRuntimeController.FollowSnapshot(
                14L, 7L, 4.0, new MultipartJointBinder.Vec3(0, 0, 0), 180.0, false, true, parts, Map.of());
        var animJoints = List.of(
                MultipartJointBinder.JointPose.at(HEAD, 0.0, 2.0, 0.0),
                MultipartJointBinder.JointPose.at(CHEST, 0.0, 1.0, 0.0));
        var held = ctrl.updateFollow(key, MultipartParentPolicy.AdmissionMode.DIAGNOSTIC,
                activeSnap, MultipartRuntimeControllerTest::bindJoints, () -> animJoints, mutators, 16.0);
        assertFalse(held.updatedParts());

        // Resume on re-admit -> updates part cleanly
        ctrl.markAdmitted(key, mob, true);
        var resumed = ctrl.updateFollow(key, MultipartParentPolicy.AdmissionMode.DIAGNOSTIC,
                activeSnap, MultipartRuntimeControllerTest::bindJoints, () -> animJoints, mutators, 16.0);
        assertTrue(resumed.updatedParts());
    }

    @Test
    void isolatesRollbackFailureOnOnePartAndContinuesRestoringOthers() {
        var ctrl = new MultipartRuntimeController();
        Object level = new Object();
        var key = ctrl.keyOf(false, level, "minecraft:overworld", UUID.randomUUID());

        FakePart p1 = new FakePart(10, 0.0, 3.2, 0.0);
        FakePart p2 = new FakePart(11, 0.0, 1.6, 0.0);
        FakePart p3 = new FakePart(12, 0.0, 3.4, 0.0);
        var parts = List.of(
                sample(10, 1L, 0.0, 3.2, 0.0, 0.5),
                sample(11, 2L, 0.0, 1.6, 0.0, 0.5),
                sample(12, 3L, 0.0, 3.4, 0.0, 0.5)
        );
        Map<Integer, MultipartRuntimeController.PartMutator> mutators = new LinkedHashMap<>();
        mutators.put(10, p1);
        mutators.put(11, p2);
        mutators.put(12, p3);

        // Bind over 2 strict consecutive neutral ticks
        var s1 = new MultipartRuntimeController.FollowSnapshot(
                1L, 9L, 4.0, new MultipartJointBinder.Vec3(0, 0, 0), 180.0, true, false, parts, Map.of());
        var s2 = new MultipartRuntimeController.FollowSnapshot(
                2L, 9L, 4.0, new MultipartJointBinder.Vec3(0, 0, 0), 180.0, true, false, parts, Map.of());
        ctrl.updateFollow(key, MultipartParentPolicy.AdmissionMode.DIAGNOSTIC, s1,
                MultipartRuntimeControllerTest::bindJoints, MultipartRuntimeControllerTest::bindJoints, mutators, 16.0);
        ctrl.updateFollow(key, MultipartParentPolicy.AdmissionMode.DIAGNOSTIC, s2,
                MultipartRuntimeControllerTest::bindJoints, MultipartRuntimeControllerTest::bindJoints, mutators, 16.0);

        // p2 fails during rollback; p3 fails mid-loop; p1 MUST STILL be restored to 3.2!
        p2.throwOnRollback = true;
        p3.throwOnSet = true;
        var active = new MultipartRuntimeController.FollowSnapshot(
                3L, 9L, 4.0, new MultipartJointBinder.Vec3(0, 0, 0), 180.0, false, true, parts, Map.of());
        var moved = List.of(
                MultipartJointBinder.JointPose.at(HEAD, 0.0, 2.0, 0.0),
                MultipartJointBinder.JointPose.at(CHEST, 0.0, 0.8, 0.0));
        assertThrows(IllegalStateException.class, () -> ctrl.updateFollow(
                key, MultipartParentPolicy.AdmissionMode.DIAGNOSTIC, active,
                MultipartRuntimeControllerTest::bindJoints, () -> moved, mutators, 16.0));
        assertEquals(3.2, p1.y, 1e-6);
        assertTrue(ctrl.followEntries().isEmpty());
    }

    @Test
    void separatesDistinctLevelInstancesWithSameDimensionKeyAndReleasesOnUnload() {
        var ctrl = new MultipartRuntimeController();
        Object levelA = new Object();
        Object levelB = new Object();
        UUID uuid = UUID.randomUUID();
        Object mobA = new Object();
        Object mobB = new Object();

        var keyA = ctrl.keyOf(false, levelA, "minecraft:overworld", uuid);
        var keyB = ctrl.keyOf(false, levelB, "minecraft:overworld", uuid);
        assertFalse(keyA.equals(keyB));

        ctrl.markAdmitted(keyA, mobA, true);
        ctrl.markAdmitted(keyB, mobB, true);
        ctrl.markQuarantined(keyA);

        assertTrue(ctrl.isQuarantined(keyA));
        assertFalse(ctrl.isQuarantined(keyB));
        assertFalse(ctrl.isAdmittedInstance(keyA, mobA));
        assertTrue(ctrl.isAdmittedInstance(keyB, mobB));

        // Chunk/level unload clears levelB cleanly without leaking references
        ctrl.onLevelUnload(false, levelB);
        assertFalse(ctrl.isAdmittedInstance(keyB, mobB));
        ctrl.onLevelUnload(false, levelA);
        assertEquals(0, ctrl.trackedEntityCount());
    }

    @Test
    void blocksProximityOnlyFollowInProductionMode() {
        var ctrl = new MultipartRuntimeController();
        Object level = new Object();
        var key = ctrl.keyOf(false, level, "minecraft:overworld", UUID.randomUUID());

        // Degenerate zero-thickness part -> PROXIMITY_ONLY_DIAGNOSTIC
        var flatParts = List.of(new MultipartJointBinder.PartSample(
                10, 1L, new MultipartJointBinder.Vec3(0.0, 3.2, 0.0), 0.5, 0.0, 0.5));
        var fakePart = new FakePart(10, 0.0, 3.2, 0.0);
        Map<Integer, MultipartRuntimeController.PartMutator> mutators = Map.of(10, fakePart);

        var s1 = new MultipartRuntimeController.FollowSnapshot(
                1L, 3L, 4.0, new MultipartJointBinder.Vec3(0, 0, 0), 180.0, true, false, flatParts, Map.of());
        var s2 = new MultipartRuntimeController.FollowSnapshot(
                2L, 3L, 4.0, new MultipartJointBinder.Vec3(0, 0, 0), 180.0, true, false, flatParts, Map.of());
        ctrl.updateFollow(key, MultipartParentPolicy.AdmissionMode.PRODUCTION, s1,
                MultipartRuntimeControllerTest::bindJoints, MultipartRuntimeControllerTest::bindJoints, mutators, 16.0);
        var bound = ctrl.updateFollow(key, MultipartParentPolicy.AdmissionMode.PRODUCTION, s2,
                MultipartRuntimeControllerTest::bindJoints, MultipartRuntimeControllerTest::bindJoints, mutators, 16.0);
        assertTrue(bound.boundNow());
        assertEquals(MultipartJointBinder.BindingEvidence.PROXIMITY_ONLY_DIAGNOSTIC, bound.binding().evidence());

        var active = new MultipartRuntimeController.FollowSnapshot(
                3L, 3L, 4.0, new MultipartJointBinder.Vec3(0, 0, 0), 180.0, false, true, flatParts, Map.of());
        var outcome = ctrl.updateFollow(key, MultipartParentPolicy.AdmissionMode.PRODUCTION, active,
                MultipartRuntimeControllerTest::bindJoints, MultipartRuntimeControllerTest::bindJoints, mutators, 16.0);
        assertTrue(outcome.rejectedProductionEvidence());
        assertFalse(outcome.updatedParts());
        assertEquals(0, fakePart.setCalls);
    }

    @Test
    void enforcesProductionDefaultDisabledAndCandidateFlagIsolation() {
        String prevDiag = System.getProperty(MultipartParentPolicy.DIAGNOSTIC_ALLOW_PROPERTY);
        String prevProd = System.getProperty(MultipartParentPolicy.PRODUCTION_CANDIDATE_PROPERTY);
        try {
            System.clearProperty(MultipartParentPolicy.DIAGNOSTIC_ALLOW_PROPERTY);
            System.clearProperty(MultipartParentPolicy.PRODUCTION_CANDIDATE_PROPERTY);
            assertFalse(MultipartParentPolicy.isAnyAdmissionEnabled());
            assertFalse(MultipartParentPolicy.isProductionCandidateEnabled());
            assertFalse(MultipartParentPolicy.isDiagnosticOptInEnabled());

            System.setProperty(MultipartParentPolicy.PRODUCTION_CANDIDATE_PROPERTY, "true");
            assertTrue(MultipartParentPolicy.isAnyAdmissionEnabled());
            assertTrue(MultipartParentPolicy.isProductionCandidateEnabled());
            assertEquals(MultipartParentPolicy.AdmissionMode.PRODUCTION, MultipartParentPolicy.activeMode());
            assertFalse(MultipartParentPolicy.isDiagnosticOptInEnabled());
        } finally {
            if (prevDiag == null) System.clearProperty(MultipartParentPolicy.DIAGNOSTIC_ALLOW_PROPERTY);
            else System.setProperty(MultipartParentPolicy.DIAGNOSTIC_ALLOW_PROPERTY, prevDiag);
            if (prevProd == null) System.clearProperty(MultipartParentPolicy.PRODUCTION_CANDIDATE_PROPERTY);
            else System.setProperty(MultipartParentPolicy.PRODUCTION_CANDIDATE_PROPERTY, prevProd);
        }
    }

    @Test
    void holdsTransientOwnerLossAndEscalatesPersistentLossToQuarantine() {
        var ctrl = new MultipartRuntimeController();
        Object level = new Object();
        var key = ctrl.keyOf(false, level, "minecraft:overworld", UUID.randomUUID());

        // Transient 1-tick world-leave loss: holds & gates overrides without escalating.
        assertFalse(ctrl.recordOwnerUnavailable(key, 100L));
        assertTrue(ctrl.isOwnerUnavailable(key));
        assertFalse(ctrl.recordOwnerUnavailable(key, 120L));

        // Restoring ownership clears timer immediately.
        ctrl.clearOwnerUnavailable(key);
        assertFalse(ctrl.isOwnerUnavailable(key));

        // Clock rewind resets start tick safely.
        assertFalse(ctrl.recordOwnerUnavailable(key, 200L));
        assertFalse(ctrl.recordOwnerUnavailable(key, 150L));
        assertFalse(ctrl.recordOwnerUnavailable(key, 189L));

        // Persistent >= 40 ticks escalates to quarantine cleanly.
        assertTrue(ctrl.recordOwnerUnavailable(key, 190L));
        assertTrue(ctrl.markQuarantined(key));
        assertTrue(ctrl.isQuarantined(key));
        assertFalse(ctrl.isOwnerUnavailable(key));

        // Cleanup removes all tracked state.
        ctrl.onLevelUnload(false, level);
        assertEquals(0, ctrl.trackedEntityCount());
    }

    @Test
    void tracksFollowEstablishmentSeparatelyFromSkeletonEligibility() {
        var ctrl = new MultipartRuntimeController();
        Object level = new Object();
        Object mob = new Object();
        var key = ctrl.keyOf(false, level, "minecraft:overworld", UUID.randomUUID());
        var parts = List.of(sample(10, 1L, 0.0, 3.2, 0.0, 0.5));
        var mutators = Map.<Integer, MultipartRuntimeController.PartMutator>of(10, new FakePart(10, 0.0, 3.2, 0.0));

        // Admitted but unbound -> NOT established.
        ctrl.markAdmitted(key, mob, true);
        assertFalse(ctrl.isFollowEstablished(key, mob, MultipartParentPolicy.AdmissionMode.DIAGNOSTIC, 7L));

        // After 1 neutral tick (not yet bound) -> still NOT established.
        var s1 = new MultipartRuntimeController.FollowSnapshot(
                10L, 7L, 4.0, new MultipartJointBinder.Vec3(0, 0, 0), 180.0, true, false, parts, Map.of());
        assertFalse(ctrl.updateFollow(key, MultipartParentPolicy.AdmissionMode.DIAGNOSTIC,
                s1, MultipartRuntimeControllerTest::bindJoints, MultipartRuntimeControllerTest::bindJoints, mutators, 16.0).boundNow());
        assertFalse(ctrl.isFollowEstablished(key, mob, MultipartParentPolicy.AdmissionMode.DIAGNOSTIC, 7L));

        // After 2 consecutive neutral ticks with strict geometry -> established for matching skelGen=7 only.
        var s2 = new MultipartRuntimeController.FollowSnapshot(
                11L, 7L, 4.0, new MultipartJointBinder.Vec3(0, 0, 0), 180.0, true, false, parts, Map.of());
        assertTrue(ctrl.updateFollow(key, MultipartParentPolicy.AdmissionMode.DIAGNOSTIC,
                s2, MultipartRuntimeControllerTest::bindJoints, MultipartRuntimeControllerTest::bindJoints, mutators, 16.0).boundNow());
        assertTrue(ctrl.isFollowEstablished(key, mob, MultipartParentPolicy.AdmissionMode.DIAGNOSTIC, 7L));
        assertTrue(ctrl.isFollowEstablished(key, mob, MultipartParentPolicy.AdmissionMode.PRODUCTION, 7L));
        assertFalse(ctrl.isFollowEstablished(key, mob, MultipartParentPolicy.AdmissionMode.DIAGNOSTIC, 8L));

        // HOLD_STABILIZING immediately revokes establishment.
        ctrl.pauseFollowForHold(key);
        assertFalse(ctrl.isFollowEstablished(key, mob, MultipartParentPolicy.AdmissionMode.DIAGNOSTIC, 7L));
        ctrl.markAdmitted(key, mob, true);
        assertTrue(ctrl.isFollowEstablished(key, mob, MultipartParentPolicy.AdmissionMode.DIAGNOSTIC, 7L));

        // Owner loss immediately revokes establishment; recovery restores it.
        ctrl.recordOwnerUnavailable(key, 12L);
        assertFalse(ctrl.isFollowEstablished(key, mob, MultipartParentPolicy.AdmissionMode.DIAGNOSTIC, 7L));
        ctrl.clearOwnerUnavailable(key);
        ctrl.markAdmitted(key, mob, true);
        assertTrue(ctrl.isFollowEstablished(key, mob, MultipartParentPolicy.AdmissionMode.DIAGNOSTIC, 7L));

        // Quarantine permanently revokes establishment.
        ctrl.markQuarantined(key);
        assertFalse(ctrl.isFollowEstablished(key, mob, MultipartParentPolicy.AdmissionMode.DIAGNOSTIC, 7L));

        // Proximity-only evidence: allowed in DIAGNOSTIC, rejected in PRODUCTION even before specialActive!
        var key2 = ctrl.keyOf(false, level, "minecraft:overworld", UUID.randomUUID());
        Object mob2 = new Object();
        ctrl.markAdmitted(key2, mob2, true);
        var flatParts = List.of(new MultipartJointBinder.PartSample(
                20, 2L, new MultipartJointBinder.Vec3(0.0, 3.2, 0.0), 0.5, 0.0, 0.5));
        var flatMutators = Map.<Integer, MultipartRuntimeController.PartMutator>of(20, new FakePart(20, 0.0, 3.2, 0.0));
        var f1 = new MultipartRuntimeController.FollowSnapshot(
                20L, 5L, 4.0, new MultipartJointBinder.Vec3(0, 0, 0), 180.0, true, false, flatParts, Map.of());
        var f2 = new MultipartRuntimeController.FollowSnapshot(
                21L, 5L, 4.0, new MultipartJointBinder.Vec3(0, 0, 0), 180.0, true, false, flatParts, Map.of());
        ctrl.updateFollow(key2, MultipartParentPolicy.AdmissionMode.PRODUCTION,
                f1, MultipartRuntimeControllerTest::bindJoints, MultipartRuntimeControllerTest::bindJoints, flatMutators, 16.0);
        var flatBound = ctrl.updateFollow(key2, MultipartParentPolicy.AdmissionMode.PRODUCTION,
                f2, MultipartRuntimeControllerTest::bindJoints, MultipartRuntimeControllerTest::bindJoints, flatMutators, 16.0);
        assertTrue(flatBound.boundNow());
        assertFalse(ctrl.isFollowEstablished(key2, mob2, MultipartParentPolicy.AdmissionMode.PRODUCTION, 5L));
        assertTrue(ctrl.isFollowEstablished(key2, mob2, MultipartParentPolicy.AdmissionMode.DIAGNOSTIC, 5L));
    }

    @Test
    void separatesAwaitingInitialRegistrationFromOwnershipLoss() {
        var ctrl = new MultipartRuntimeController();
        Object level = new Object();
        Object mob = new Object();
        var key = ctrl.keyOf(false, level, "minecraft:overworld", UUID.randomUUID());

        // Fresh unapproved entity with MISSING ownership -> awaiting initial registration (no quarantine).
        assertTrue(ctrl.isAwaitingInitialRegistration(key, true, false, false));
        assertFalse(ctrl.isQuarantined(key));

        // FOREIGN/UNKNOWN ownership (ownerMissing=false) MUST NOT be treated as awaiting.
        assertFalse(ctrl.isAwaitingInitialRegistration(key, false, false, false));
        // Already approved by discovery -> missing ownership IS real loss.
        assertFalse(ctrl.isAwaitingInitialRegistration(key, true, false, true));
        // Live EFPI patch present -> missing ownership IS real loss.
        assertFalse(ctrl.isAwaitingInitialRegistration(key, true, true, false));

        // Once admitted, subsequent ownership loss is NEVER treated as awaiting initial registration.
        ctrl.markAdmitted(key, mob, true);
        assertFalse(ctrl.isAwaitingInitialRegistration(key, true, false, false));
        assertFalse(ctrl.recordOwnerUnavailable(key, 100L));
        assertFalse(ctrl.isAwaitingInitialRegistration(key, true, false, false));
        assertTrue(ctrl.recordOwnerUnavailable(key, 140L));
        assertTrue(ctrl.markQuarantined(key));
        assertTrue(ctrl.isQuarantined(key));
        assertFalse(ctrl.isAwaitingInitialRegistration(key, true, false, false));

        // After leave, state is completely released for future chunk reload / respawn.
        ctrl.onEntityLeave(false, level, "minecraft:overworld", key.parentUuid());
        assertFalse(ctrl.isQuarantined(key));
        assertTrue(ctrl.isAwaitingInitialRegistration(key, true, false, false));
    }

    @Test
    void repeatedSameTickObserveDoesNotAdvanceStabilityAndTracksHoldDecision() {
        var ctrl = new MultipartRuntimeController();
        Object level = new Object();
        var key = ctrl.keyOf(false, level, "minecraft:overworld", UUID.randomUUID());
        var parts = List.of(new MultipartParentPolicy.PartObservation(
                10, 1, true, -0.5, 0.0, -0.5, 0.5, 1.0, 0.5));
        var snap10 = new MultipartParentPolicy.GenerationSnapshot(
                10L, MultipartRuntimeController.observerGen(key), 1, true, true, false, 0.0, 0.0, 0.0, 0, parts);

        // First observation on tick 10 -> HOLD_STABILIZING, stable=1.
        assertEquals(MultipartParentPolicy.EligibilityDecision.HOLD_STABILIZING,
                ctrl.observe(MultipartParentPolicy.AdmissionMode.PRODUCTION, key, snap10, false, true, false));
        assertEquals(1, ctrl.consecutiveStableTicks(key));
        assertEquals(MultipartParentPolicy.EligibilityDecision.HOLD_STABILIZING, ctrl.lastDecision(key));

        // Second observation on the SAME tick 10 -> MUST remain HOLD_STABILIZING, stable=1!
        assertEquals(MultipartParentPolicy.EligibilityDecision.HOLD_STABILIZING,
                ctrl.observe(MultipartParentPolicy.AdmissionMode.PRODUCTION, key, snap10, false, true, false));
        assertEquals(1, ctrl.consecutiveStableTicks(key));
        assertEquals(MultipartParentPolicy.EligibilityDecision.HOLD_STABILIZING, ctrl.lastDecision(key));

        // Next consecutive tick 11 -> advances to stable=2 and allows!
        var snap11 = new MultipartParentPolicy.GenerationSnapshot(
                11L, MultipartRuntimeController.observerGen(key), 1, true, true, false, 0.0, 0.0, 0.0, 0, parts);
        assertEquals(MultipartParentPolicy.EligibilityDecision.ALLOWED_PRODUCTION,
                ctrl.observe(MultipartParentPolicy.AdmissionMode.PRODUCTION, key, snap11, false, true, false));
        assertEquals(2, ctrl.consecutiveStableTicks(key));
        assertEquals(MultipartParentPolicy.EligibilityDecision.ALLOWED_PRODUCTION, ctrl.lastDecision(key));
    }
}
