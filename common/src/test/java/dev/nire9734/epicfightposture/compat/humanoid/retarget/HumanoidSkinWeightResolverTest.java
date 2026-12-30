package dev.nire9734.epicfightposture.compat.humanoid.retarget;

import dev.nire9734.epicfightposture.compat.humanoid.rig.HumanoidSemanticAnalysis;
import dev.nire9734.epicfightposture.compat.humanoid.rig.SemanticJointCandidate;
import dev.nire9734.epicfightposture.compat.humanoid.rig.SourceNodeSnapshot;
import dev.nire9734.epicfightposture.compat.humanoid.rig.SourceRigSnapshot;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.BodyBounds;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.HumanoidJoint;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.HumanoidSkeletonDescriptor;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.HumanoidTopology;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.JointDescriptor;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.JointOrigin;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.RigQuality;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.RigidTransform;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonKey;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonQuat;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonVec3;
import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HumanoidSkinWeightResolverTest {
    private static final float EPSILON = 1.0E-6F;

    @Test
    void centeredBendPreservesPreviousEightPercentTransition() {
        float width = HumanoidSkinWeightResolver.transitionHalfWidth(
                new SkeletonVec3(0.0F, 0.0F, 0.0F),
                new SkeletonVec3(0.0F, 1.0F, 0.0F),
                new SkeletonVec3(0.0F, 2.0F, 0.0F)
        );
        assertEquals(0.08F, width, EPSILON);
    }

    @Test
    void transitionWidthIsScaleInvariant() {
        float normal = HumanoidSkinWeightResolver.transitionHalfWidth(
                new SkeletonVec3(0.0F, 0.0F, 0.0F),
                new SkeletonVec3(0.0F, 1.0F, 0.0F),
                new SkeletonVec3(0.0F, 2.0F, 0.0F)
        );
        float large = HumanoidSkinWeightResolver.transitionHalfWidth(
                new SkeletonVec3(0.0F, 0.0F, 0.0F),
                new SkeletonVec3(0.0F, 10.0F, 0.0F),
                new SkeletonVec3(0.0F, 20.0F, 0.0F)
        );
        assertEquals(normal, large, EPSILON);
    }

    @Test
    void unevenLimbSegmentsUseNarrowerTransition() {
        float centered = HumanoidSkinWeightResolver.transitionHalfWidth(
                new SkeletonVec3(0.0F, 0.0F, 0.0F),
                new SkeletonVec3(0.0F, 1.0F, 0.0F),
                new SkeletonVec3(0.0F, 2.0F, 0.0F)
        );
        float uneven = HumanoidSkinWeightResolver.transitionHalfWidth(
                new SkeletonVec3(0.0F, 0.0F, 0.0F),
                new SkeletonVec3(0.0F, 1.0F, 0.0F),
                new SkeletonVec3(0.0F, 4.0F, 0.0F)
        );
        assertTrue(uneven < centered);
        assertEquals(0.04F, uneven, EPSILON);
    }

    @Test
    void singleSourceTorsoSplitsAcrossInferredSpine() {
        SkeletonVec3 root = new SkeletonVec3(0.0F, 0.0F, 0.0F);
        SkeletonVec3 spine = new SkeletonVec3(0.0F, 1.0F, 0.0F);
        SkeletonVec3 chest = new SkeletonVec3(0.0F, 2.0F, 0.0F);

        assertEquals(0.0F, HumanoidSkinWeightResolver.distalBlendWeight(
                new SkeletonVec3(0.0F, 0.5F, 0.0F), root, spine, chest), EPSILON);
        assertEquals(0.5F, HumanoidSkinWeightResolver.distalBlendWeight(
                spine, root, spine, chest), EPSILON);
        assertEquals(1.0F, HumanoidSkinWeightResolver.distalBlendWeight(
                new SkeletonVec3(0.0F, 1.5F, 0.0F), root, spine, chest), EPSILON);
    }

    @Test
    void torsoSplitIsScaleInvariant() {
        float normal = HumanoidSkinWeightResolver.distalBlendWeight(
                new SkeletonVec3(0.0F, 1.04F, 0.0F),
                new SkeletonVec3(0.0F, 0.0F, 0.0F),
                new SkeletonVec3(0.0F, 1.0F, 0.0F),
                new SkeletonVec3(0.0F, 2.0F, 0.0F)
        );
        float large = HumanoidSkinWeightResolver.distalBlendWeight(
                new SkeletonVec3(0.0F, 10.4F, 0.0F),
                new SkeletonVec3(0.0F, 0.0F, 0.0F),
                new SkeletonVec3(0.0F, 10.0F, 0.0F),
                new SkeletonVec3(0.0F, 20.0F, 0.0F)
        );
        assertEquals(normal, large, EPSILON);
    }

    @Test
    void torsoWeightsBlendTorsoAndChestNotRoot() {
        HumanoidSkeletonDescriptor desc = torsoDescriptor(0.0F, 0.0F);
        var low = HumanoidSkinWeightResolver.torsoWeights(desc, new SkeletonVec3(0.0F, 0.5F, 0.0F));
        var mid = HumanoidSkinWeightResolver.torsoWeights(desc, new SkeletonVec3(0.0F, 1.0F, 0.0F));
        var high = HumanoidSkinWeightResolver.torsoWeights(desc, new SkeletonVec3(0.0F, 1.5F, 0.0F));

        assertEquals(1, low.count());
        assertEquals(HumanoidSkinWeightResolver.TORSO, low.firstJoint());
        assertEquals(2, mid.count());
        assertEquals(HumanoidSkinWeightResolver.TORSO, mid.firstJoint());
        assertEquals(HumanoidSkinWeightResolver.CHEST, mid.secondJoint());
        assertEquals(1, high.count());
        assertEquals(HumanoidSkinWeightResolver.CHEST, high.firstJoint());
        assertEquals(HumanoidSkinWeightResolver.TORSO, HumanoidSkinWeightResolver.deformationJointId(HumanoidJoint.ROOT));
    }

    @Test
    void unownedPelvisAndProtrudingTailStayRigidOnTorsoNotRootOrChest() {
        // Mirrors a leaned-forward/back humanoid whose pelvis is an ancestor of
        // CHEST (body) and owns a horizontal tail chain protruding along +Z.
        // Without semantic owner inheritance, these nodes must follow EF Torso (7)
        // as one rigid lower-torso unit rather than Root (0) or splitting onto Chest (8).
        SkeletonVec3 rootPos = new SkeletonVec3(0.0F, 1.09F, 0.0F);
        SkeletonVec3 chestPos = new SkeletonVec3(-0.07F, 2.27F, 0.33F);
        Map<String, SourceNodeSnapshot> nodes = new LinkedHashMap<>();
        nodes.put("r0", node("r0", null, new SkeletonVec3(0.0F, 1.5F, 0.0F)));
        nodes.put("r0/pelvis", node("r0/pelvis", "r0", new SkeletonVec3(0.0F, 1.31F, -0.06F)));
        nodes.put("r0/pelvis/lower_body", node("r0/pelvis/lower_body", "r0/pelvis", new SkeletonVec3(-0.02F, 1.41F, 0.49F)));
        nodes.put("r0/pelvis/lower_body/body", node("r0/pelvis/lower_body/body", "r0/pelvis/lower_body", chestPos));
        nodes.put("r0/pelvis/tail1", node("r0/pelvis/tail1", "r0/pelvis", new SkeletonVec3(-0.09F, 1.44F, 0.63F)));
        nodes.put("r0/pelvis/tail1/tail2", node("r0/pelvis/tail1/tail2", "r0/pelvis/tail1", new SkeletonVec3(-0.23F, 1.34F, 1.23F)));
        SourceRigSnapshot snapshot = new SourceRigSnapshot(
                new SkeletonKey("test:tailed", "tailed"),
                nodes,
                new BodyBounds(new SkeletonVec3(-1.0F, 0.0F, -1.0F), new SkeletonVec3(1.0F, 4.0F, 2.0F)),
                false
        );
        EnumMap<HumanoidJoint, SemanticJointCandidate> cands = new EnumMap<>(HumanoidJoint.class);
        cands.put(HumanoidJoint.CHEST, new SemanticJointCandidate(
                HumanoidJoint.CHEST, chestPos, Optional.of("r0/pelvis/lower_body/body"), JointOrigin.SOURCE, 1.0F));
        HumanoidSkinWeightResolver resolver = new HumanoidSkinWeightResolver(
                snapshot, new HumanoidSemanticAnalysis(cands), torsoDescriptor(rootPos.y(), chestPos.z()));

        for (String id : new String[]{"r0/pelvis", "r0/pelvis/lower_body", "r0/pelvis/tail1", "r0/pelvis/tail1/tail2"}) {
            var w = resolver.weights(id, new SkeletonVec3(-0.21F, 1.40F, 1.54F));
            assertEquals(1, w.count(), id);
            assertEquals(HumanoidSkinWeightResolver.TORSO, w.firstJoint(), id);
        }
        var upperBody = resolver.weights("r0/pelvis/lower_body/body", new SkeletonVec3(-0.07F, 2.73F, -0.43F));
        assertEquals(HumanoidSkinWeightResolver.CHEST, upperBody.firstJoint());
    }

    private static SourceNodeSnapshot node(String id, String parent, SkeletonVec3 pos) {
        return new SourceNodeSnapshot(id, id, Optional.ofNullable(parent),
                new RigidTransform(pos, SkeletonQuat.IDENTITY), Optional.empty(), true);
    }

    private static HumanoidSkeletonDescriptor torsoDescriptor(float rootY, float chestZ) {
        EnumMap<HumanoidJoint, JointDescriptor> joints = new EnumMap<>(HumanoidJoint.class);
        float chestY = rootY + (rootY == 0.0F ? 2.0F : 1.18F);
        float spineY = 0.5F * (rootY + chestY);
        put(joints, HumanoidJoint.ROOT, 0.0F, rootY, 0.0F);
        put(joints, HumanoidJoint.SPINE, 0.0F, spineY, 0.5F * chestZ);
        put(joints, HumanoidJoint.CHEST, 0.0F, chestY, chestZ);
        put(joints, HumanoidJoint.NECK, 0.0F, chestY + 0.4F, chestZ);
        put(joints, HumanoidJoint.HEAD, 0.0F, chestY + 0.8F, chestZ);
        put(joints, HumanoidJoint.SHOULDER_RIGHT, 0.5F, chestY, chestZ);
        put(joints, HumanoidJoint.ELBOW_RIGHT, 0.5F, chestY - 0.5F, chestZ);
        put(joints, HumanoidJoint.WRIST_RIGHT, 0.5F, chestY - 1.0F, chestZ);
        put(joints, HumanoidJoint.SHOULDER_LEFT, -0.5F, chestY, chestZ);
        put(joints, HumanoidJoint.ELBOW_LEFT, -0.5F, chestY - 0.5F, chestZ);
        put(joints, HumanoidJoint.WRIST_LEFT, -0.5F, chestY - 1.0F, chestZ);
        put(joints, HumanoidJoint.HIP_RIGHT, 0.2F, rootY, 0.0F);
        put(joints, HumanoidJoint.KNEE_RIGHT, 0.2F, rootY - 0.5F, 0.0F);
        put(joints, HumanoidJoint.ANKLE_RIGHT, 0.2F, rootY - 1.0F, 0.0F);
        put(joints, HumanoidJoint.HIP_LEFT, -0.2F, rootY, 0.0F);
        put(joints, HumanoidJoint.KNEE_LEFT, -0.2F, rootY - 0.5F, 0.0F);
        put(joints, HumanoidJoint.ANKLE_LEFT, -0.2F, rootY - 1.0F, 0.0F);
        assertEquals(HumanoidTopology.REQUIRED.size(), joints.size());
        return new HumanoidSkeletonDescriptor(
                new SkeletonKey("test:torso", "torso"),
                joints,
                new BodyBounds(new SkeletonVec3(-1.0F, -1.0F, -1.0F), new SkeletonVec3(1.0F, 4.0F, 2.0F)),
                new RigQuality(1.0F, joints.size(), 0, 0, false, false)
        );
    }

    private static void put(EnumMap<HumanoidJoint, JointDescriptor> joints, HumanoidJoint j, float x, float y, float z) {
        joints.put(j, new JointDescriptor(j, new SkeletonVec3(x, y, z), JointOrigin.SOURCE, 1.0F));
    }
}
