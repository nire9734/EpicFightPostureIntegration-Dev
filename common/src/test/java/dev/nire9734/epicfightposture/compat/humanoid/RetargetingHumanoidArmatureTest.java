package dev.nire9734.epicfightposture.compat.humanoid;

import dev.nire9734.epicfightposture.compat.humanoid.runtime.epicfight.HumanoidArmatureFactory;
import dev.nire9734.epicfightposture.compat.humanoid.runtime.epicfight.RetargetingHumanoidArmature;
import dev.nire9734.epicfightposture.compat.humanoid.runtime.epicfight.SyncedArmatureValidator;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonKey;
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
 * {@link HumanoidArmatureFactory} across both Forge 1.20.1 and NeoForge 1.21.1.
 */
class RetargetingHumanoidArmatureTest {
    private static final float EPS = 1.0E-4F;

    private static HumanoidArmature canonicalBiped() {
        HumanoidJointPositions player = HumanoidJointPositionsTest.upright(1.0f);
        Joint root = new Joint("Root", 0, new OpenMatrix4f());
        Joint thighR = new Joint("Thigh_R", 1, new OpenMatrix4f());
        Joint legR = new Joint("Leg_R", 2, new OpenMatrix4f());
        Joint thighL = new Joint("Thigh_L", 3, new OpenMatrix4f());
        Joint legL = new Joint("Leg_L", 4, new OpenMatrix4f());
        Joint torso = new Joint("Torso", 5, new OpenMatrix4f());
        Joint chest = new Joint("Chest", 6, new OpenMatrix4f());
        Joint head = new Joint("Head", 7, new OpenMatrix4f());
        Joint shoulderR = new Joint("Shoulder_R", 8, new OpenMatrix4f());
        Joint armR = new Joint("Arm_R", 9, new OpenMatrix4f());
        Joint handR = new Joint("Hand_R", 10, new OpenMatrix4f());
        Joint toolR = new Joint("Tool_R", 11, new OpenMatrix4f());
        Joint shoulderL = new Joint("Shoulder_L", 12, new OpenMatrix4f());
        Joint armL = new Joint("Arm_L", 13, new OpenMatrix4f());
        Joint handL = new Joint("Hand_L", 14, new OpenMatrix4f());
        Joint toolL = new Joint("Tool_L", 15, new OpenMatrix4f());

        root.addSubJoints(thighR, thighL, torso);
        thighR.addSubJoints(legR);
        thighL.addSubJoints(legL);
        torso.addSubJoints(chest);
        chest.addSubJoints(head, shoulderR, shoulderL);
        shoulderR.addSubJoints(armR);
        armR.addSubJoints(handR);
        handR.addSubJoints(toolR);
        shoulderL.addSubJoints(armL);
        armL.addSubJoints(handL);
        handL.addSubJoints(toolL);

        Map<String, Joint> map = new LinkedHashMap<>();
        for (Joint j : new Joint[]{root, thighR, legR, thighL, legL, torso, chest, head,
                shoulderR, armR, handR, toolR, shoulderL, armL, handL, toolL}) {
            map.put(j.getName(), j);
        }
        HumanoidArmature raw = new HumanoidArmature("raw_biped", 16, root, map);
        raw.bakeOriginMatrices();
        // Build a positioned canonical base with exact upright positions.
        var base = HumanoidArmatureFactory.create(
                "canon_biped",
                player.toDescriptor(new SkeletonKey("test:canon", "canon")),
                raw
        );
        return base;
    }

    @Test
    void factoryReturnsRetargetingArmatureAndDeepCopyPreservesBehavior() {
        HumanoidArmature canon = canonicalBiped();
        HumanoidJointPositions giantPos = HumanoidJointPositionsTest.upright(2.0f);
        HumanoidArmature built = HumanoidArmatureFactory.create(
                "test_giant",
                giantPos.toDescriptor(new SkeletonKey("test:giant", "giant")),
                canon
        );
        assertInstanceOf(RetargetingHumanoidArmature.class, built);
        assertInstanceOf(RetargetingHumanoidArmature.class, built.deepCopy());
        assertNull(SyncedArmatureValidator.validateArmature(built, canon));
        assertEquals(0.0f, SyncedArmatureValidator.maxBindJointDelta(built, giantPos), 1.0E-4f);
    }

