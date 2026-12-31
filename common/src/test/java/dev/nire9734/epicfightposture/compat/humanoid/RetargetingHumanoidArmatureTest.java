package dev.nire9734.epicfightposture.compat.humanoid;

import dev.nire9734.epicfightposture.compat.humanoid.runtime.epicfight.HumanoidArmatureFactory;
import dev.nire9734.epicfightposture.compat.humanoid.runtime.epicfight.RetargetingHumanoidArmature;
import dev.nire9734.epicfightposture.compat.humanoid.runtime.epicfight.SyncedArmatureValidator;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonKey;
import org.joml.Quaternionf;
import org.junit.jupiter.api.Test;
import yesman.epicfight.api.animation.Joint;
import yesman.epicfight.api.animation.JointTransform;
import yesman.epicfight.api.animation.Pose;
import yesman.epicfight.api.utils.math.OpenMatrix4f;
import yesman.epicfight.api.utils.math.Vec3f;
import yesman.epicfight.model.armature.HumanoidArmature;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies the production D-mode {@link RetargetingHumanoidArmature} created by
 * {@link HumanoidArmatureFactory} on both Forge 1.20.1 and NeoForge 1.21.1 using
 * a faithful 20-joint BIPED hierarchy matching Epic Fight's {@code Armatures.BIPED}
 * (including auxiliary Knee/Elbow/Shoulder/Tool joints). Covers C-01, C-02, and C-03.
 */
class RetargetingHumanoidArmatureTest {
    private static final float EPS = 1.0E-4F;

    private static final String[] BIPED_NAMES = {
            "Root", "Thigh_R", "Leg_R", "Knee_R", "Thigh_L", "Leg_L", "Knee_L",
            "Torso", "Chest", "Head", "Shoulder_R", "Arm_R", "Hand_R", "Tool_R", "Elbow_R",
            "Shoulder_L", "Arm_L", "Hand_L", "Tool_L", "Elbow_L"
    };
    private static final int[] BIPED_PARENTS = {
            -1, 0, 1, 1, 0, 4, 4,
            0, 7, 8, 8, 10, 11, 12, 11,
            8, 15, 16, 17, 16
    };

    private static HumanoidArmature canonicalBiped20() {
        HumanoidJointPositions player = HumanoidJointPositionsTest.upright(1.0f);
        Joint[] js = new Joint[20];
        Map<String, Joint> map = new LinkedHashMap<>();
        for (int i = 0; i < 20; i++) {
            js[i] = new Joint(BIPED_NAMES[i], i, new OpenMatrix4f());
            map.put(BIPED_NAMES[i], js[i]);
        }
        for (int i = 1; i < 20; i++) {
            js[BIPED_PARENTS[i]].addSubJoints(js[i]);
        }
        HumanoidArmature raw = new HumanoidArmature("raw_biped_20", 20, js[0], map);
        raw.bakeOriginMatrices();
        return HumanoidArmatureFactory.create(
                "canon_biped_20",
                player.toDescriptor(new SkeletonKey("test:canon20", "canon20")),
                raw
        );
    }

    private static void assertMatrixEquals(OpenMatrix4f expected, OpenMatrix4f actual, float eps, String label) {
        assertEquals(expected.m00, actual.m00, eps, label + ".m00");
        assertEquals(expected.m01, actual.m01, eps, label + ".m01");
        assertEquals(expected.m02, actual.m02, eps, label + ".m02");
        assertEquals(expected.m03, actual.m03, eps, label + ".m03");
        assertEquals(expected.m10, actual.m10, eps, label + ".m10");
        assertEquals(expected.m11, actual.m11, eps, label + ".m11");
        assertEquals(expected.m12, actual.m12, eps, label + ".m12");
        assertEquals(expected.m13, actual.m13, eps, label + ".m13");
        assertEquals(expected.m20, actual.m20, eps, label + ".m20");
        assertEquals(expected.m21, actual.m21, eps, label + ".m21");
        assertEquals(expected.m22, actual.m22, eps, label + ".m22");
        assertEquals(expected.m23, actual.m23, eps, label + ".m23");
        assertEquals(expected.m30, actual.m30, eps, label + ".m30");
        assertEquals(expected.m31, actual.m31, eps, label + ".m31");
        assertEquals(expected.m32, actual.m32, eps, label + ".m32");
        assertEquals(expected.m33, actual.m33, eps, label + ".m33");
    }

