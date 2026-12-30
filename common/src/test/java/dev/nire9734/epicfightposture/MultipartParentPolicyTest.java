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
            long tick, boolean living, boolean alive, boolean removed,
            List<MultipartParentPolicy.PartObservation> parts) {
        return new MultipartParentPolicy.GenerationSnapshot(tick, 100, living, alive, removed, 0, 0, 0, parts);
    }

    @Test
    void alwaysRejectsNonLivingExternalInactiveAndEmptyParts() {
        var head = validHead(101, 100);
        assertEquals(MultipartParentPolicy.EligibilityDecision.REJECT_NOT_LIVING,
                MultipartParentPolicy.evaluateParent(snap(1, false, true, false, List.of(head)), null, false, false, 16));
        assertEquals(MultipartParentPolicy.EligibilityDecision.REJECT_EXTERNAL_OWNER,
                MultipartParentPolicy.evaluateParent(snap(1, true, true, false, List.of(head)), null, true, false, 16));
        assertEquals(MultipartParentPolicy.EligibilityDecision.REJECT_PARENT_INACTIVE,
                MultipartParentPolicy.evaluateParent(snap(1, true, false, false, List.of(head)), null, false, false, 16));
        assertEquals(MultipartParentPolicy.EligibilityDecision.REJECT_PARENT_INACTIVE,
                MultipartParentPolicy.evaluateParent(snap(1, true, true, true, List.of(head)), null, false, false, 16));
        assertEquals(MultipartParentPolicy.EligibilityDecision.REJECT_NO_PARTS,
                MultipartParentPolicy.evaluateParent(snap(1, true, true, false, List.of()), null, false, false, 16));
    }

    @Test
    void rejectsOwnershipMismatchInvalidAabbOutOfRangeAndTopologyChanges() {
        var wrongOwner = new MultipartParentPolicy.PartObservation(101, 999, true, -1, 1, -1, 1, 3, 1);
        assertEquals(MultipartParentPolicy.EligibilityDecision.REJECT_OWNERSHIP_MISMATCH,
                MultipartParentPolicy.evaluateParent(snap(1, true, true, false, List.of(wrongOwner)), null, false, false, 16));

        var nanPart = new MultipartParentPolicy.PartObservation(101, 100, true, Double.NaN, 1, -1, 1, 3, 1);
        assertEquals(MultipartParentPolicy.EligibilityDecision.REJECT_INVALID_AABB,
                MultipartParentPolicy.evaluateParent(snap(1, true, true, false, List.of(nanPart)), null, false, false, 16));

        // Mirrors Netherite Monstrosity early-init head AABB at Y=60.0 relative to parent.
        var uninitHead = new MultipartParentPolicy.PartObservation(101, 100, true, -0.8, 60.0, -0.8, 0.8, 62.5, 0.8);
        assertEquals(MultipartParentPolicy.EligibilityDecision.REJECT_OUT_OF_RANGE_OFFSET,
                MultipartParentPolicy.evaluateParent(snap(1, true, true, false, List.of(uninitHead)), null, false, false, 16));

        var prev = snap(1, true, true, false, List.of(validHead(101, 100)));
        var changed = snap(2, true, true, false, List.of(validHead(101, 100), validHead(102, 100)));
        assertEquals(MultipartParentPolicy.EligibilityDecision.REJECT_TOPOLOGY_CHANGED,
                MultipartParentPolicy.evaluateParent(changed, prev, false, false, 16));
    }

    @Test
    void holdsValidMultipartParentWhenGeneralProductionNotApproved() {
        var prev = snap(1, true, true, false, List.of(validHead(101, 100)));
        var curr = snap(2, true, true, false, List.of(validHead(101, 100)));
        assertEquals(MultipartParentPolicy.EligibilityDecision.HOLD_PRODUCTION_DISABLED,
                MultipartParentPolicy.evaluateParent(curr, prev, false, false, 16));
        assertEquals(MultipartParentPolicy.EligibilityDecision.ALLOWED_DIAGNOSTIC_ONLY,
                MultipartParentPolicy.evaluateParent(curr, prev, false, true, 16));
    }

    @Test
    void damageForwardingGuardDeduplicatesSameTickSameAttacker() {
        var guard = new MultipartParentPolicy.DamageForwardingGuard();
        assertTrue(guard.tryAccept(10, 7, 100));
        assertFalse(guard.tryAccept(10, 7, 100));
        assertTrue(guard.tryAccept(11, 7, 100));
        assertTrue(guard.tryAccept(11, 8, 100));
        guard.reset();
        assertTrue(guard.tryAccept(11, 8, 100));
    }
}
