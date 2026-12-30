package dev.nire9734.epicfightposture;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Synthetic invariant tests for {@link MultipartJointBinder}.
 * Note: synthetic verification validates algorithm invariants only and does
 * NOT replace live multi-mod runtime verification.
 */
class MultipartJointBinderTest {
    private static final long SKEL_GEN = 42L;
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
        double yaw = 180.0;
        var bindJoints = List.of(
                MultipartJointBinder.JointPose.at(HEAD, 0.0, 4.0, -1.0),
                MultipartJointBinder.JointPose.at(CHEST, 0.0, 2.5, 0.0),
                MultipartJointBinder.JointPose.at(TAIL, 0.0, 1.0, 2.5),
                MultipartJointBinder.JointPose.at(WING_L, -2.0, 3.0, 0.5),
                MultipartJointBinder.JointPose.at(WING_R, 2.0, 3.0, 0.5)
        );
        var parts = List.of(
                new MultipartJointBinder.PartSample(101, 1001L, new MultipartJointBinder.Vec3(10.0, 4.2, -6.2), 0.5, 0.5, 0.5),
                new MultipartJointBinder.PartSample(102, 1002L, new MultipartJointBinder.Vec3(10.0, 1.1, -2.2), 0.4, 0.4, 0.6),
                new MultipartJointBinder.PartSample(103, 1003L, new MultipartJointBinder.Vec3(7.6, 3.1, -4.5), 0.8, 0.4, 0.3),
                new MultipartJointBinder.PartSample(104, 1004L, new MultipartJointBinder.Vec3(12.4, 3.1, -4.5), 0.8, 0.4, 0.3)
        );

        var bound = MultipartJointBinder.bind(SKEL_GEN, 5.0, entityPos, yaw, parts, bindJoints).orElseThrow();
        assertTrue(bound.unmappedPartIds().isEmpty());
        assertEquals(HEAD, bound.bindings().get(101).jointId());
        assertEquals(TAIL, bound.bindings().get(102).jointId());
        assertEquals(WING_L, bound.bindings().get(103).jointId());
        assertEquals(WING_R, bound.bindings().get(104).jointId());

        var animJoints = List.of(
                MultipartJointBinder.JointPose.at(HEAD, 0.0, 1.5, -2.2),
                MultipartJointBinder.JointPose.at(CHEST, 0.0, 2.0, 0.0),
                MultipartJointBinder.JointPose.at(TAIL, 0.5, 1.0, 2.5),
                new MultipartJointBinder.JointPose(WING_L, new MultipartJointBinder.Vec3(-2.0, 3.0, 0.5), rotZ90()),
                MultipartJointBinder.JointPose.at(WING_R, 2.0, 3.0, 0.5)
        );
        var targets = MultipartJointBinder.computeFollowTargets(SKEL_GEN, bound, parts, animJoints, entityPos, yaw, 16.0).orElseThrow();
        assertEquals(4, targets.size());

        var headTarget = targets.stream().filter(t -> t.partEntityId() == 101).findFirst().orElseThrow();
        assertEquals(1.7, headTarget.worldCenter().y(), 1e-6);
        assertEquals(-7.4, headTarget.worldCenter().z(), 1e-6);

