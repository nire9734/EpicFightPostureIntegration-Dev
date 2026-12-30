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
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies per-entity S2C follow-gate behavior across Server/Client mismatch
 * directions, Entity ID reuse, stale packets, generation changes, StartTracking,
 * and death/leave terminal denials.
 */
class EntityFollowGateTest {
    private static HumanoidArmature makeArmature(float scale) {
        HumanoidJointPositions pos = HumanoidJointPositionsTest.upright(scale);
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
                "test_built", pos.toDescriptor(new SkeletonKey("test:mob", "s")), base);
    }

    @Test
    void closesServerOldVsClientNewSingleEntityDivergence() {
        ResourceLocation boss = ResourceLocation.tryParse("cataclysm:boss");
        HumanoidArmature oldRig = makeArmature(1.8f);
        HumanoidArmature newRig = makeArmature(2.22f);
        String newContract = SyncedArmatureValidator.contractOf(newRig).contractHash();

        SyncedArmatureState serverState = new SyncedArmatureState();
        SyncedArmatureStatus.ClientStore clientStatus = new SyncedArmatureStatus.ClientStore();
        EntityFollowGate.ServerTracker serverGate = new EntityFollowGate.ServerTracker();
        EntityFollowGate.ClientStore clientGate = new EntityFollowGate.ClientStore();

        serverState.recordApplied(boss, HumanoidJointPositionsTest.upright(2.22f).canonicalHash(),
                HumanoidJointPositionsTest.upright(2.22f));
        serverState.recordContractHash(boss, newContract);
        long gen = serverState.generation(boss);
        assertTrue(clientStatus.apply(serverState.snapshotMessage()));

        int entityId = 42;
        UUID uuid = UUID.randomUUID();

        // Server evaluates same entity holding oldRig -> paused.
        boolean serverRigMatches = SyncedArmatureValidator.matchesContract(
                oldRig, newRig,
                SyncedArmatureValidator.DEFAULT_POS_EPSILON,
                SyncedArmatureValidator.DEFAULT_MATRIX_EPSILON);
        var serverDecision = serverState.evaluateFollow(boss, true, true, serverRigMatches);
        assertFalse(serverDecision.allowed());

        // Server emits per-entity deny packet -> Client receives it.
        var denyMsg = serverGate.prepareUpdate(entityId, uuid, gen, serverDecision.allowed(), false);
        assertNotNull(denyMsg);
        assertTrue(clientGate.apply(denyMsg));

        // Client holds newRig matching EntityType contract, BUT per-entity gate MUST stop Client too!
        boolean clientRigMatches = SyncedArmatureValidator.matchesCachedContractHash(
                newRig, "k-new", clientStatus.entry(boss).contractHash());
        assertTrue(clientRigMatches);
        boolean clientFollowAllowed = clientStatus.entry(boss).followEligible()
                && clientRigMatches
                && clientGate.isAllowed(entityId, uuid, clientStatus.entry(boss).generation());
        assertFalse(clientFollowAllowed, "per-entity deny gate must stop Client even when Client rig matches EntityType");
        assertEquals("SERVER_ENTITY_FOLLOW_DENIED",
                clientGate.denyReason(entityId, uuid, clientStatus.entry(boss).generation()));
    }

    @Test
    void reverseMismatchStopsClientEvenWhenServerAllows() {
        ResourceLocation boss = ResourceLocation.tryParse("cataclysm:boss");
        HumanoidArmature oldRig = makeArmature(1.8f);
        HumanoidArmature newRig = makeArmature(2.22f);
        String newContract = SyncedArmatureValidator.contractOf(newRig).contractHash();

        SyncedArmatureState serverState = new SyncedArmatureState();
        SyncedArmatureStatus.ClientStore clientStatus = new SyncedArmatureStatus.ClientStore();
        EntityFollowGate.ClientStore clientGate = new EntityFollowGate.ClientStore();

        serverState.recordApplied(boss, HumanoidJointPositionsTest.upright(2.22f).canonicalHash(),
                HumanoidJointPositionsTest.upright(2.22f));
        serverState.recordContractHash(boss, newContract);
        long gen = serverState.generation(boss);
        assertTrue(clientStatus.apply(serverState.snapshotMessage()));

        int entityId = 99;
        UUID uuid = UUID.randomUUID();
        // Server permits follow on this entity.
        assertTrue(clientGate.apply(new EntityFollowGate.Message(1, entityId, uuid, gen, 1L, true)));
        assertTrue(clientGate.isAllowed(entityId, uuid, gen));

        // Client holds stale oldRig -> Client MUST still block follow despite server allow!
        boolean clientRigMatches = SyncedArmatureValidator.matchesCachedContractHash(
                oldRig, "k-old", clientStatus.entry(boss).contractHash());
        assertFalse(clientRigMatches, "Server permission alone must never override Client's own Armature check");
    }

    @Test
    void handlesEntityIdReuseStalePacketsGenerationChangesNoSpamAndLeave() {
        EntityFollowGate.ServerTracker server = new EntityFollowGate.ServerTracker();
        EntityFollowGate.ClientStore client = new EntityFollowGate.ClientStore();

        int entityId = 7;
        UUID first = UUID.randomUUID();
        UUID reused = UUID.randomUUID();

        // Missing gate fails closed.
        assertFalse(client.isAllowed(entityId, first, 1L));
        assertEquals("MISSING_ENTITY_FOLLOW_GATE", client.denyReason(entityId, first, 1L));

        // Initial evaluation emits once; repeated unchanged tick emits null (no per-tick spam).
        var m1 = server.prepareUpdate(entityId, first, 1L, true, false);
        assertNotNull(m1);
        assertNull(server.prepareUpdate(entityId, first, 1L, true, false));
        assertTrue(client.apply(m1));
        assertTrue(client.isAllowed(entityId, first, 1L));

        // StartTracking (forceSend=true) always emits fresh message for joining player.
        var forced = server.prepareUpdate(entityId, first, 1L, true, true);
        assertNotNull(forced);
        assertTrue(forced.sequence() > m1.sequence());
        assertTrue(client.apply(forced));

        // Stale sequence and older generation are rejected.
        assertFalse(client.apply(m1));
        assertFalse(client.apply(new EntityFollowGate.Message(1, entityId, first, 0L, 999L, false)));
        assertTrue(client.isAllowed(entityId, first, 1L));

        // EntityType generation change (1 -> 2) immediately invalidates old gen=1 gate.
        assertFalse(client.isAllowed(entityId, first, 2L));
        assertEquals("STALE_ENTITY_APPROVAL_GEN", client.denyReason(entityId, first, 2L));
        var gen2 = server.prepareUpdate(entityId, first, 2L, true, false);
        assertNotNull(gen2);
        assertTrue(client.apply(gen2));
        assertTrue(client.isAllowed(entityId, first, 2L));

        // Entity ID reused by a different UUID replaces old entry safely; stale UUID remove ignored.
        var reusedMsg = server.prepareUpdate(entityId, reused, 2L, true, false);
        assertNotNull(reusedMsg);
        assertTrue(client.apply(reusedMsg));
        assertFalse(client.isAllowed(entityId, first, 2L));
        assertTrue(client.isAllowed(entityId, reused, 2L));
        client.remove(entityId, first);
        assertTrue(client.isAllowed(entityId, reused, 2L), "removing old UUID must not delete reused entity ID");

        // Terminal deny on leave/death emits allowed=false once and clears tracker.
        var deny = server.prepareDenyAndForget(entityId, reused);
        assertNotNull(deny);
        assertFalse(deny.allowed());
        assertTrue(client.apply(deny));
        assertFalse(client.isAllowed(entityId, reused, 2L));
        assertNull(server.prepareDenyAndForget(entityId, reused));
    }
}
