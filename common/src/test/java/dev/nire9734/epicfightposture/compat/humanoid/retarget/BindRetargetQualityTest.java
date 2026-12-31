package dev.nire9734.epicfightposture.compat.humanoid.retarget;

import dev.nire9734.epicfightposture.compat.humanoid.retarget.RigQualityContracts.BindRig;
import dev.nire9734.epicfightposture.compat.humanoid.retarget.RigQualityContracts.RetargetOptions;
import dev.nire9734.epicfightposture.compat.humanoid.retarget.RigQualityContracts.RetargetPose;
import dev.nire9734.epicfightposture.compat.humanoid.retarget.RigQualityContracts.RootTransferMode;
import dev.nire9734.epicfightposture.compat.humanoid.rig.HumanoidSemanticAnalysis;
import dev.nire9734.epicfightposture.compat.humanoid.rig.HumanoidSkeletonResolver;
import dev.nire9734.epicfightposture.compat.humanoid.rig.SemanticJointCandidate;
import dev.nire9734.epicfightposture.compat.humanoid.rig.SourceNodeSnapshot;
import dev.nire9734.epicfightposture.compat.humanoid.rig.SourceRigSnapshot;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.BodyBounds;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.HumanoidJoint;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.HumanoidSkeletonDescriptor;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.JointOrigin;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.RigidTransform;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonKey;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonQuat;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonVec3;
import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class BindRetargetQualityTest {
    private static final double EPS = 1.0E-11;

    private static BindRig simpleRig(String id, double rootY, double chestOffY, double armOffX, boolean withWing) {
        if (!withWing) {
            return BindRig.fromLocal(
                    id,
                    List.of("Root", "Torso", "Chest", "Arm_R"),
                    new int[]{-1, 0, 1, 2},
                    List.of(
                            AffineMat3x4.translation(0, rootY, 0),
                            AffineMat3x4.translation(0, chestOffY * 0.5, 0),
                            AffineMat3x4.translation(0, chestOffY * 0.5, 0),
                            AffineMat3x4.translation(armOffX, 0.2, 0)
                    ),
                    0
            );
        }
        return BindRig.fromLocal(
                id,
                List.of("Root", "Torso", "Chest", "Arm_R", "Wing_Aux"),
                new int[]{-1, 0, 1, 2, 2},
                List.of(
                        AffineMat3x4.translation(0, rootY, 0),
                        AffineMat3x4.translation(0, chestOffY * 0.5, 0),
                        AffineMat3x4.translation(0, chestOffY * 0.5, 0),
                        AffineMat3x4.translation(armOffX, 0.2, 0),
                        AffineMat3x4.translation(-0.4, 0.1, 0.3)
                ),
                0
        );
    }

    private static AffineMat3x4 rotY(double rad, double tx, double ty, double tz) {
        double c = Math.cos(rad), s = Math.sin(rad);
        return new AffineMat3x4(
                c, 0, s, tx,
                0, 1, 0, ty,
                -s, 0, c, tz
        );
    }

    private static AffineMat3x4 rotX(double rad) {
        double c = Math.cos(rad), s = Math.sin(rad);
        return new AffineMat3x4(
                1, 0, 0, 0,
                0, c, -s, 0,
                0, s, c, 0
        );
    }

    @Test
    void identityRetargetMatchesSourcePoseExactly() {
        BindRig src = simpleRig("biped", 0.76, 0.35, 0.38, false);
        AffineMat3x4 p0 = rotY(0.45, 0.12, 0.72, -0.08);
        AffineMat3x4 p1 = p0.multiply(rotX(0.30).withTranslation(0.0, 0.19, 0.02));
        AffineMat3x4 p2 = p1.multiply(rotX(-0.25).withTranslation(0.01, 0.175, 0.0));
        AffineMat3x4 p3 = p2.multiply(rotX(0.80).withTranslation(0.38, 0.22, -0.03));
        List<AffineMat3x4> srcPose = List.of(p0, p1, p2, p3);

        RetargetPose out = PoseRetargeting.REFERENCE_FIT.retarget(
                src, srcPose, src, RetargetOptions.IDENTITY_VISUAL);

        for (int i = 0; i < src.jointCount(); i++) {
            assertEquals(0.0, out.modelTransforms().get(i).linearFrobeniusDistance(srcPose.get(i)), EPS);
            assertEquals(srcPose.get(i).tx(), out.modelTransforms().get(i).tx(), EPS);
            assertEquals(srcPose.get(i).ty(), out.modelTransforms().get(i).ty(), EPS);
            assertEquals(srcPose.get(i).tz(), out.modelTransforms().get(i).tz(), EPS);
        }
        assertTrue(out.maxPolarDistortion() < 1.0E-12);
    }

    @Test
    void bindPoseIsPreservedAcrossDifferentProportions() {
        BindRig src = simpleRig("biped", 0.76, 0.35, 0.38, false);
        BindRig tgt = simpleRig("giant", 1.80, 0.75, 2.10, true);
        double ratio = PoseRetargeting.rootHeightRatio(src, tgt);
        RetargetOptions opts = RetargetOptions.uniformScale(RootTransferMode.ROTATION_AND_VISUAL_OFFSET, ratio);

        RetargetPose out = PoseRetargeting.REFERENCE_FIT.retarget(src, src.bindModel(), tgt, opts);
        for (int i = 0; i < tgt.jointCount(); i++) {
            assertEquals(0.0, out.modelTransforms().get(i).linearFrobeniusDistance(tgt.bindModel().get(i)), EPS);
            assertEquals(tgt.bindModel().get(i).tx(), out.modelTransforms().get(i).tx(), EPS);
            assertEquals(tgt.bindModel().get(i).ty(), out.modelTransforms().get(i).ty(), EPS);
            assertEquals(tgt.bindModel().get(i).tz(), out.modelTransforms().get(i).tz(), EPS);
            assertEquals(0.0, out.skinMatrices().get(i).linearFrobeniusDistance(AffineMat3x4.IDENTITY), EPS);
        }
        assertEquals(1, out.preservedAuxiliaryJoints());
        assertEquals(0.0, out.rootTranslationDelta(), EPS);
    }

    @Test
    void referenceFitStripsScaleAndShearAndRejectsReflection() {
        BindRig src = simpleRig("biped", 0.76, 0.35, 0.38, false);
        BindRig tgt = simpleRig("target", 1.52, 0.70, 0.90, false);

        // Mild isotropic scale + tiny shear in motion delta.
        AffineMat3x4 nonRigid = new AffineMat3x4(
                1.04, 0.02, 0, 0.1,
                0, 1.03, 0, 0.76,
                0, 0, 0.99, 0
        );
        List<AffineMat3x4> srcPose = List.of(
                nonRigid,
                nonRigid.multiply(src.bindLocal().get(1)),
                nonRigid.multiply(src.bindLocal().get(1)).multiply(src.bindLocal().get(2)),
                nonRigid.multiply(src.bindLocal().get(1)).multiply(src.bindLocal().get(2)).multiply(src.bindLocal().get(3))
        );
        RetargetPose out = PoseRetargeting.REFERENCE_FIT.retarget(
                src, srcPose, tgt, RetargetOptions.DEFAULT_SAFE);
        assertEquals(1.0, out.modelTransforms().get(0).determinant3x3(), 1.0E-12);
        assertTrue(out.maxPolarDistortion() > 0.001);
        assertEquals(0.0, out.rootTranslationDelta(), EPS);

        // Reflected matrix must fail closed.
        AffineMat3x4 reflected = new AffineMat3x4(
                -1, 0, 0, 0,
                0, 1, 0, 0.76,
                0, 0, 1, 0
        );
        List<AffineMat3x4> badPose = List.of(
                reflected, src.bindModel().get(1), src.bindModel().get(2), src.bindModel().get(3));
        assertThrows(IllegalArgumentException.class, () ->
                PoseRetargeting.REFERENCE_FIT.retarget(src, badPose, tgt, RetargetOptions.DEFAULT_SAFE));
    }

    @Test
    void rootVisualOffsetIsUnscaledWhileChildLocalDeltaIsProportionallyScaled() {
        BindRig src = simpleRig("biped", 1.0, 0.4, 0.4, false);
        BindRig tgt = simpleRig("tall", 2.0, 0.8, 0.8, false);
        double ratio = PoseRetargeting.rootHeightRatio(src, tgt);
        assertEquals(2.0, ratio, EPS);

        AffineMat3x4 p0 = AffineMat3x4.translation(0.0, 1.15, 0.25); // visual delta = (0, +0.15, +0.25)
        AffineMat3x4 p1 = p0.multiply(AffineMat3x4.translation(0.0, 0.25, 0.0)); // child local delta = +0.05
        AffineMat3x4 p2 = p1.multiply(src.bindLocal().get(2));
        AffineMat3x4 p3 = p2.multiply(src.bindLocal().get(3));
        List<AffineMat3x4> srcPose = List.of(p0, p1, p2, p3);

        RetargetPose out = PoseRetargeting.REFERENCE_FIT.retarget(
                src, srcPose, tgt,
                RetargetOptions.uniformScale(RootTransferMode.ROTATION_AND_VISUAL_OFFSET, ratio));

        // Root delta is UNSCALED (+0.15, +0.25), not doubled.
        assertEquals(2.15, out.modelTransforms().get(0).ty(), EPS);
        assertEquals(0.25, out.modelTransforms().get(0).tz(), EPS);
        // Non-root child local delta IS scaled by 2.0 (+0.05 * 2 = +0.10 -> 0.4 + 0.1 = 0.5).
        assertEquals(2.15 + 0.50, out.modelTransforms().get(1).ty(), EPS);
    }

    @Test
    void invertedTorsoAxisRecoveryFixesMaledictusProportionsWithoutTouchingHealthyControls() {
        EnumMap<HumanoidJoint, SkeletonVec3> maledictus = new EnumMap<>(HumanoidJoint.class);
        maledictus.put(HumanoidJoint.ROOT, new SkeletonVec3(0.0F, 1.438F, -0.188F));
        maledictus.put(HumanoidJoint.SPINE, new SkeletonVec3(0.0F, 1.356F, -0.075F));
        maledictus.put(HumanoidJoint.CHEST, new SkeletonVec3(0.0F, 1.275F, 0.038F));
        maledictus.put(HumanoidJoint.HEAD, new SkeletonVec3(0.0F, 2.312F, -0.212F));
        maledictus.put(HumanoidJoint.SHOULDER_RIGHT, new SkeletonVec3(0.419F, 2.275F, -0.030F));
        maledictus.put(HumanoidJoint.SHOULDER_LEFT, new SkeletonVec3(-0.419F, 2.275F, -0.092F));

        HumanoidBindRefiner.TorsoCorrection corr = HumanoidBindRefiner.correctInvertedTorsoAxis(maledictus);
        assertTrue(corr.corrected());
        assertTrue(corr.originalRise() < 0.0F);
        assertTrue(corr.correctedRise() > 0.4F);
        assertTrue(corr.positions().get(HumanoidJoint.CHEST).y() > corr.positions().get(HumanoidJoint.ROOT).y());
        assertTrue(corr.positions().get(HumanoidJoint.SPINE).y() > corr.positions().get(HumanoidJoint.ROOT).y());
        assertTrue(corr.positions().get(HumanoidJoint.CHEST).y() < corr.positions().get(HumanoidJoint.HEAD).y());

        // Safe torso weights keep upper torso (y=3.5) on CHEST(8) and lower (y=0.5) on TORSO(7) even on inverted input.
        var upper = HumanoidBindRefiner.safeTorsoWeights(
                new SkeletonVec3(0, 3.5F, 0),
                maledictus.get(HumanoidJoint.ROOT),
                maledictus.get(HumanoidJoint.SPINE),
                maledictus.get(HumanoidJoint.CHEST));
        var lower = HumanoidBindRefiner.safeTorsoWeights(
                new SkeletonVec3(0, 0.5F, 0),
                maledictus.get(HumanoidJoint.ROOT),
                maledictus.get(HumanoidJoint.SPINE),
                maledictus.get(HumanoidJoint.CHEST));
        assertEquals(HumanoidSkinWeightResolver.CHEST, upper.firstJoint());
        assertEquals(1.0F, upper.firstWeight(), 1.0E-6F);
        assertEquals(HumanoidSkinWeightResolver.TORSO, lower.firstJoint());
        assertEquals(1.0F, lower.firstWeight(), 1.0E-6F);

        // Healthy control (Coral Golem): untouched.
        EnumMap<HumanoidJoint, SkeletonVec3> control = new EnumMap<>(HumanoidJoint.class);
        control.put(HumanoidJoint.ROOT, new SkeletonVec3(0.0F, 0.500F, 0.0F));
        control.put(HumanoidJoint.SPINE, new SkeletonVec3(0.0F, 0.653F, -0.004F));
        control.put(HumanoidJoint.CHEST, new SkeletonVec3(0.0F, 0.806F, -0.007F));
        control.put(HumanoidJoint.HEAD, new SkeletonVec3(0.031F, 0.937F, -0.795F));
        control.put(HumanoidJoint.SHOULDER_RIGHT, new SkeletonVec3(0.562F, 0.991F, -0.685F));
        control.put(HumanoidJoint.SHOULDER_LEFT, new SkeletonVec3(-0.562F, 0.991F, -0.685F));
        assertFalse(HumanoidBindRefiner.correctInvertedTorsoAxis(control).corrected());
    }

    @Test
    void horizontalNonLegBranchDetectionReroutesIgnisThighplatesOnly() {
        // Ignis thighplate branch: almost purely horizontal (+Z).
        assertTrue(HumanoidBindRefiner.isHorizontalNonLegBranch(
                new SkeletonVec3(0.356F, 1.356F, 0.0F),
                new SkeletonVec3(0.386F, 1.366F, 0.438F)));
        // Real vertical legs (Maledictus / Coral Golem).
        assertFalse(HumanoidBindRefiner.isHorizontalNonLegBranch(
                new SkeletonVec3(0.125F, 1.438F, -0.188F),
                new SkeletonVec3(0.161F, 0.194F, -0.096F)));
        assertFalse(HumanoidBindRefiner.isHorizontalNonLegBranch(
                new SkeletonVec3(0.375F, 0.500F, 0.0F),
                new SkeletonVec3(0.375F, 0.0F, 0.0F)));

        var thigh = HumanoidSkinWeightResolver.SkinWeights.rigid(HumanoidSkinWeightResolver.THIGH_RIGHT);
        var rerouted = HumanoidBindRefiner.rerouteHorizontalNonLeg(thigh, true, true);
        assertEquals(HumanoidSkinWeightResolver.TORSO, rerouted.firstJoint());
        assertEquals(HumanoidSkinWeightResolver.THIGH_RIGHT,
                HumanoidBindRefiner.rerouteHorizontalNonLeg(thigh, false, false).firstJoint());
    }

    @Test
    void productionResolverRecoversInvertedTorsoAndWeightsRerouteHorizontalNonLegs() {
        // Synthetic Maledictus-like inverted torso: CHEST.y=1.275 < ROOT.y=1.438, HEAD/shoulders above ROOT.
        SkeletonKey key = new SkeletonKey("test:inverted_torso", "SyntheticModel");
        Map<String, SourceNodeSnapshot> nodes = new LinkedHashMap<>();
        String[] ids = {"root", "torso", "chest", "head", "arm_r", "arm_l", "leg_r", "leg_l"};
        for (String id : ids) {
            nodes.put(id, new SourceNodeSnapshot(
                    id, id, id.equals("root") ? null : "root",
                    new RigidTransform(SkeletonVec3.ZERO, SkeletonQuat.IDENTITY),
                    null, true));
        }
        SourceRigSnapshot snap = new SourceRigSnapshot(
                key, nodes, new BodyBounds(new SkeletonVec3(-0.6F, 0F, -0.4F), new SkeletonVec3(0.6F, 2.5F, 0.4F)), false);

        EnumMap<HumanoidJoint, SemanticJointCandidate> cands = new EnumMap<>(HumanoidJoint.class);
        cands.put(HumanoidJoint.ROOT, new SemanticJointCandidate(HumanoidJoint.ROOT, new SkeletonVec3(0F, 1.438F, -0.188F), Optional.of("root"), JointOrigin.SOURCE, 1F));
        cands.put(HumanoidJoint.SPINE, new SemanticJointCandidate(HumanoidJoint.SPINE, new SkeletonVec3(0F, 1.356F, -0.075F), Optional.of("torso"), JointOrigin.SOURCE, 1F));
        cands.put(HumanoidJoint.CHEST, new SemanticJointCandidate(HumanoidJoint.CHEST, new SkeletonVec3(0F, 1.275F, 0.038F), Optional.of("chest"), JointOrigin.SOURCE, 1F));
        cands.put(HumanoidJoint.HEAD, new SemanticJointCandidate(HumanoidJoint.HEAD, new SkeletonVec3(0F, 2.312F, -0.212F), Optional.of("head"), JointOrigin.SOURCE, 1F));
        cands.put(HumanoidJoint.SHOULDER_RIGHT, new SemanticJointCandidate(HumanoidJoint.SHOULDER_RIGHT, new SkeletonVec3(0.419F, 2.275F, -0.03F), Optional.of("arm_r"), JointOrigin.SOURCE, 1F));
        cands.put(HumanoidJoint.WRIST_RIGHT, SemanticJointCandidate.virtual(HumanoidJoint.WRIST_RIGHT, new SkeletonVec3(0.419F, 1.4F, -0.03F), 0.9F));
        cands.put(HumanoidJoint.SHOULDER_LEFT, new SemanticJointCandidate(HumanoidJoint.SHOULDER_LEFT, new SkeletonVec3(-0.419F, 2.275F, -0.092F), Optional.of("arm_l"), JointOrigin.SOURCE, 1F));
        cands.put(HumanoidJoint.WRIST_LEFT, SemanticJointCandidate.virtual(HumanoidJoint.WRIST_LEFT, new SkeletonVec3(-0.419F, 1.4F, -0.092F), 0.9F));
        cands.put(HumanoidJoint.HIP_RIGHT, new SemanticJointCandidate(HumanoidJoint.HIP_RIGHT, new SkeletonVec3(0.15F, 1.4F, 0F), Optional.of("leg_r"), JointOrigin.SOURCE, 1F));
        cands.put(HumanoidJoint.ANKLE_RIGHT, SemanticJointCandidate.virtual(HumanoidJoint.ANKLE_RIGHT, new SkeletonVec3(0.15F, 0.1F, 0F), 0.9F));
        cands.put(HumanoidJoint.HIP_LEFT, new SemanticJointCandidate(HumanoidJoint.HIP_LEFT, new SkeletonVec3(-0.15F, 1.4F, 0F), Optional.of("leg_l"), JointOrigin.SOURCE, 1F));
        cands.put(HumanoidJoint.ANKLE_LEFT, SemanticJointCandidate.virtual(HumanoidJoint.ANKLE_LEFT, new SkeletonVec3(-0.15F, 0.1F, 0F), 0.9F));

        HumanoidSkeletonDescriptor resolved = HumanoidSkeletonResolver.resolve(snap, new HumanoidSemanticAnalysis(cands));
        assertTrue(resolved.bindModelPosition(HumanoidJoint.CHEST).y() > resolved.bindModelPosition(HumanoidJoint.ROOT).y());
        assertTrue(resolved.bindModelPosition(HumanoidJoint.SPINE).y() > resolved.bindModelPosition(HumanoidJoint.ROOT).y());
        assertTrue(resolved.bindModelPosition(HumanoidJoint.CHEST).y() < resolved.bindModelPosition(HumanoidJoint.HEAD).y());
        // Vertical legs are NOT rerouted to TORSO.
        HumanoidSkinWeightResolver normalWeights = new HumanoidSkinWeightResolver(snap, new HumanoidSemanticAnalysis(cands), resolved);
        assertEquals(HumanoidSkinWeightResolver.THIGH_RIGHT,
                normalWeights.weights("leg_r", new SkeletonVec3(0.15F, 1.2F, 0F)).firstJoint());

        // Synthetic Ignis-like horizontal non-leg branches: hip->ankle runs along +Z, not downward.
        cands.put(HumanoidJoint.CHEST, new SemanticJointCandidate(HumanoidJoint.CHEST, new SkeletonVec3(0F, 1.9F, 0F), Optional.of("chest"), JointOrigin.SOURCE, 1F));
        cands.put(HumanoidJoint.SPINE, new SemanticJointCandidate(HumanoidJoint.SPINE, new SkeletonVec3(0F, 1.65F, 0F), Optional.of("torso"), JointOrigin.SOURCE, 1F));
        cands.put(HumanoidJoint.HIP_RIGHT, new SemanticJointCandidate(HumanoidJoint.HIP_RIGHT, new SkeletonVec3(0.35F, 1.35F, 0F), Optional.of("leg_r"), JointOrigin.SOURCE, 1F));
        cands.put(HumanoidJoint.ANKLE_RIGHT, SemanticJointCandidate.virtual(HumanoidJoint.ANKLE_RIGHT, new SkeletonVec3(0.38F, 1.36F, 0.44F), 0.9F));
        cands.put(HumanoidJoint.HIP_LEFT, new SemanticJointCandidate(HumanoidJoint.HIP_LEFT, new SkeletonVec3(-0.35F, 1.35F, 0F), Optional.of("leg_l"), JointOrigin.SOURCE, 1F));
        cands.put(HumanoidJoint.ANKLE_LEFT, SemanticJointCandidate.virtual(HumanoidJoint.ANKLE_LEFT, new SkeletonVec3(-0.38F, 1.36F, 0.44F), 0.9F));
        HumanoidSemanticAnalysis horizAnalysis = new HumanoidSemanticAnalysis(cands);
        HumanoidSkeletonDescriptor horizDesc = HumanoidSkeletonResolver.resolve(snap, horizAnalysis);
        HumanoidSkinWeightResolver horizWeights = new HumanoidSkinWeightResolver(snap, horizAnalysis, horizDesc);
        assertEquals(HumanoidSkinWeightResolver.TORSO,
                horizWeights.weights("leg_r", new SkeletonVec3(0.35F, 1.35F, 0.1F)).firstJoint());
        assertEquals(HumanoidSkinWeightResolver.TORSO,
                horizWeights.weights("leg_l", new SkeletonVec3(-0.35F, 1.35F, 0.1F)).firstJoint());
    }

    @Test
    void nonIdentityBindAlignPreservesBindPoseExactly_Q03() {
        BindRig src = simpleRig("biped", 0.76, 0.35, 0.38, false);
        BindRig tgt = simpleRig("target", 1.50, 0.70, 0.90, false);
        RetargetOptions opts = new RetargetOptions(
                RootTransferMode.ROTATION_ONLY, 1.0, 1.0, 1.0,
                Map.of("Arm_R", rotY(Math.PI / 3.0, 0, 0, 0), "Chest", rotX(-0.4))
        );
        RetargetPose out = PoseRetargeting.REFERENCE_FIT.retarget(src, src.bindModel(), tgt, opts);
        for (int i = 0; i < tgt.jointCount(); i++) {
            assertEquals(0.0, out.modelTransforms().get(i).linearFrobeniusDistance(tgt.bindModel().get(i)), EPS);
            assertEquals(tgt.bindModel().get(i).tx(), out.modelTransforms().get(i).tx(), EPS);
            assertEquals(tgt.bindModel().get(i).ty(), out.modelTransforms().get(i).ty(), EPS);
            assertEquals(tgt.bindModel().get(i).tz(), out.modelTransforms().get(i).tz(), EPS);
        }
    }

    @Test
    void bindRigEnforcesImmutabilityHierarchyAndBindConsistency_Q04() {
        BindRig rig = simpleRig("valid", 0.76, 0.35, 0.38, false);
        int[] copy = rig.parentIndices();
        copy[1] = 3;
        assertEquals(0, rig.parentOf(1));
        assertEquals(0, rig.parentIndices()[1]);

        List<AffineMat3x4> ids = List.of(AffineMat3x4.IDENTITY, AffineMat3x4.IDENTITY);
        assertThrows(IllegalArgumentException.class, () -> BindRig.fromLocal(
                "dup", List.of("Root", "Root"), new int[]{-1, 0}, ids, 0));
        assertThrows(IllegalArgumentException.class, () -> BindRig.fromLocal(
                "twoRoots", List.of("A", "B"), new int[]{-1, -1}, ids, 0));
        assertThrows(IllegalArgumentException.class, () -> BindRig.fromLocal(
                "badParent", List.of("Root", "Child"), new int[]{-1, 5}, ids, 0));
        assertThrows(IllegalArgumentException.class, () -> BindRig.fromLocal(
                "selfParent", List.of("Root", "Child"), new int[]{-1, 1}, ids, 0));
        assertThrows(IllegalArgumentException.class, () -> BindRig.fromLocal(
                "cycle", List.of("Root", "A", "B"), new int[]{-1, 2, 1},
                List.of(AffineMat3x4.IDENTITY, AffineMat3x4.IDENTITY, AffineMat3x4.IDENTITY), 0));
        // Inconsistent bindLocal vs bindModel rejected.
        assertThrows(IllegalArgumentException.class, () -> new BindRig(
                "inconsistent", List.of("Root", "Child"), new int[]{-1, 0},
                List.of(AffineMat3x4.IDENTITY, AffineMat3x4.translation(0, 1, 0)),
                List.of(AffineMat3x4.IDENTITY, AffineMat3x4.translation(0, 99, 0)),
                List.of(AffineMat3x4.IDENTITY, AffineMat3x4.translation(0, -99, 0)),
                0));
        // Inconsistent inverseBindModel rejected.
        assertThrows(IllegalArgumentException.class, () -> new BindRig(
                "badInv", List.of("Root"), new int[]{-1},
                List.of(AffineMat3x4.translation(0, 1, 0)),
                List.of(AffineMat3x4.translation(0, 1, 0)),
                List.of(AffineMat3x4.IDENTITY),
                0));
    }

    @Test
    void bindRefinerNegativeCasesAndScaleRatios_Q02_Q05() {
        // Wide splayed leg still drops meaningfully below hip -> retained as LEG (false).
        assertFalse(HumanoidBindRefiner.isHorizontalNonLegBranch(
                new SkeletonVec3(0.3F, 1.0F, 0.0F),
                new SkeletonVec3(1.2F, 0.75F, 0.0F),
                0.6F));
        // Floating humanoid with real vertical legs -> retained as LEG (false).
        assertFalse(HumanoidBindRefiner.isHorizontalNonLegBranch(
                new SkeletonVec3(0.3F, 1.5F, 0.0F),
                new SkeletonVec3(0.3F, 0.6F, 0.0F),
                0.6F));
        // Ignis horizontal thighplate even with torsoSpan=0.49 -> rerouted (true).
        assertTrue(HumanoidBindRefiner.isHorizontalNonLegBranch(
                new SkeletonVec3(0.356F, 1.356F, 0.0F),
                new SkeletonVec3(0.386F, 1.366F, 0.438F),
                0.49F));
        // Degenerate zero-length branch -> safely true (no NaN).
        assertTrue(HumanoidBindRefiner.isHorizontalNonLegBranch(
                new SkeletonVec3(0.3F, 1.0F, 0.0F),
                new SkeletonVec3(0.3F, 1.0F, 0.0F),
                0.6F));
        // Tilted/forward-leaning torso still upright -> untouched (false).
        EnumMap<HumanoidJoint, SkeletonVec3> tilted = new EnumMap<>(HumanoidJoint.class);
        tilted.put(HumanoidJoint.ROOT, new SkeletonVec3(0, 1.0F, 0));
        tilted.put(HumanoidJoint.SPINE, new SkeletonVec3(0, 1.15F, 0.1F));
        tilted.put(HumanoidJoint.CHEST, new SkeletonVec3(0, 1.3F, 0.25F));
        tilted.put(HumanoidJoint.HEAD, new SkeletonVec3(0, 1.8F, 0.35F));
        tilted.put(HumanoidJoint.SHOULDER_LEFT, new SkeletonVec3(-0.3F, 1.4F, 0.25F));
        tilted.put(HumanoidJoint.SHOULDER_RIGHT, new SkeletonVec3(0.3F, 1.4F, 0.25F));
        assertFalse(HumanoidBindRefiner.correctInvertedTorsoAxis(tilted).corrected());

        // Q-05 proportion ratios: floating rig with large Root.y but same torsoHeight stays 1.0 on torsoHeightRatio.
        BindRig src = BindRig.fromLocal(
                "biped",
                List.of("Root", "Torso", "Chest", "Arm_R", "Arm_L"),
                new int[]{-1, 0, 1, 2, 2},
                List.of(
                        AffineMat3x4.translation(0, 0.76, 0),
                        AffineMat3x4.translation(0, 0.20, 0),
                        AffineMat3x4.translation(0, 0.20, 0),
                        AffineMat3x4.translation(0.40, 0.10, 0),
                        AffineMat3x4.translation(-0.40, 0.10, 0)
                ),
                0
        );
        BindRig floating = BindRig.fromLocal(
                "floating",
                List.of("Root", "Torso", "Chest", "Arm_R", "Arm_L"),
                new int[]{-1, 0, 1, 2, 2},
                List.of(
                        AffineMat3x4.translation(0, 1.52, 0),
                        AffineMat3x4.translation(0, 0.20, 0),
                        AffineMat3x4.translation(0, 0.20, 0),
                        AffineMat3x4.translation(0.80, 0.10, 0),
                        AffineMat3x4.translation(-0.80, 0.10, 0)
                ),
                0
        );
        assertEquals(2.0, PoseRetargeting.rootHeightRatio(src, floating), EPS);
        assertEquals(1.0, PoseRetargeting.torsoHeightRatio(src, floating), EPS);
        assertEquals(2.0, PoseRetargeting.shoulderSpanRatio(src, floating), EPS);
    }

    @Test
    void nonDfsJointIdOrderMatchesCanonicalIndexing_PARITY01() {
        // Synthetic 5-joint rig whose IDs are NOT in DFS order (simulates native rigs like Enderman).
        // Canonical IDs: 0=Root, 1=Thigh_R, 2=Leg_R, 3=Thigh_L, 4=Knee_R (parent=1).
        // Skin/model/mesh arrays are always indexed by ID (0..n-1).
        BindRig canonical = BindRig.fromLocal(
                "canon",
                List.of("Root", "Thigh_R", "Leg_R", "Thigh_L", "Knee_R"),
                new int[]{-1, 0, 1, 0, 1},
                List.of(
                        AffineMat3x4.translation(0, 1.0, 0),
                        AffineMat3x4.translation(0.2, -0.1, 0),
                        AffineMat3x4.translation(0, -0.4, 0),
                        AffineMat3x4.translation(-0.2, -0.1, 0),
                        AffineMat3x4.translation(0, -0.2, 0.05)
                ),
                0
        );
        List<AffineMat3x4> srcPose = List.of(
                rotY(0.25, 0.0, 1.05, 0.0),
                rotY(0.25, 0.0, 1.05, 0.0).multiply(rotX(0.5).withTranslation(0.2, -0.1, 0)),
                rotY(0.25, 0.0, 1.05, 0.0).multiply(rotX(0.5).withTranslation(0.2, -0.1, 0)).multiply(rotX(-0.6).withTranslation(0, -0.4, 0)),
                rotY(0.25, 0.0, 1.05, 0.0).multiply(rotX(-0.3).withTranslation(-0.2, -0.1, 0)),
                rotY(0.25, 0.0, 1.05, 0.0).multiply(rotX(0.5).withTranslation(0.2, -0.1, 0)).multiply(AffineMat3x4.translation(0, -0.2, 0.05))
        );
        RetargetPose out = PoseRetargeting.REFERENCE_FIT.retarget(
                canonical, srcPose, canonical, RetargetOptions.uniformScale(RootTransferMode.ROTATION_AND_VERTICAL_OFFSET, 1.0));
        // When indexed by true ID, REFERENCE_FIT matches source pose with exact invBind skinning even when
        // child joint Knee_R (id=4) appears after sibling Thigh_L (id=3).
        for (int id = 0; id < canonical.jointCount(); id++) {
            AffineMat3x4 expectedSkin = srcPose.get(id).multiply(canonical.inverseBindModel().get(id));
            assertEquals(0.0, out.skinMatrices().get(id).linearFrobeniusDistance(expectedSkin), EPS);
            assertEquals(expectedSkin.tx(), out.skinMatrices().get(id).tx(), EPS);
            assertEquals(expectedSkin.ty(), out.skinMatrices().get(id).ty(), EPS);
            assertEquals(expectedSkin.tz(), out.skinMatrices().get(id).tz(), EPS);
        }
        // Re-evaluating with parentFirstOrder() guarantees parent always precedes child.
        int[] order = canonical.parentFirstOrder();
        int[] pos = new int[order.length];
        for (int k = 0; k < order.length; k++) pos[order[k]] = k;
        for (int id = 0; id < canonical.jointCount(); id++) {
            int p = canonical.parentOf(id);
            if (p >= 0) assertTrue(pos[p] < pos[id]);
        }
    }
}
