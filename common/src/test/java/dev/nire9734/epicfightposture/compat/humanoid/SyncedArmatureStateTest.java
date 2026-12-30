package dev.nire9734.epicfightposture.compat.humanoid;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Regression tests covering audit findings M-24, M-25, M-26, and M-27. */
class SyncedArmatureStateTest {
    private static final String FP = "a".repeat(64);
    @TempDir Path configDir;

    @Test
    void m24_deferredUpdateIsDistinctFromAppliedAndNeverLostToNoOpCache() {
        ResourceLocation boss = ResourceLocation.tryParse("cataclysm:boss");
        SyncedArmatureState state = new SyncedArmatureState();
        HumanoidJointPositions skel1 = HumanoidJointPositionsTest.upright(2.2f);
        HumanoidJointPositions skel2 = HumanoidJointPositionsTest.upright(2.3f);

        // Initial apply succeeds.
        var applied1 = state.recordApplied(boss, skel1.canonicalHash(), skel1);
        assertEquals(SyncedArmatureState.Status.APPLIED, applied1.status());
        assertTrue(applied1.followEligible());
        assertFalse(state.hasPendingUpdate(boss));
        long gen1 = applied1.generation();

        // Update during combat is deferred: old applied hash & generation preserved,
        // pending flag raised, and part-following disqualified until resolved.
        var deferred = state.recordDeferred(boss, skel2.canonicalHash(), "active_combat");
        assertEquals(SyncedArmatureState.Status.DEFERRED_IN_COMBAT, deferred.status());
        assertEquals(skel1.canonicalHash(), deferred.appliedHash());
        assertEquals(skel2.canonicalHash(), deferred.requestedHash());
        assertEquals(gen1, deferred.generation());
        assertTrue(state.hasPendingUpdate(boss));
        assertFalse(state.isFollowEligible(boss));
        assertEquals(SyncedArmatureState.EntityRole.DEFERRED,
                state.evaluateFollow(boss, true, true, true).role());

        // Processor must NOT short-circuit while deferred update is pending.
        RendererDiscoveryStore.bootstrap("srv-m24", configDir);
        RendererDiscoveryReportProcessor.invalidateRuntimeValidation();
        UUID op = UUID.randomUUID();
        int[] registerCalls = {0};
        boolean[] combatActive = {true};

        var r1 = RendererDiscoveryReportProcessor.process(
                op, FP, Set.of(boss), Set.of(), Set.of(boss), Set.of(),
                Map.of(boss, skel2),
                id -> new float[]{2.5f, 4.0f},
                (id, pos) -> true,
                state::hasPendingUpdate,
                id -> true,
                (id, kind) -> {
                    registerCalls[0]++;
                    if (combatActive[0]) {
                        state.recordDeferred(id, skel2.canonicalHash(), "active_combat");
                        return false;
                    }
                    state.recordApplied(id, skel2.canonicalHash(), skel2);
                    return true;
                },
                affected -> new RendererDiscoveryRuntime.LiveRefresh(0, 0));
        assertTrue(r1.accepted());
        assertEquals(1, registerCalls[0]);
        assertTrue(state.hasPendingUpdate(boss));

        // Identical report resubmitted after combat ends MUST still trigger re-evaluation!
        combatActive[0] = false;
        var r2 = RendererDiscoveryReportProcessor.process(
                op, FP, Set.of(boss), Set.of(), Set.of(boss), Set.of(),
                Map.of(boss, skel2),
                id -> new float[]{2.5f, 4.0f},
                (id, pos) -> true,
                state::hasPendingUpdate,
                id -> true,
                (id, kind) -> {
                    registerCalls[0]++;
                    state.recordApplied(id, skel2.canonicalHash(), skel2);
                    return true;
                },
                affected -> new RendererDiscoveryRuntime.LiveRefresh(0, 0));
        assertTrue(r2.accepted());
        assertEquals(2, registerCalls[0], "deferred update must not be swallowed by no-op cache");
        assertFalse(state.hasPendingUpdate(boss));
        assertEquals(SyncedArmatureState.Status.APPLIED, state.status(boss));
        assertEquals(skel2.canonicalHash(), state.appliedHash(boss));
        assertTrue(state.isFollowEligible(boss));
        long gen2 = state.generation(boss);
        assertTrue(gen2 > gen1);

        // Distinguish stale pre-update live rig from matching newly spawned live rig.
        assertEquals(SyncedArmatureState.EntityRole.STALE_EXISTING,
                state.evaluateFollow(boss, true, true, false).role());
        assertEquals(SyncedArmatureState.EntityRole.CURRENT_MATCH,
                state.evaluateFollow(boss, true, true, true).role());
    }