    private static void assertAllFinite(OpenMatrix4f[] mats) {
        for (OpenMatrix4f m : mats) {
            assertNotNull(m);
            assertTrue(Float.isFinite(m.m00) && Float.isFinite(m.m01) && Float.isFinite(m.m02) && Float.isFinite(m.m03));
            assertTrue(Float.isFinite(m.m10) && Float.isFinite(m.m11) && Float.isFinite(m.m12) && Float.isFinite(m.m13));
            assertTrue(Float.isFinite(m.m20) && Float.isFinite(m.m21) && Float.isFinite(m.m22) && Float.isFinite(m.m23));
            assertTrue(Float.isFinite(m.m30) && Float.isFinite(m.m31) && Float.isFinite(m.m32) && Float.isFinite(m.m33));
        }
    }

    private static float colLen(OpenMatrix4f m, int col) {
        return switch (col) {
            case 0 -> (float) Math.sqrt(m.m00 * m.m00 + m.m01 * m.m01 + m.m02 * m.m02);
            case 1 -> (float) Math.sqrt(m.m10 * m.m10 + m.m11 * m.m11 + m.m12 * m.m12);
            default -> (float) Math.sqrt(m.m20 * m.m20 + m.m21 * m.m21 + m.m22 * m.m22);
        };
    }

    @Test
    void factoryAndDeepCopyMatchFullMatricesAcrossAllEntryPoints_C03() {
        HumanoidArmature canon = canonicalBiped20();
        HumanoidJointPositions giantPos = HumanoidJointPositionsTest.upright(2.0f);
        HumanoidArmature giant = HumanoidArmatureFactory.create(
                "test_giant_20",
                giantPos.toDescriptor(new SkeletonKey("test:giant20", "giant20")),
                canon
        );
        assertInstanceOf(RetargetingHumanoidArmature.class, giant);
        assertNull(SyncedArmatureValidator.validateArmature(giant, canon));
        assertEquals(0.0f, SyncedArmatureValidator.maxBindJointDelta(giant, giantPos), 1.0E-4f);

        HumanoidArmature cloned = (HumanoidArmature) giant.deepCopy();
        assertInstanceOf(RetargetingHumanoidArmature.class, cloned);

        // Bind pose exact identity skin matrices.
        OpenMatrix4f[] bindSkin = giant.getPoseAsTransformMatrix(new Pose(), true);
        OpenMatrix4f identity = new OpenMatrix4f();
        for (int i = 0; i < 20; i++) {
            assertMatrixEquals(identity, bindSkin[i], EPS, "bindSkin[" + i + "]");
        }

        // Animated pose touching Root, Torso, Chest, Head, arms, legs (and implicitly propagating to Knee/Elbow/Shoulder/Tool).
        Pose anim = new Pose();
        anim.putJointData("Root", JointTransform.translationRotation(new Vec3f(0.3F, 0.15F, -0.25F), new Quaternionf().rotateY(0.4F)));
        anim.putJointData("Torso", JointTransform.translationRotation(new Vec3f(0.0F, 0.05F, 0.0F), new Quaternionf().rotateX(0.25F)));
        anim.putJointData("Chest", JointTransform.rotation(new Quaternionf().rotateX(-0.18F)));
        anim.putJointData("Arm_R", JointTransform.rotation(new Quaternionf().rotateZ(0.6F)));
        anim.putJointData("Thigh_L", JointTransform.rotation(new Quaternionf().rotateX(-0.45F)));

        OpenMatrix4f[] models = giant.getPoseAsTransformMatrix(anim, false);
        OpenMatrix4f[] skins = giant.getPoseAsTransformMatrix(anim, true);
        giant.setPose(anim);
        OpenMatrix4f[] clientPosed = giant.getPoseMatrices();
        cloned.setPose(anim);
        OpenMatrix4f[] clonedPosed = cloned.getPoseMatrices();

        for (int i = 0; i < 20; i++) {
            assertMatrixEquals(models[i], clientPosed[i], EPS, "clientVsServer[" + BIPED_NAMES[i] + "]");
            assertMatrixEquals(models[i], clonedPosed[i], EPS, "deepCopy[" + BIPED_NAMES[i] + "]");
            OpenMatrix4f expectedSkin = OpenMatrix4f.mul(models[i], giant.searchJointById(i).getToOrigin(), null);
            assertMatrixEquals(expectedSkin, skins[i], EPS, "skin[" + BIPED_NAMES[i] + "]");
            Joint j = giant.searchJointById(i);
            assertMatrixEquals(models[i], giant.getBoundTransformFor(anim, j), EPS, "bound[" + BIPED_NAMES[i] + "]");
            assertMatrixEquals(models[i], giant.getBindedTransformFor(anim, j), EPS, "binded[" + BIPED_NAMES[i] + "]");
        }

        // Root X/Z locked; vertical Y delta (+0.15) unscaled.
        OpenMatrix4f[] bindModels = giant.getPoseAsTransformMatrix(new Pose(), false);
        assertEquals(bindModels[0].m30, models[0].m30, EPS);
        assertEquals(bindModels[0].m31 + 0.15F, models[0].m31, EPS);
        assertEquals(bindModels[0].m32, models[0].m32, EPS);
    }

