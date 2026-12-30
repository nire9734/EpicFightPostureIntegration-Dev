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
    void requiresStrictlyConsecutiveTicksAndResetsOnGapsOrRewinds() {
        var obs = new MultipartParentObserver(16.0, 2);
        var id = UUID.randomUUID();
        var mode = MultipartParentPolicy.AdmissionMode.DIAGNOSTIC;

        // Tick 0: early uninitialized head at Y=60.0 -> rejected & stability 0.
        assertEquals(MultipartParentPolicy.EligibilityDecision.REJECT_OUT_OF_RANGE_OFFSET,
                obs.observe(mode, false, OW, id, snap(0, 1, 100, List.of(part(101, 100, 60.0))), false, false, true));
        assertEquals(0, obs.consecutiveStableTicks(false, 1, OW, id));

        // Tick 1: valid -> HOLD_STABILIZING (1/2).
        assertEquals(MultipartParentPolicy.EligibilityDecision.HOLD_STABILIZING,
                obs.observe(mode, false, OW, id, snap(1, 1, 100, List.of(part(101, 100, 2.4))), false, false, true));
        assertEquals(1, obs.consecutiveStableTicks(false, 1, OW, id));

        // Same tick 1 again -> idempotent (still 1/2).
        assertEquals(MultipartParentPolicy.EligibilityDecision.HOLD_STABILIZING,
                obs.observe(mode, false, OW, id, snap(1, 1, 100, List.of(part(101, 100, 2.4))), false, false, true));
        assertEquals(1, obs.consecutiveStableTicks(false, 1, OW, id));

        // M-01: tick gap (1 -> 5) -> MUST reset to 1/2, NOT advance to 2/2!
        assertEquals(MultipartParentPolicy.EligibilityDecision.HOLD_STABILIZING,
                obs.observe(mode, false, OW, id, snap(5, 1, 100, List.of(part(101, 100, 2.4))), false, false, true));
        assertEquals(1, obs.consecutiveStableTicks(false, 1, OW, id));

        // Strictly consecutive tick (5 -> 6) -> ALLOWED_DIAGNOSTIC_ONLY (2/2)!
        assertEquals(MultipartParentPolicy.EligibilityDecision.ALLOWED_DIAGNOSTIC_ONLY,
                obs.observe(mode, false, OW, id, snap(6, 1, 100, List.of(part(101, 100, 2.4))), false, false, true));
        assertEquals(2, obs.consecutiveStableTicks(false, 1, OW, id));

        // Clock rewind (6 -> 4) -> resets to 1/2!
        assertEquals(MultipartParentPolicy.EligibilityDecision.HOLD_STABILIZING,
                obs.observe(mode, false, OW, id, snap(4, 1, 100, List.of(part(101, 100, 2.4))), false, false, true));
        assertEquals(1, obs.consecutiveStableTicks(false, 1, OW, id));
    }

    @Test
    void isolatesClientAndServerSidesAndDistinctLevelGenerations() {
        var obs = new MultipartParentObserver(16.0, 2);
        var id = UUID.randomUUID();
        var mode = MultipartParentPolicy.AdmissionMode.DIAGNOSTIC;

        // Server side stabilizes over ticks 1 -> 2.
        obs.observe(mode, false, OW, id, snap(1, 1, 100, List.of(part(101, 100, 2.4))), false, false, true);
        assertEquals(MultipartParentPolicy.EligibilityDecision.ALLOWED_DIAGNOSTIC_ONLY,
                obs.observe(mode, false, OW, id, snap(2, 1, 100, List.of(part(101, 100, 2.4))), false, false, true));

        // M-02: Client side on same dimension & UUID MUST NOT share Server state!
        assertEquals(MultipartParentPolicy.EligibilityDecision.HOLD_STABILIZING,
                obs.observe(mode, true, OW, id, snap(2, 1, 100, List.of(part(101, 100, 2.4))), false, false, true));
        assertEquals(1, obs.consecutiveStableTicks(true, 1, OW, id));
        assertEquals(2, obs.consecutiveStableTicks(false, 1, OW, id));

        // Different level generation starts fresh.
        assertEquals(MultipartParentPolicy.EligibilityDecision.HOLD_STABILIZING,
                obs.observe(mode, false, OW, id, snap(3, 2, 100, List.of(part(101, 100, 2.4))), false, false, true));

        // Different dimension starts fresh.
        assertEquals(MultipartParentPolicy.EligibilityDecision.HOLD_STABILIZING,
                obs.observe(mode, false, NETHER, id, snap(3, 1, 100, List.of(part(101, 100, 2.4))), false, false, true));

        // Topology change resets stability immediately.
        assertEquals(MultipartParentPolicy.EligibilityDecision.REJECT_TOPOLOGY_CHANGED,
                obs.observe(mode, false, OW, id, snap(3, 1, 100, List.of(part(101, 100, 2.4), part(102, 100, 2.4))), false, false, true));
        assertEquals(0, obs.consecutiveStableTicks(false, 1, OW, id));

        obs.clearLevel(false, 1, OW);
        assertEquals(3, obs.trackedCount());
        obs.clearAll();
        assertEquals(0, obs.trackedCount());
    }
}