        var wingLTarget = targets.stream().filter(t -> t.partEntityId() == 103).findFirst().orElseThrow();
        assertEquals(7.9, wingLTarget.worldCenter().x(), 1e-6);
        assertEquals(2.6, wingLTarget.worldCenter().y(), 1e-6);
    }

    @Test
    void leavesAmbiguousDistantAndHintConflictingPartsUnmapped() {
        var entityPos = new MultipartJointBinder.Vec3(0.0, 0.0, 0.0);
        var bindJoints = List.of(
                MultipartJointBinder.JointPose.at(HEAD, 0.0, 2.0, 0.0),
                MultipartJointBinder.JointPose.at(CHEST, 0.0, 1.0, 0.0)
        );
        var parts = List.of(
                new MultipartJointBinder.PartSample(1, 1L, new MultipartJointBinder.Vec3(0.0, 1.5, 0.0), 0.2, 0.2, 0.2), // equidistant
                new MultipartJointBinder.PartSample(2, 2L, new MultipartJointBinder.Vec3(0.0, 2.0, 6.0), 0.3, 0.3, 0.3), // distant
                new MultipartJointBinder.PartSample(3, 3L, new MultipartJointBinder.Vec3(0.0, 2.1, -0.1), 0.3, 0.3, 0.3), // clear head
                new MultipartJointBinder.PartSample(4, 4L, new MultipartJointBinder.Vec3(0.0, 2.05, 0.0), 0.3, 0.3, 0.3)  // hint disagrees!
        );

        var bound = MultipartJointBinder.bind(
                SKEL_GEN, 2.2, entityPos, 180.0, parts, bindJoints, Map.of(4, CHEST)).orElseThrow();
        assertEquals(1, bound.bindings().size());
        assertEquals(HEAD, bound.bindings().get(3).jointId());
        assertTrue(bound.unmappedPartIds().contains(1));
        assertTrue(bound.unmappedPartIds().contains(2));
        assertTrue(bound.unmappedPartIds().contains(4));
    }

    @Test
    void supportsTinyAndHugeDimensionsWithoutHardcodedThresholds() {
        var origin = new MultipartJointBinder.Vec3(0.0, 0.0, 0.0);
        var tiny = MultipartJointBinder.bind(
                SKEL_GEN, 0.8, origin, 180.0,
                List.of(new MultipartJointBinder.PartSample(10, 10L, new MultipartJointBinder.Vec3(0.0, 0.75, -0.15), 0.15, 0.15, 0.15)),
                List.of(MultipartJointBinder.JointPose.at(HEAD, 0.0, 0.7, -0.1), MultipartJointBinder.JointPose.at(CHEST, 0.0, 0.3, 0.0))
        ).orElseThrow();
        assertEquals(HEAD, tiny.bindings().get(10).jointId());

        var huge = MultipartJointBinder.bind(
                SKEL_GEN, 8.0, origin, 180.0,
                List.of(new MultipartJointBinder.PartSample(20, 20L, new MultipartJointBinder.Vec3(0.0, 6.8, -1.8), 1.0, 1.0, 1.0)),
                List.of(MultipartJointBinder.JointPose.at(HEAD, 0.0, 6.0, -1.2), MultipartJointBinder.JointPose.at(CHEST, 0.0, 3.5, 0.0))
        ).orElseThrow();
        assertEquals(HEAD, huge.bindings().get(20).jointId());
    }

    @Test
    void rejectsSameEntityIdRegenerationAndSkeletonGenerationChange() {
        var origin = new MultipartJointBinder.Vec3(0.0, 0.0, 0.0);
        var joints = List.of(MultipartJointBinder.JointPose.at(HEAD, 0.0, 3.0, 0.0));
        var initialParts = List.of(new MultipartJointBinder.PartSample(10, 500L, new MultipartJointBinder.Vec3(0.0, 3.2, 0.0), 0.5, 0.5, 0.5));
        var bound = MultipartJointBinder.bind(SKEL_GEN, 4.0, origin, 180.0, initialParts, joints).orElseThrow();

        // Same Minecraft entityId=10, DIFFERENT instanceToken=501L -> must reject!
        var reusedIdParts = List.of(new MultipartJointBinder.PartSample(10, 501L, new MultipartJointBinder.Vec3(0.0, 3.2, 0.0), 0.5, 0.5, 0.5));
        assertEquals(Optional.empty(), MultipartJointBinder.computeFollowTargets(SKEL_GEN, bound, reusedIdParts, joints, origin, 180.0, 16.0));

        // Skeleton generation changed -> must reject!
        assertEquals(Optional.empty(), MultipartJointBinder.computeFollowTargets(SKEL_GEN + 1L, bound, initialParts, joints, origin, 180.0, 16.0));

        // Out-of-range / NaN pose -> must reject!
        var wildJoints = List.of(MultipartJointBinder.JointPose.at(HEAD, 0.0, 50.0, 0.0));
        assertEquals(Optional.empty(), MultipartJointBinder.computeFollowTargets(SKEL_GEN, bound, initialParts, wildJoints, origin, 180.0, 16.0));
        var nanJoints = List.of(MultipartJointBinder.JointPose.at(HEAD, Double.NaN, 3.0, 0.0));
        assertEquals(Optional.empty(), MultipartJointBinder.computeFollowTargets(SKEL_GEN, bound, initialParts, nanJoints, origin, 180.0, 16.0));
    }

    @Test
    void rejectsNonRigidTransformsAndDuplicateJointIds() {
        var origin = new MultipartJointBinder.Vec3(0.0, 0.0, 0.0);
        var parts = List.of(new MultipartJointBinder.PartSample(10, 100L, new MultipartJointBinder.Vec3(0.0, 3.2, 0.0), 0.5, 0.5, 0.5));
        var validJoints = List.of(MultipartJointBinder.JointPose.at(HEAD, 0.0, 3.0, 0.0));

        // Scaled matrix (2x)
        var scaled = List.of(new MultipartJointBinder.JointPose(HEAD, new MultipartJointBinder.Vec3(0, 3, 0),
                new double[]{2, 0, 0, 0, 2, 0, 0, 0, 2}));
        // Sheared matrix
        var sheared = List.of(new MultipartJointBinder.JointPose(HEAD, new MultipartJointBinder.Vec3(0, 3, 0),
                new double[]{1, 0.5, 0, 0, 1, 0, 0, 0, 1}));
        // Reflection matrix (det = -1)
        var reflected = List.of(new MultipartJointBinder.JointPose(HEAD, new MultipartJointBinder.Vec3(0, 3, 0),
                new double[]{-1, 0, 0, 0, 1, 0, 0, 0, 1}));
        // Degenerate matrix (all zeros)
        var degenerate = List.of(new MultipartJointBinder.JointPose(HEAD, new MultipartJointBinder.Vec3(0, 3, 0),
                new double[]{0, 0, 0, 0, 0, 0, 0, 0, 0}));
        // Duplicate joint IDs
        var dupJoints = List.of(
                MultipartJointBinder.JointPose.at(HEAD, 0.0, 3.0, 0.0),
                MultipartJointBinder.JointPose.at(HEAD, 0.0, 1.0, 0.0)
        );

        assertEquals(Optional.empty(), MultipartJointBinder.bind(SKEL_GEN, 4.0, origin, 180.0, parts, scaled));
        assertEquals(Optional.empty(), MultipartJointBinder.bind(SKEL_GEN, 4.0, origin, 180.0, parts, sheared));
        assertEquals(Optional.empty(), MultipartJointBinder.bind(SKEL_GEN, 4.0, origin, 180.0, parts, reflected));
        assertEquals(Optional.empty(), MultipartJointBinder.bind(SKEL_GEN, 4.0, origin, 180.0, parts, degenerate));
        assertEquals(Optional.empty(), MultipartJointBinder.bind(SKEL_GEN, 4.0, origin, 180.0, parts, dupJoints));

        var bound = MultipartJointBinder.bind(SKEL_GEN, 4.0, origin, 180.0, parts, validJoints).orElseThrow();
        assertEquals(Optional.empty(), MultipartJointBinder.computeFollowTargets(SKEL_GEN, bound, parts, scaled, origin, 180.0, 16.0));
        assertEquals(Optional.empty(), MultipartJointBinder.computeFollowTargets(SKEL_GEN, bound, parts, sheared, origin, 180.0, 16.0));
        assertEquals(Optional.empty(), MultipartJointBinder.computeFollowTargets(SKEL_GEN, bound, parts, reflected, origin, 180.0, 16.0));
        assertEquals(Optional.empty(), MultipartJointBinder.computeFollowTargets(SKEL_GEN, bound, parts, degenerate, origin, 180.0, 16.0));
        assertEquals(Optional.empty(), MultipartJointBinder.computeFollowTargets(SKEL_GEN, bound, parts, dupJoints, origin, 180.0, 16.0));
    }

    @Test
    void classifiesBindingEvidenceTiersForProductionGating() {
        var origin = new MultipartJointBinder.Vec3(0.0, 0.0, 0.0);
        var joints = List.of(
                MultipartJointBinder.JointPose.at(HEAD, 0.0, 3.0, 0.0),
                MultipartJointBinder.JointPose.at(CHEST, 0.0, 1.5, 0.0)
        );
        var clearPart = List.of(new MultipartJointBinder.PartSample(
                10, 100L, new MultipartJointBinder.Vec3(0.0, 3.2, 0.0), 0.5, 0.5, 0.5));

        // Mesh hint matches every part -> MESH_HINT_VERIFIED (production eligible)
        var meshBound = MultipartJointBinder.bind(
                SKEL_GEN, 4.0, origin, 180.0, clearPart, joints, Map.of(10, HEAD)).orElseThrow();
        assertEquals(MultipartJointBinder.BindingEvidence.MESH_HINT_VERIFIED, meshBound.evidence());
        assertTrue(meshBound.isProductionFollowEligible());

        // No hints, strictly within baseReach & body envelope, non-degenerate, zero unmapped -> STRICT_GEOMETRY_PROXIMITY
        // (strict geometric proximity/containment only, NOT semantic or mesh-ownership proof)
        var geomBound = MultipartJointBinder.bind(
                SKEL_GEN, 4.0, origin, 180.0, clearPart, joints, Map.of()).orElseThrow();
        assertEquals(MultipartJointBinder.BindingEvidence.STRICT_GEOMETRY_PROXIMITY, geomBound.evidence());
        assertTrue(geomBound.isProductionFollowEligible());

        // Degenerate zero-thickness part -> downgraded to PROXIMITY_ONLY_DIAGNOSTIC (NOT production eligible)
        var flatPart = List.of(new MultipartJointBinder.PartSample(
                10, 100L, new MultipartJointBinder.Vec3(0.0, 3.2, 0.0), 0.5, 0.0, 0.5));
        var flatBound = MultipartJointBinder.bind(
                SKEL_GEN, 4.0, origin, 180.0, flatPart, joints, Map.of()).orElseThrow();
        assertEquals(MultipartJointBinder.BindingEvidence.PROXIMITY_ONLY_DIAGNOSTIC, flatBound.evidence());
        assertFalse(flatBound.isProductionFollowEligible());

        // Distant part leaving unmapped -> PROXIMITY_ONLY_DIAGNOSTIC (NOT production eligible)
        var mixedParts = List.of(
                new MultipartJointBinder.PartSample(10, 100L, new MultipartJointBinder.Vec3(0.0, 3.2, 0.0), 0.5, 0.5, 0.5),
                new MultipartJointBinder.PartSample(11, 101L, new MultipartJointBinder.Vec3(0.0, 12.0, 0.0), 0.5, 0.5, 0.5)
        );
        var mixedBound = MultipartJointBinder.bind(
                SKEL_GEN, 4.0, origin, 180.0, mixedParts, joints, Map.of()).orElseThrow();
        assertEquals(MultipartJointBinder.BindingEvidence.PROXIMITY_ONLY_DIAGNOSTIC, mixedBound.evidence());
        assertFalse(mixedBound.isProductionFollowEligible());
    }
}