    @Test
    void m25_conflictAndInvalidDisqualifyFollowWithoutMutatingLiveCombatArmature() {
        ResourceLocation boss = ResourceLocation.tryParse("cataclysm:boss");
        SyncedArmatureState state = new SyncedArmatureState();
        HumanoidJointPositions skel = HumanoidJointPositionsTest.upright(2.2f);

        var applied = state.recordApplied(boss, skel.canonicalHash(), skel);
        assertTrue(state.isFollowEligible(boss));

        // Conflict during combat preserves live applied armature but disqualifies follow.
        var deferredConflict = state.recordWithheldConflict(boss, true, "conflict_in_combat");
        assertEquals(SyncedArmatureState.Status.DEFERRED_IN_COMBAT, deferredConflict.status());
        assertEquals(skel.canonicalHash(), deferredConflict.appliedHash());
        assertEquals(applied.generation(), deferredConflict.generation());
        assertFalse(state.isFollowEligible(boss));
        assertTrue(state.hasPendingUpdate(boss));

        // Once combat ends, conflict resolves to canonical withheld state.
        var withheld = state.recordWithheldConflict(boss, false, "op_conflict");
        assertEquals(SyncedArmatureState.Status.WITHHELD_CONFLICT, withheld.status());
        assertEquals("canonical", withheld.appliedHash());
        assertNull(withheld.appliedPositions());
        assertFalse(state.isFollowEligible(boss));
        assertFalse(state.hasPendingUpdate(boss));

        // Invalid persisted skeleton is also ineligible for follow.
        var invalid = state.recordRejectedInvalid(boss, false, "bad_dims");
        assertEquals(SyncedArmatureState.Status.REJECTED_INVALID, invalid.status());
        assertFalse(state.isFollowEligible(boss));
    }

    @Test
    void m27_consensusRecordsExactMatchVsToleranceDisagreement() {
        ResourceLocation boss = ResourceLocation.tryParse("cataclysm:boss");
        RendererDiscoveryStore.bootstrap("srv-m27", configDir);
        UUID opA = UUID.randomUUID();
        UUID opB = UUID.randomUUID();
        HumanoidJointPositions skelA = HumanoidJointPositionsTest.upright(2.2f);

        // Exact match across both OPs.
        RendererDiscoveryStore.acceptOperatorReport(
                opA, FP, Set.of(boss), Set.of(), Set.of(boss), Set.of(), Map.of(boss, skelA));
        RendererDiscoveryStore.acceptOperatorReport(
                opB, FP, Set.of(boss), Set.of(), Set.of(boss), Set.of(), Map.of(boss, skelA));
        var exact = RendererDiscoveryStore.approvedSkeletonConsensus(boss);
        assertNotNull(exact);
        assertTrue(exact.exactMatch());
        assertEquals(0.0F, exact.maxDisagreement());
        assertEquals(2, exact.agreeingReports());

        // Minor rounding within 0.02F tolerance is explicitly surfaced.
        float[] rounded = skelA.toFloatArray();
        rounded[1] += 0.008f;
        HumanoidJointPositions skelRounded = new HumanoidJointPositions(rounded);
        RendererDiscoveryStore.acceptOperatorReport(
                opB, FP, Set.of(boss), Set.of(), Set.of(boss), Set.of(), Map.of(boss, skelRounded));
        var tol = RendererDiscoveryStore.approvedSkeletonConsensus(boss);
        assertNotNull(tol);
        assertFalse(tol.exactMatch());
        assertTrue(tol.maxDisagreement() > 0.0F);
        assertTrue(tol.maxDisagreement() <= HumanoidJointPositions.MATCH_EPSILON);
    }
}