    @Test
    void hierarchicalScalePropagatesUniformNonUniformAndFrontResult_C01() {
        HumanoidArmature canon = canonicalBiped20();
        HumanoidJointPositions pos = HumanoidJointPositionsTest.upright(1.5f);
        HumanoidArmature arm = HumanoidArmatureFactory.create(
                "test_scale_20",
                pos.toDescriptor(new SkeletonKey("test:scale20", "scale20")),
                canon
        );
        OpenMatrix4f[] bind = arm.getPoseAsTransformMatrix(new Pose(), false);

        // 1. Uniform parent scale on Chest (2.0x) propagates to Head, Shoulder_R, Arm_R, Hand_R, Tool_R, Elbow_R.
        Pose uniformParent = new Pose();
        uniformParent.putJointData("Chest", JointTransform.scale(new Vec3f(2.0F, 2.0F, 2.0F)));
        OpenMatrix4f[] um = arm.getPoseAsTransformMatrix(uniformParent, false);
        int chest = 8, head = 9, armR = 11, handR = 12, toolR = 13, elbowR = 14;
        assertEquals(2.0F, colLen(um[chest], 0), EPS);
        assertEquals(2.0F, colLen(um[head], 1), EPS);
        assertEquals(2.0F, colLen(um[toolR], 2), EPS);
        assertEquals(2.0F, colLen(um[elbowR], 0), EPS);
        // Child offset from Chest doubles cleanly (zero double-application!).
        float baseHeadDy = bind[head].m31 - bind[chest].m31;
        assertEquals(bind[chest].m31 + 2.0F * baseHeadDy, um[head].m31, EPS);
        float baseArmDx = bind[armR].m30 - bind[chest].m30;
        assertEquals(bind[chest].m30 + 2.0F * baseArmDx, um[armR].m30, EPS);
        // Unrelated sibling (Leg_R) remains unscaled.
        assertEquals(1.0F, colLen(um[2], 0), EPS);

        // 2. Non-uniform scale (2.0, 0.5, 1.0) combined with rotation on Chest and Arm_R.
        Pose nonUniform = new Pose();
        JointTransform chestJt = JointTransform.rotation(new Quaternionf().rotateY((float) (Math.PI / 2.0)));
        chestJt.frontResult(JointTransform.scale(new Vec3f(2.0F, 0.5F, 1.0F)), OpenMatrix4f::mul);
        nonUniform.putJointData("Chest", chestJt);
        nonUniform.putJointData("Arm_R", JointTransform.rotation(new Quaternionf().rotateX(0.5F)));
        OpenMatrix4f[] nm = arm.getPoseAsTransformMatrix(nonUniform, false);
        assertEquals(2.0F, colLen(nm[chest], 0), EPS);
        assertEquals(0.5F, colLen(nm[chest], 1), EPS);
        assertEquals(1.0F, colLen(nm[chest], 2), EPS);
        // Vertical Head offset from Chest halves (0.5x).
        assertEquals(bind[chest].m31 + 0.5F * baseHeadDy, nm[head].m31, EPS);
        // Propagates non-uniform scale to handR & toolR (finite & scaled).
        assertAllFinite(nm);
        assertTrue(Math.abs(colLen(nm[handR], 0) - 1.0F) > 0.1F);

        // 3. Exact production baby-head pattern: frontResult(JointTransform.scale(1.25F)) on Head.
        Pose babyPose = new Pose();
        babyPose.orElseEmpty("Head").frontResult(
                JointTransform.scale(new Vec3f(1.25F, 1.25F, 1.25F)), OpenMatrix4f::mul);
        // Put directly because orElseEmpty returns a non-stored empty instance if absent.
        JointTransform headJt = JointTransform.empty();
        headJt.frontResult(JointTransform.scale(new Vec3f(1.25F, 1.25F, 1.25F)), OpenMatrix4f::mul);
        babyPose.putJointData("Head", headJt);
        OpenMatrix4f[] bm = arm.getPoseAsTransformMatrix(babyPose, false);
        assertEquals(1.25F, colLen(bm[head], 0), EPS);
        assertEquals(1.25F, colLen(bm[head], 1), EPS);
        assertEquals(1.25F, colLen(bm[head], 2), EPS);
        assertEquals(1.0F, colLen(bm[chest], 0), EPS);
    }

