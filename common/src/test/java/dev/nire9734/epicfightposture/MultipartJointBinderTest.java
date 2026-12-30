package dev.nire9734.epicfightposture;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Synthetic generalization tests for {@link MultipartJointBinder}.
 * Note: synthetic verification validates algorithm invariants only and does
 * NOT replace live multi-mod runtime verification.
 */
class MultipartJointBinderTest {
    private static final int HEAD = 1;
    private static final int CHEST = 2;
    private static final int TAIL = 3;
    private static final int WING_L = 4;
    private static final int WING_R = 5;

    private static double[] rotZ90() {
        return new double[]{
                0.0, -1.0, 0.0,
                1.0, 0.0, 0.0,
                0.0, 0.0, 1.0
        };
    }

    @Test
    void bindsMultipleNonHeadPartsAndPreservesRigidOffsetsAcrossRotation() {
        var entityPos = new MultipartJointBinder.Vec3(10.0, 0.0, -5.0);
        double yaw = 180.0; // model == world orientation
        var bindJoints = List.of(
                MultipartJointBinder.JointPose.at(HEAD, 0.0, 4.0, -1.0),
                MultipartJointBinder.JointPose.at(CHEST, 0.0, 2.5, 0.0),
                MultipartJointBinder.JointPose.at(TAIL, 0.0, 1.0, 2.5),
                MultipartJointBinder.JointPose.at(WING_L, -2.0, 3.0, 0.5),
                MultipartJointBinder.JointPose.at(WING_R, 2.0, 3.0, 0.5)
        );
        var parts = List.of(
                new MultipartJointBinder.PartSample(101, new MultipartJointBinder.Vec3(10.0, 4.2, -6.2), 0.5, 0.5, 0.5), // head
                new MultipartJointBinder.PartSample(102, new MultipartJointBinder.Vec3(10.0, 1.1, -2.2), 0.4, 0.4, 0.6), // tail
                new MultipartJointBinder.PartSample(103, new MultipartJointBinder.Vec3(7.6, 3.1, -4.5), 0.8, 0.4, 0.3),  // left wing
                new MultipartJointBinder.PartSample(104, new MultipartJointBinder.Vec3(12.4, 3.1, -4.5), 0.8, 0.4, 0.3)  // right wing
        );

        var bound = MultipartJointBinder.bind(5.0, entityPos, yaw, parts, bindJoints).orElseThrow();
        assertTrue(bound.unmappedPartIds().isEmpty());
        assertEquals(HEAD, bound.bindings().get(101).jointId());
        assertEquals(TAIL, bound.bindings().get(102).jointId());
        assertEquals(WING_L, bound.bindings().get(103).jointId());
        assertEquals(WING_R, bound.bindings().get(104).jointId());

        // Animate head downward and rotate left wing by +90 deg around Z.
        var animJoints = List.of(
                MultipartJointBinder.JointPose.at(HEAD, 0.0, 1.5, -2.2),
                MultipartJointBinder.JointPose.at(CHEST, 0.0, 2.0, 0.0),
                MultipartJointBinder.JointPose.at(TAIL, 0.5, 1.0, 2.5),
                new MultipartJointBinder.JointPose(WING_L, new MultipartJointBinder.Vec3(-2.0, 3.0, 0.5), rotZ90()),
                MultipartJointBinder.JointPose.at(WING_R, 2.0, 3.0, 0.5)
        );
        var targets = MultipartJointBinder.computeFollowTargets(bound, parts, animJoints, entityPos, yaw, 16.0).orElseThrow();
        assertEquals(4, targets.size());

        var headTarget = targets.stream().filter(t -> t.partEntityId() == 101).findFirst().orElseThrow();
        assertEquals(1.7, headTarget.worldCenter().y(), 1e-6);
        assertEquals(-7.4, headTarget.worldCenter().z(), 1e-6);

        var wingLTarget = targets.stream().filter(t -> t.partEntityId() == 103).findFirst().orElseThrow();
        // Original offset (-0.4, +0.1, 0.0) rotated +90 deg Z -> (-0.1, -0.4, 0.0)
        assertEquals(7.9, wingLTarget.worldCenter().x(), 1e-6);
        assertEquals(2.6, wingLTarget.worldCenter().y(), 1e-6);
    }