    @Test
    void bindPoseIsExactAndSetPoseMatchesGetPoseAsTransformMatrix() {
        HumanoidArmature canon = canonicalBiped();
        HumanoidJointPositions giantPos = HumanoidJointPositionsTest.upright(2.0f);
        HumanoidArmature giant = HumanoidArmatureFactory.create(
                "test_giant",
                giantPos.toDescriptor(new SkeletonKey("test:giant", "giant")),
                canon
        );

        // Empty (bind) pose produces exact identity skin matrices.
        OpenMatrix4f[] bindSkin = giant.getPoseAsTransformMatrix(new Pose(), true);
        for (int i = 0; i < bindSkin.length; i++) {
            assertEquals(1.0F, bindSkin[i].m00, EPS);
            assertEquals(1.0F, bindSkin[i].m11, EPS);
            assertEquals(1.0F, bindSkin[i].m22, EPS);
            assertEquals(0.0F, bindSkin[i].m30, EPS);
            assertEquals(0.0F, bindSkin[i].m31, EPS);
            assertEquals(0.0F, bindSkin[i].m32, EPS);
        }

        // Animated pose: root translates (0.3, 0.15, -0.25), torso shifts +0.05 Y locally.
        Pose anim = new Pose();
        anim.putJointData("Root", JointTransform.translation(new Vec3f(0.3F, 0.15F, -0.25F)));
        anim.putJointData("Torso", JointTransform.translation(new Vec3f(0.0F, 0.05F, 0.0F)));

        OpenMatrix4f[] models = giant.getPoseAsTransformMatrix(anim, false);
        giant.setPose(anim);
        OpenMatrix4f[] posed = giant.getPoseMatrices();

        // Client setPose() and server/multipart getPoseAsTransformMatrix(pose, false) match exactly.
        for (int i = 0; i < models.length; i++) {
            assertEquals(models[i].m30, posed[i].m30, EPS);
            assertEquals(models[i].m31, posed[i].m31, EPS);
            assertEquals(models[i].m32, posed[i].m32, EPS);
        }

        // Root X/Z stay locked to bind; vertical Y delta (+0.15) is UNSCALED.
        OpenMatrix4f[] bindModels = giant.getPoseAsTransformMatrix(new Pose(), false);
        assertEquals(bindModels[0].m30, models[0].m30, EPS);
        assertEquals(bindModels[0].m31 + 0.15F, models[0].m31, EPS);
        assertEquals(bindModels[0].m32, models[0].m32, EPS);

        // Non-root child (Torso id=5) local delta (+0.05) IS proportionally scaled by 2.0 (+0.10).
        assertEquals(bindModels[5].m31 + 0.15F + 0.10F, models[5].m31, EPS);

        // getBoundTransformFor matches model array.
        OpenMatrix4f torsoBound = giant.getBoundTransformFor(anim, giant.searchJointByName("Torso"));
        assertEquals(models[5].m31, torsoBound.m31, EPS);

        // Skin matrices match model * invBind.
        OpenMatrix4f[] skins = giant.getPoseAsTransformMatrix(anim, true);
        OpenMatrix4f check = OpenMatrix4f.mul(models[5], giant.searchJointByName("Torso").getToOrigin(), null);
        assertEquals(check.m31, skins[5].m31, EPS);
    }

    @Test
    void preservesPositiveLocalScaleOverrideAndRejectsReflectedPoseSafely() {
        HumanoidArmature canon = canonicalBiped();
        HumanoidJointPositions pos = HumanoidJointPositionsTest.upright(1.5f);
        HumanoidArmature arm = HumanoidArmatureFactory.create(
                "test_scale",
                pos.toDescriptor(new SkeletonKey("test:scale", "scale")),
                canon
        );

        // Baby head scale 1.25F survives polar extraction.
        Pose babyPose = new Pose();
        babyPose.putJointData("Head", JointTransform.scale(new Vec3f(1.25F, 1.25F, 1.25F)));
        OpenMatrix4f[] models = arm.getPoseAsTransformMatrix(babyPose, false);
        assertEquals(1.25F, models[7].m00, EPS);
        assertEquals(1.25F, models[7].m11, EPS);
        assertEquals(1.25F, models[7].m22, EPS);

        // Reflected matrix fails closed to Bind Pose without throwing.
        Pose bad = new Pose();
        bad.putJointData("Root", JointTransform.scale(new Vec3f(-1.0F, 1.0F, 1.0F)));
        OpenMatrix4f[] fallback = assertDoesNotThrow(() -> arm.getPoseAsTransformMatrix(bad, false));
        OpenMatrix4f[] bind = arm.getPoseAsTransformMatrix(new Pose(), false);
        assertEquals(bind[0].m00, fallback[0].m00, EPS);
        assertEquals(bind[0].m31, fallback[0].m31, EPS);
    }
}