    @Test
    void abnormalPosesFailClosedWithoutScaleReapplicationAndRecoverNextPose_C02() {
        HumanoidArmature canon = canonicalBiped20();
        HumanoidJointPositions pos = HumanoidJointPositionsTest.upright(1.5f);
        HumanoidArmature arm = HumanoidArmatureFactory.create(
                "test_safety_20",
                pos.toDescriptor(new SkeletonKey("test:safety20", "safety20")),
                canon
        );
        OpenMatrix4f[] bind = arm.getPoseAsTransformMatrix(new Pose(), false);

        // NaN translation + baby head front_result scale -> must NOT re-apply 1.25x on fallback!
        Pose nanPose = new Pose();
        nanPose.putJointData("Root", JointTransform.translation(new Vec3f(Float.NaN, 0.0F, 0.0F)));
        JointTransform scaledHead = JointTransform.empty();
        scaledHead.frontResult(JointTransform.scale(new Vec3f(1.25F, 1.25F, 1.25F)), OpenMatrix4f::mul);
        nanPose.putJointData("Head", scaledHead);
        OpenMatrix4f[] nanOut = assertDoesNotThrow(() -> arm.getPoseAsTransformMatrix(nanPose, false));
        assertAllFinite(nanOut);
        assertMatrixEquals(bind[9], nanOut[9], EPS, "nanFallbackHeadMustNotScale");

        // Infinity translation -> Bind Pose.
        Pose infPose = new Pose();
        infPose.putJointData("Torso", JointTransform.translation(new Vec3f(0.0F, Float.POSITIVE_INFINITY, 0.0F)));
        OpenMatrix4f[] infOut = assertDoesNotThrow(() -> arm.getPoseAsTransformMatrix(infPose, false));
        assertAllFinite(infOut);
        assertMatrixEquals(bind[7], infOut[7], EPS, "infFallbackTorso");

        // Singular (zero scale) -> Bind Pose.
        Pose zeroPose = new Pose();
        zeroPose.putJointData("Chest", JointTransform.scale(new Vec3f(0.0F, 1.0F, 1.0F)));
        OpenMatrix4f[] zeroOut = assertDoesNotThrow(() -> arm.getPoseAsTransformMatrix(zeroPose, false));
        assertAllFinite(zeroOut);
        assertMatrixEquals(bind[8], zeroOut[8], EPS, "singularFallbackChest");

        // Reflected (-1 scale) -> Bind Pose.
        Pose reflPose = new Pose();
        reflPose.putJointData("Root", JointTransform.scale(new Vec3f(-1.0F, 1.0F, 1.0F)));
        OpenMatrix4f[] reflOut = assertDoesNotThrow(() -> arm.getPoseAsTransformMatrix(reflPose, false));
        assertAllFinite(reflOut);
        assertMatrixEquals(bind[0], reflOut[0], EPS, "reflectedFallbackRoot");

        // Abnormal pose with bindOrigin=true -> clean finite IDENTITY skin matrices.
        OpenMatrix4f[] badSkin = assertDoesNotThrow(() -> arm.getPoseAsTransformMatrix(nanPose, true));
        assertAllFinite(badSkin);
        assertMatrixEquals(new OpenMatrix4f(), badSkin[0], EPS, "badSkinFallback");

        // Recovery on the very next valid animated pose!
        Pose valid = new Pose();
        valid.putJointData("Root", JointTransform.translation(new Vec3f(0.0F, 0.2F, 0.0F)));
        OpenMatrix4f[] recovered = arm.getPoseAsTransformMatrix(valid, false);
        assertEquals(bind[0].m31 + 0.2F, recovered[0].m31, EPS);
    }
}