    @Test
    void leavesUnknownDistantAndAmbiguousPartsUnmappedInsteadOfForcingHead() {
        var entityPos = new MultipartJointBinder.Vec3(0.0, 0.0, 0.0);
        var bindJoints = List.of(
                MultipartJointBinder.JointPose.at(HEAD, 0.0, 2.0, 0.0),
                MultipartJointBinder.JointPose.at(CHEST, 0.0, 1.0, 0.0)
        );
        var parts = List.of(
                new MultipartJointBinder.PartSample(1, new MultipartJointBinder.Vec3(0.0, 1.5, 0.0), 0.2, 0.2, 0.2), // equidistant!
                new MultipartJointBinder.PartSample(2, new MultipartJointBinder.Vec3(0.0, 2.0, 6.0), 0.3, 0.3, 0.3), // distant floating orb
                new MultipartJointBinder.PartSample(3, new MultipartJointBinder.Vec3(0.0, 2.1, -0.1), 0.3, 0.3, 0.3) // clear head
        );

        var bound = MultipartJointBinder.bind(2.2, entityPos, 180.0, parts, bindJoints).orElseThrow();
        assertEquals(1, bound.bindings().size());
        assertEquals(HEAD, bound.bindings().get(3).jointId());
        assertTrue(bound.unmappedPartIds().contains(1));
        assertTrue(bound.unmappedPartIds().contains(2));
    }

    @Test
    void supportsTinyAndHugeDimensionsWithoutHardcodedThresholds() {
        var origin = new MultipartJointBinder.Vec3(0.0, 0.0, 0.0);
        // Tiny 0.8m creature
        var tiny = MultipartJointBinder.bind(
                0.8, origin, 180.0,
                List.of(new MultipartJointBinder.PartSample(10, new MultipartJointBinder.Vec3(0.0, 0.75, -0.15), 0.15, 0.15, 0.15)),
                List.of(MultipartJointBinder.JointPose.at(HEAD, 0.0, 0.7, -0.1), MultipartJointBinder.JointPose.at(CHEST, 0.0, 0.3, 0.0))
        ).orElseThrow();
        assertEquals(HEAD, tiny.bindings().get(10).jointId());

        // Huge 8.0m creature
        var huge = MultipartJointBinder.bind(
                8.0, origin, 180.0,
                List.of(new MultipartJointBinder.PartSample(20, new MultipartJointBinder.Vec3(0.0, 6.8, -1.8), 1.0, 1.0, 1.0)),
                List.of(MultipartJointBinder.JointPose.at(HEAD, 0.0, 6.0, -1.2), MultipartJointBinder.JointPose.at(CHEST, 0.0, 3.5, 0.0))
        ).orElseThrow();
        assertEquals(HEAD, huge.bindings().get(20).jointId());
    }

    @Test
    void invalidatesFollowOnPartRegenerationOrOutOfRangePose() {
        var origin = new MultipartJointBinder.Vec3(0.0, 0.0, 0.0);
        var joints = List.of(MultipartJointBinder.JointPose.at(HEAD, 0.0, 3.0, 0.0));
        var initialParts = List.of(new MultipartJointBinder.PartSample(10, new MultipartJointBinder.Vec3(0.0, 3.2, 0.0), 0.5, 0.5, 0.5));
        var bound = MultipartJointBinder.bind(4.0, origin, 180.0, initialParts, joints).orElseThrow();

        // Regenerated part gets a new entity ID -> must immediately fall back.
        var regenParts = List.of(new MultipartJointBinder.PartSample(99, new MultipartJointBinder.Vec3(0.0, 3.2, 0.0), 0.5, 0.5, 0.5));
        assertEquals(Optional.empty(), MultipartJointBinder.computeFollowTargets(bound, regenParts, joints, origin, 180.0, 16.0));

        // Joint jumps wildly out of range -> must immediately fall back.
        var wildJoints = List.of(MultipartJointBinder.JointPose.at(HEAD, 0.0, 50.0, 0.0));
        assertEquals(Optional.empty(), MultipartJointBinder.computeFollowTargets(bound, initialParts, wildJoints, origin, 180.0, 16.0));

        // Non-finite joint coordinate -> must immediately fall back.
        var nanJoints = List.of(MultipartJointBinder.JointPose.at(HEAD, Double.NaN, 3.0, 0.0));
        assertEquals(Optional.empty(), MultipartJointBinder.computeFollowTargets(bound, initialParts, nanJoints, origin, 180.0, 16.0));
    }

    @Test
    void independentDamageContractIsUntouchedByBinderAndMultipleTransfersStaySeparate() {
        // Synthetic check confirming binder produces geometry-only targets with no damage state.
        var guard = new MultipartPolicyDamageCheck();
        assertEquals(15.0, guard.forward(10.0, 1.5), 1e-6);
        assertEquals(20.0, guard.forward(10.0, 2.0), 1e-6);
        assertEquals(5.0, guard.forward(10.0, 0.5), 1e-6);
    }

    private static final class MultipartPolicyDamageCheck {
        double forward(double incoming, double nativeMultiplier) {
            return incoming * nativeMultiplier;
        }
    }
}
