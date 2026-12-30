package dev.nire9734.epicfightposture.compat.humanoid;

import dev.nire9734.epicfightposture.compat.humanoid.runtime.epicfight.HumanoidArmatureFactory;
import dev.nire9734.epicfightposture.compat.humanoid.runtime.epicfight.SyncedArmatureValidator;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonKey;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;
import yesman.epicfight.api.animation.Joint;
import yesman.epicfight.api.utils.math.OpenMatrix4f;
import yesman.epicfight.model.armature.HumanoidArmature;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Runtime-path regression tests exercising real {@link HumanoidArmature}
 * instances built by {@link HumanoidArmatureFactory}, verified by
 * {@link SyncedArmatureValidator}, and evaluated by {@link SyncedArmatureState}
 * (M-24–M-29).
 */
class SyncedArmatureRuntimeIntegrationTest {
    private static HumanoidArmature buildCanonicalBiped() {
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
        HumanoidArmature base = new HumanoidArmature("test_biped", 16, root, map);
        base.bakeOriginMatrices();
        return HumanoidArmatureFactory.create(
                "test_biped_positioned",
                player.toDescriptor(new SkeletonKey("test:biped", "canonical")),
                base
        );
    }

    @Test
    void m29_detectsStaleCustomRigAfterCanonicalRevertAndChunkReload() {
        ResourceLocation boss = ResourceLocation.tryParse("cataclysm:boss");
        HumanoidArmature canonical = buildCanonicalBiped();
        HumanoidJointPositions customPos = HumanoidJointPositionsTest.upright(2.22f);
        var built = SyncedArmatureValidator.buildAndValidate(boss, customPos, canonical);
        assertTrue(built.valid(), built.error());
        HumanoidArmature customArm = built.armature();

        SyncedArmatureState state = new SyncedArmatureState();

        // 1. Custom applied: custom patch matches, old canonical patch is rejected as stale.
        state.recordApplied(boss, customPos.canonicalHash(), customPos);
        boolean customMatchesCustom = SyncedArmatureValidator.maxBindJointDelta(customArm, customPos)
                <= HumanoidJointPositions.MATCH_EPSILON;
        boolean canonicalMatchesCustom = SyncedArmatureValidator.maxBindJointDelta(canonical, customPos)
                <= HumanoidJointPositions.MATCH_EPSILON;
        assertTrue(customMatchesCustom);
        assertFalse(canonicalMatchesCustom);
        assertEquals(SyncedArmatureState.EntityRole.CURRENT_MATCH,
                state.evaluateFollow(boss, true, true, customMatchesCustom).role());
        assertFalse(state.evaluateFollow(boss, true, true, canonicalMatchesCustom).allowed());
        assertEquals(SyncedArmatureState.EntityRole.STALE_EXISTING,
                state.evaluateFollow(boss, true, true, canonicalMatchesCustom).role());

        // 2. Revert to canonical (e.g., after revoke or conflict resolution):
        //    existing/chunk-reloaded entity STILL holding 4.0m customArm MUST fail freshness check!
        state.recordApplied(boss, "canonical", null);
        boolean customMatchesCanonical = SyncedArmatureValidator.maxBindJointDelta(customArm, canonical)
                <= HumanoidJointPositions.MATCH_EPSILON;
        boolean canonicalMatchesCanonical = SyncedArmatureValidator.maxBindJointDelta(canonical, canonical)
                <= HumanoidJointPositions.MATCH_EPSILON;
        assertFalse(customMatchesCanonical, "reloaded old 4.0m custom rig must not match canonical 1.8m BIPED");
        assertTrue(canonicalMatchesCanonical);
        var staleDecision = state.evaluateFollow(boss, true, true, customMatchesCanonical);
        assertFalse(staleDecision.allowed());
        assertEquals(SyncedArmatureState.EntityRole.STALE_EXISTING, staleDecision.role());
        assertEquals("STALE_ENTITY_ARMATURE", staleDecision.reason());

        // Newly spawned entity holding canonical BIPED passes cleanly.
        var freshDecision = state.evaluateFollow(boss, true, true, canonicalMatchesCanonical);
        assertTrue(freshDecision.allowed());
        assertEquals(SyncedArmatureState.EntityRole.CURRENT_MATCH, freshDecision.role());
    }

    @Test
    void m28_surfacesUnverifiedRemoteClientExplicitlyAndEnforcesAuthoritativeStops() {
        ResourceLocation boss = ResourceLocation.tryParse("cataclysm:boss");
        SyncedArmatureState state = new SyncedArmatureState();
        HumanoidJointPositions customPos = HumanoidJointPositionsTest.upright(2.22f);
        state.recordApplied(boss, customPos.canonicalHash(), customPos);

        // When authoritative state is known (server / integrated client), conflict stops follow.
        state.recordWithheldConflict(boss, false, "op_conflict");
        var authDecision = state.evaluateFollow(boss, true, true, true);
        assertFalse(authDecision.allowed());
        assertEquals(SyncedArmatureState.EntityRole.CONFLICT_WITHHELD, authDecision.role());

        // M-30: when authoritative state is absent (remote dedicated client before S2C sync),
        // evaluator MUST disallow Part-following and explicitly report UNVERIFIED_REMOTE.
        var remoteDecision = state.evaluateFollow(boss, false, true, true);
        assertFalse(remoteDecision.allowed(), "M-30: unsynced remote state must fail closed");
        assertEquals(SyncedArmatureState.EntityRole.UNVERIFIED_REMOTE, remoteDecision.role());
        assertEquals("NO_SERVER_STATE_SYNC", remoteDecision.reason());

        // Invalid live armature is ALWAYS blocked even without server state sync.
        var invalidLive = state.evaluateFollow(boss, false, false, true);
        assertFalse(invalidLive.allowed());
        assertEquals(SyncedArmatureState.EntityRole.STALE_EXISTING, invalidLive.role());
    }

    @Test
    void liveArmatureSignatureDistinguishesCanonicalFromCustomAndDetectsHierarchy() {
        ResourceLocation boss = ResourceLocation.tryParse("cataclysm:boss");
        HumanoidArmature canonical = buildCanonicalBiped();
        var built = SyncedArmatureValidator.buildAndValidate(boss, HumanoidJointPositionsTest.upright(2.22f), canonical);
        assertTrue(built.valid(), built.error());

        var sigCanon = SyncedArmatureValidator.describeLiveArmature(canonical);
        var sigCustom = SyncedArmatureValidator.describeLiveArmature(built.armature());
        assertTrue(sigCanon.finite());
        assertTrue(sigCustom.finite());
        assertEquals(sigCanon.jointCount(), sigCustom.jointCount());
        assertEquals(sigCanon.hierarchyHash(), sigCustom.hierarchyHash());
        assertNotEquals(sigCanon.positionHash(), sigCustom.positionHash());
    }
}
