package dev.nire9734.epicfightposture;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class MultipartParentObserverTest {
    private static final String OW = "minecraft:overworld";
    private static final String NETHER = "minecraft:the_nether";

    private static MultipartParentPolicy.PartObservation part(int id, int parentId, double y) {
        return new MultipartParentPolicy.PartObservation(id, parentId, true, -0.8, y, -0.8, 0.8, y + 2.5, 0.8);
    }

    private static MultipartParentPolicy.GenerationSnapshot snap(
            long tick, int gen, int parentId, List<MultipartParentPolicy.PartObservation> parts) {
        return new MultipartParentPolicy.GenerationSnapshot(tick, gen, parentId, true, true, false, 0, 0, 0, 0, parts);
    }

    @Test
    void stabilizesAfterConsecutiveValidTicksAndResetsOnEarlyAnomaly() {
        var obs = new MultipartParentObserver(16.0, 2);
        var id = UUID.randomUUID();

        // Tick 0: early uninitialized head at Y=60.0 -> rejected & stability stays 0.
        assertEquals(MultipartParentPolicy.EligibilityDecision.REJECT_OUT_OF_RANGE_OFFSET,
                obs.observe(MultipartParentPolicy.AdmissionMode.DIAGNOSTIC, OW, id,
                        snap(0, 1, 100, List.of(part(101, 100, 60.0))), false, false, true));
        assertEquals(0, obs.consecutiveStableTicks(OW, id));

        // Tick 1: valid AABB -> HOLD_STABILIZING (1/2).
        assertEquals(MultipartParentPolicy.EligibilityDecision.HOLD_STABILIZING,
                obs.observe(MultipartParentPolicy.AdmissionMode.DIAGNOSTIC, OW, id,
                        snap(1, 1, 100, List.of(part(101, 100, 2.4))), false, false, true));
        assertEquals(1, obs.consecutiveStableTicks(OW, id));

        // Tick 2: still valid & identical topology -> ALLOWED_DIAGNOSTIC_ONLY (2/2).
        assertEquals(MultipartParentPolicy.EligibilityDecision.ALLOWED_DIAGNOSTIC_ONLY,
                obs.observe(MultipartParentPolicy.AdmissionMode.DIAGNOSTIC, OW, id,
                        snap(2, 1, 100, List.of(part(101, 100, 2.4))), false, false, true));
        assertEquals(2, obs.consecutiveStableTicks(OW, id));

        // Production mode remains strictly held even when diagnostic opt-in is true!
        assertEquals(MultipartParentPolicy.EligibilityDecision.HOLD_PRODUCTION_DISABLED,
                obs.observe(MultipartParentPolicy.AdmissionMode.PRODUCTION, OW, id,
                        snap(3, 1, 100, List.of(part(101, 100, 2.4))), false, false, true));
    }

    @Test
    void isolatesLevelsGenerationsAndCleansUpOnLeave() {
        var obs = new MultipartParentObserver(16.0, 2);
        var id = UUID.randomUUID();
        obs.observe(MultipartParentPolicy.AdmissionMode.DIAGNOSTIC, OW, id, snap(1, 1, 100, List.of(part(101, 100, 2.4))), false, false, true);
        obs.observe(MultipartParentPolicy.AdmissionMode.DIAGNOSTIC, OW, id, snap(2, 1, 100, List.of(part(101, 100, 2.4))), false, false, true);
        assertEquals(2, obs.consecutiveStableTicks(OW, id));

        // Different level starts fresh (HOLD_STABILIZING).
        assertEquals(MultipartParentPolicy.EligibilityDecision.HOLD_STABILIZING,
                obs.observe(MultipartParentPolicy.AdmissionMode.DIAGNOSTIC, NETHER, id, snap(3, 1, 100, List.of(part(101, 100, 2.4))), false, false, true));

        // Topology change resets stability immediately.
        assertEquals(MultipartParentPolicy.EligibilityDecision.REJECT_TOPOLOGY_CHANGED,
                obs.observe(MultipartParentPolicy.AdmissionMode.DIAGNOSTIC, OW, id, snap(3, 1, 100, List.of(part(101, 100, 2.4), part(102, 100, 2.4))), false, false, true));
        assertEquals(0, obs.consecutiveStableTicks(OW, id));

        obs.clearLevel(OW);
        assertEquals(1, obs.trackedCount());
        obs.clearAll();
        assertEquals(0, obs.trackedCount());
    }
}
