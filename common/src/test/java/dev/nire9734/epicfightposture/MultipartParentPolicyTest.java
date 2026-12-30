package dev.nire9734.epicfightposture;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MultipartParentPolicyTest {
    private static MultipartParentPolicy.PartObservation validHead(int id, int parentId) {
        return new MultipartParentPolicy.PartObservation(
                id, parentId, true, -0.8, 1.5, -0.8, 0.8, 4.0, 0.8);
    }

    private static MultipartParentPolicy.GenerationSnapshot snap(
            long tick, int gen, boolean living, boolean alive, boolean removed,
            double px, double py, double pz, int stableTicks,
            List<MultipartParentPolicy.PartObservation> parts) {
        return new MultipartParentPolicy.GenerationSnapshot(
                tick, gen, 100, living, alive, removed, px, py, pz, stableTicks, parts);
    }

    @Test
    void alwaysRejectsNonLivingExternalInactiveNonFiniteParentAndGenerationChanges() {
        var head = validHead(101, 100);
        var mode = MultipartParentPolicy.AdmissionMode.PRODUCTION;
        assertEquals(MultipartParentPolicy.EligibilityDecision.REJECT_NOT_LIVING,
                MultipartParentPolicy.evaluateParent(mode, snap(1, 1, false, true, false, 0, 0, 0, 3, List.of(head)), null, false, false, false, 16, 2));
        assertEquals(MultipartParentPolicy.EligibilityDecision.REJECT_EXTERNAL_OWNER,
                MultipartParentPolicy.evaluateParent(mode, snap(1, 1, true, true, false, 0, 0, 0, 3, List.of(head)), null, true, false, false, 16, 2));
        assertEquals(MultipartParentPolicy.EligibilityDecision.REJECT_PARENT_INACTIVE,
                MultipartParentPolicy.evaluateParent(mode, snap(1, 1, true, false, false, 0, 0, 0, 3, List.of(head)), null, false, false, false, 16, 2));
        assertEquals(MultipartParentPolicy.EligibilityDecision.REJECT_PARENT_INACTIVE,
                MultipartParentPolicy.evaluateParent(mode, snap(1, 1, true, true, true, 0, 0, 0, 3, List.of(head)), null, false, false, false, 16, 2));
        assertEquals(MultipartParentPolicy.EligibilityDecision.REJECT_INVALID_PARENT_POSITION,
                MultipartParentPolicy.evaluateParent(mode, snap(1, 1, true, true, false, Double.NaN, 0, 0, 3, List.of(head)), null, false, false, false, 16, 2));
        assertEquals(MultipartParentPolicy.EligibilityDecision.REJECT_GENERATION_CHANGED,
                MultipartParentPolicy.evaluateParent(mode, snap(2, 2, true, true, false, 0, 0, 0, 3, List.of(head)),
                        snap(1, 1, true, true, false, 0, 0, 0, 3, List.of(head)), false, false, false, 16, 2));
        assertEquals(MultipartParentPolicy.EligibilityDecision.REJECT_NO_PARTS,
                MultipartParentPolicy.evaluateParent(mode, snap(1, 1, true, true, false, 0, 0, 0, 3, List.of()), null, false, false, false, 16, 2));
    }

    @Test
    void rejectsDuplicatesSelfOwnedMismatchInvalidAabbOutOfRangeAndTopologyChanges() {
        var head = validHead(101, 100);
        var mode = MultipartParentPolicy.AdmissionMode.DIAGNOSTIC;
        assertEquals(MultipartParentPolicy.EligibilityDecision.REJECT_DUPLICATE_PART_ID,
                MultipartParentPolicy.evaluateParent(mode, snap(1, 1, true, true, false, 0, 0, 0, 3, List.of(head, head)), null, false, false, true, 16, 2));
        var selfOwned = validHead(100, 100);
        assertEquals(MultipartParentPolicy.EligibilityDecision.REJECT_OWNERSHIP_MISMATCH,
                MultipartParentPolicy.evaluateParent(mode, snap(1, 1, true, true, false, 0, 0, 0, 3, List.of(selfOwned)), null, false, false, true, 16, 2));
        var wrongOwner = new MultipartParentPolicy.PartObservation(101, 999, true, -1, 1, -1, 1, 3, 1);
        assertEquals(MultipartParentPolicy.EligibilityDecision.REJECT_OWNERSHIP_MISMATCH,
                MultipartParentPolicy.evaluateParent(mode, snap(1, 1, true, true, false, 0, 0, 0, 3, List.of(wrongOwner)), null, false, false, true, 16, 2));
        var nanPart = new MultipartParentPolicy.PartObservation(101, 100, true, Double.NaN, 1, -1, 1, 3, 1);
        assertEquals(MultipartParentPolicy.EligibilityDecision.REJECT_INVALID_AABB,
                MultipartParentPolicy.evaluateParent(mode, snap(1, 1, true, true, false, 0, 0, 0, 3, List.of(nanPart)), null, false, false, true, 16, 2));
        var uninitHead = new MultipartParentPolicy.PartObservation(101, 100, true, -0.8, 60.0, -0.8, 0.8, 62.5, 0.8);
        assertEquals(MultipartParentPolicy.EligibilityDecision.REJECT_OUT_OF_RANGE_OFFSET,
                MultipartParentPolicy.evaluateParent(mode, snap(1, 1, true, true, false, 0, 0, 0, 3, List.of(uninitHead)), null, false, false, true, 16, 2));

        var prev = snap(1, 1, true, true, false, 0, 0, 0, 2, List.of(head));
        var changed = snap(2, 1, true, true, false, 0, 0, 0, 3, List.of(head, validHead(102, 100)));
        assertEquals(MultipartParentPolicy.EligibilityDecision.REJECT_TOPOLOGY_CHANGED,
                MultipartParentPolicy.evaluateParent(mode, changed, prev, false, false, true, 16, 2));
    }

    @Test
    void separatesStabilizationDiagnosticAndProductionContracts() {
        var prev = snap(1, 1, true, true, false, 0, 0, 0, 1, List.of(validHead(101, 100)));
        var curr = snap(2, 1, true, true, false, 0, 0, 0, 2, List.of(validHead(101, 100)));

        // Still stabilizing after 1 tick.
        assertEquals(MultipartParentPolicy.EligibilityDecision.HOLD_STABILIZING,
                MultipartParentPolicy.evaluateParent(MultipartParentPolicy.AdmissionMode.DIAGNOSTIC, prev, null, false, false, true, 16, 2));

        // Diagnostic opt-in NEVER enables production.
        assertEquals(MultipartParentPolicy.EligibilityDecision.HOLD_PRODUCTION_DISABLED,
                MultipartParentPolicy.evaluateParent(MultipartParentPolicy.AdmissionMode.PRODUCTION, curr, prev, false, false, true, 16, 2));
        assertEquals(MultipartParentPolicy.EligibilityDecision.ALLOWED_PRODUCTION,
                MultipartParentPolicy.evaluateParent(MultipartParentPolicy.AdmissionMode.PRODUCTION, curr, prev, false, true, false, 16, 2));

        // Production approval flag does not bypass diagnostic opt-in.
        assertEquals(MultipartParentPolicy.EligibilityDecision.HOLD_DIAGNOSTIC_DISABLED,
                MultipartParentPolicy.evaluateParent(MultipartParentPolicy.AdmissionMode.DIAGNOSTIC, curr, prev, false, true, false, 16, 2));
        assertEquals(MultipartParentPolicy.EligibilityDecision.ALLOWED_DIAGNOSTIC_ONLY,
                MultipartParentPolicy.evaluateParent(MultipartParentPolicy.AdmissionMode.DIAGNOSTIC, curr, prev, false, false, true, 16, 2));
    }

    @Test
    void damageForwardingGuardAllowsDistinctHitsAndCatchesAlternatingDuplicates() {
        var guard = new MultipartParentPolicy.DamageForwardingGuard();
        // Two legitimate separate hits (tokens 1001 and 1002) by same attacker on same parent in same tick -> BOTH allowed!
        assertTrue(guard.tryAccept(10, 100, 7, 1001L));
        assertTrue(guard.tryAccept(10, 100, 7, 1002L));
        // Alternating duplicates (A, B, A, B) -> BOTH suppressed!
        assertFalse(guard.tryAccept(10, 100, 7, 1001L));
        assertFalse(guard.tryAccept(10, 100, 7, 1002L));
        // Next tick permits same token reuse cleanly.
        assertTrue(guard.tryAccept(11, 100, 7, 1001L));
        guard.reset();
        assertTrue(guard.tryAccept(10, 100, 7, 1001L));
    }
}
