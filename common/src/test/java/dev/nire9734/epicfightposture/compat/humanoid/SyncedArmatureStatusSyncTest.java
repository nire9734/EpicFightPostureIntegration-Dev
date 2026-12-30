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
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Cumulative M-24 through M-31 verification covering S2C snapshot/delta/remove
 * ordering, stale revision rejection, disconnect wipe, M-30 fail-closed unsynced
 * follow, and M-31 full deformation-contract + auxiliary-joint checks.
 */
class SyncedArmatureStatusSyncTest {
    private static HumanoidArmature makeArmature(float scale, float helperShiftX) {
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
        HumanoidArmature built = HumanoidArmatureFactory.create(
                "test_built", pos.toDescriptor(new SkeletonKey("test:mob", "s")), base);
        if (helperShiftX != 0.0f) {
            // Mutate auxiliary helper joint Shoulder_R bind transform to verify M-31 detects it.
            Joint helper = built.searchJointByName("Shoulder_R");
            helper.getLocalTransform().m30 += helperShiftX;
            built.bakeOriginMatrices();
            SyncedArmatureValidator.invalidateContractCache(built);
        }
        return built;
    }

    @Test
    void s2cLifecycleHandlesSnapshotDeltaConflictRemoveStaleRevisionAndReconnect() {
        ResourceLocation boss = ResourceLocation.tryParse("cataclysm:boss");
        ResourceLocation other = ResourceLocation.tryParse("cataclysm:other");
        SyncedArmatureState server = new SyncedArmatureState();
        SyncedArmatureStatus.ClientStore client = new SyncedArmatureStatus.ClientStore();
        HumanoidJointPositions skel = HumanoidJointPositionsTest.upright(2.22f);

        // 1. Before any snapshot: unsynced & delta ignored.
        assertFalse(client.isSynced());
        var prematureDelta = server.upsertDelta(boss);
        assertFalse(client.apply(prematureDelta));
        assertFalse(client.isSynced());

        // 2. Initial full snapshot on join (non-OP or OP).
        server.recordApplied(boss, skel.canonicalHash(), skel);
        server.recordContractHash(boss, "0123456789abcdef");
        var snap1 = server.snapshotMessage();
        assertTrue(snap1.fullSnapshot());
        assertTrue(client.apply(snap1));
        assertTrue(client.isSynced());
        assertTrue(client.entry(boss).followEligible());
        assertEquals("0123456789abcdef", client.entry(boss).contractHash());
        assertNull(client.entry(other));

        // 3. Stale revision rejected.
        var stale = new SyncedArmatureStatus.Message(
                SyncedArmatureStatus.FORMAT_VERSION, false, snap1.revision(),
                List.of(SyncedArmatureStatus.Entry.remove(boss)));
        assertFalse(client.apply(stale));
        assertNotNull(client.entry(boss));

        // 4. Deferred in combat delta disables follow on client immediately.
        server.recordDeferred(boss, "canonical", "active_combat");
        assertTrue(client.apply(server.upsertDelta(boss)));
        assertFalse(client.entry(boss).followEligible());
        assertEquals(SyncedArmatureState.Status.DEFERRED_IN_COMBAT, client.entry(boss).status());

        // 5. Conflict delta keeps follow disabled.
        server.recordWithheldConflict(boss, false, "op_conflict");
        assertTrue(client.apply(server.upsertDelta(boss)));
        assertFalse(client.entry(boss).followEligible());
        assertEquals(SyncedArmatureState.Status.WITHHELD_CONFLICT, client.entry(boss).status());

        // 6. Canonical revert delta updates hash & restores canonical eligibility.
        server.recordApplied(boss, "canonical", null);
        server.recordContractHash(boss, "fedcba9876543210");
        assertTrue(client.apply(server.upsertDelta(boss)));
        assertTrue(client.entry(boss).followEligible());
        assertEquals(SyncedArmatureState.Status.CANONICAL, client.entry(boss).status());
        assertEquals("fedcba9876543210", client.entry(boss).contractHash());

        // 7. Explicit REMOVE delta on revoke/ownership loss clears client entry.
        server.clear(boss);
        assertTrue(client.apply(server.removeDelta(boss)));
        assertNull(client.entry(boss));

        // 8. Disconnect / server switch wipes client cache completely.
        client.clear();
        assertFalse(client.isSynced());
        assertEquals(0L, client.lastRevision());
        assertTrue(client.snapshot().isEmpty());

        // 9. Reconnect receives fresh snapshot even with lower revision from a new server.
        SyncedArmatureState newServer = new SyncedArmatureState();
        newServer.recordApplied(other, skel.canonicalHash(), skel);
        newServer.recordContractHash(other, "1122334455667788");
        assertTrue(client.apply(newServer.snapshotMessage()));
        assertTrue(client.isSynced());
        assertNotNull(client.entry(other));
    }

    @Test
    void s2cMessageRejectsMalformedVersionDuplicateAndExcessiveEntries() {
        ResourceLocation id = ResourceLocation.tryParse("cataclysm:boss");
        var entry = SyncedArmatureStatus.Entry.upsert(
                id, SyncedArmatureState.Status.APPLIED, "0123456789abcdef", "fedcba9876543210", 1L, true);
        assertThrows(IllegalArgumentException.class, () ->
                new SyncedArmatureStatus.Message(99, true, 1L, List.of(entry)));
        assertThrows(IllegalArgumentException.class, () ->
                new SyncedArmatureStatus.Message(1, true, 0L, List.of(entry)));
        assertThrows(IllegalArgumentException.class, () ->
                new SyncedArmatureStatus.Message(1, true, 1L, List.of(entry, entry)));
        assertThrows(IllegalArgumentException.class, () ->
                SyncedArmatureStatus.Action.fromWire(9));
        assertThrows(IllegalArgumentException.class, () ->
                SyncedArmatureStatus.statusFromWire(99));
    }

    @Test
    void m31_contractDetectsAuxiliaryJointAndInverseBindDifferencesAndCachesResult() {
        HumanoidArmature clean = makeArmature(2.22f, 0.0f);
        HumanoidArmature sameRebuilt = makeArmature(2.22f, 0.0f);
        HumanoidArmature shiftedHelper = makeArmature(2.22f, 0.15f);

        var sigClean = SyncedArmatureValidator.contractOf(clean);
        var sigSame = SyncedArmatureValidator.contractOf(sameRebuilt);
        var sigShifted = SyncedArmatureValidator.contractOf(shiftedHelper);

        assertTrue(sigClean.valid());
        assertTrue(sigSame.valid());
        assertTrue(sigShifted.valid());
        assertSame(sigClean, SyncedArmatureValidator.contractOf(clean), "contract signature must be instance-cached");

        // Rebuilt identical rig matches both contractHash and tolerance matrix check.
        assertEquals(sigClean.contractHash(), sigSame.contractHash());
        assertTrue(SyncedArmatureValidator.matchesContract(
                sameRebuilt, clean,
                SyncedArmatureValidator.DEFAULT_POS_EPSILON,
                SyncedArmatureValidator.DEFAULT_MATRIX_EPSILON));

        // Auxiliary joint Shoulder_R difference MUST be caught by both contractHash and matchesContract!
        assertEquals(sigClean.hierarchyHash(), sigShifted.hierarchyHash());
        assertNotEquals(sigClean.contractHash(), sigShifted.contractHash());
        assertFalse(SyncedArmatureValidator.matchesContract(
                shiftedHelper, clean,
                SyncedArmatureValidator.DEFAULT_POS_EPSILON,
                SyncedArmatureValidator.DEFAULT_MATRIX_EPSILON));

        // Inverse-bind matrix difference (toOrigin) alone MUST also be caught!
        HumanoidArmature tamperedInv = makeArmature(2.22f, 0.0f);
        tamperedInv.searchJointByName("Head").getToOrigin().m31 += 0.25f;
        SyncedArmatureValidator.invalidateContractCache(tamperedInv);
        assertNotEquals(sigClean.contractHash(), SyncedArmatureValidator.contractOf(tamperedInv).contractHash());
        assertFalse(SyncedArmatureValidator.matchesContract(
                tamperedInv, clean,
                SyncedArmatureValidator.DEFAULT_POS_EPSILON,
                SyncedArmatureValidator.DEFAULT_MATRIX_EPSILON));

        // Cached comparison returns exact result on subsequent calls.
        assertTrue(SyncedArmatureValidator.matchesCachedContractHash(sameRebuilt, "k1", sigClean.contractHash()));
        assertTrue(SyncedArmatureValidator.matchesCachedContractHash(sameRebuilt, "k1", sigClean.contractHash()));
        assertFalse(SyncedArmatureValidator.matchesCachedContractHash(shiftedHelper, "k1", sigClean.contractHash()));
    }

    @Test
    void largeMaxEntriesSnapshotSplitsUnderFrameBudgetAndReassembles() {
        SyncedArmatureState server = new SyncedArmatureState();
        HumanoidJointPositions skel = HumanoidJointPositionsTest.upright(2.0f);
        for (int i = 0; i < SyncedArmatureStatus.MAX_ENTRIES; i++) {
            ResourceLocation id = ResourceLocation.tryParse("bigpack:humanoid_entity_" + i);
            server.recordApplied(id, skel.canonicalHash(), skel);
            server.recordContractHash(id, "0123456789abcdef");
        }
        var chunks = server.snapshotMessages();
        assertTrue(chunks.size() > 1, "2048 entries must split into multiple packets");
        assertTrue(chunks.get(0).fullSnapshot());
        long prevRev = 0L;
        SyncedArmatureStatus.ClientStore client = new SyncedArmatureStatus.ClientStore();
        for (int i = 0; i < chunks.size(); i++) {
            var chunk = chunks.get(i);
            if (i > 0) assertFalse(chunk.fullSnapshot());
            assertTrue(chunk.revision() > prevRev);
            prevRev = chunk.revision();
            int estBytes = chunk.entries().stream().mapToInt(SyncedArmatureStatus::estimateEntryBytes).sum();
            assertTrue(estBytes <= SyncedArmatureStatus.SNAPSHOT_CHUNK_BUDGET_BYTES,
                    "chunk bytes " + estBytes + " exceeded budget");
            assertTrue(client.apply(chunk));
        }
        assertTrue(client.isSynced());
        assertEquals(SyncedArmatureStatus.MAX_ENTRIES, client.snapshot().size());
        // Future delta after split snapshot must strictly advance beyond the last chunk revision.
        ResourceLocation probe = ResourceLocation.tryParse("bigpack:humanoid_entity_0");
        server.recordWithheldConflict(probe, false, "late_conflict");
        var delta = server.upsertDelta(probe);
        assertTrue(delta.revision() > prevRev);
        assertTrue(client.apply(delta));
        assertFalse(client.entry(probe).followEligible());
    }

    @Test
    void comparisonCacheInvalidatesWhenExpectedArmatureInstanceChanges() {
        HumanoidArmature live = makeArmature(2.22f, 0.0f);
        HumanoidArmature expectedSame = makeArmature(2.22f, 0.0f);
        HumanoidArmature expectedReplaced = makeArmature(1.0f, 0.0f);

        // Same key, identical instance -> true.
        assertTrue(SyncedArmatureValidator.matchesCachedContract(live, expectedSame, "same-key"));
        // Same key, replaced expected Armature instance -> MUST invalidate and return false!
        assertFalse(SyncedArmatureValidator.matchesCachedContract(live, expectedReplaced, "same-key"));
    }

    @Test
    void provesEntityTypeSyncAloneDivergesWhenServerHoldsOldRigAndClientHoldsNewRig() {
        ResourceLocation boss = ResourceLocation.tryParse("cataclysm:boss");
        HumanoidArmature oldRig = makeArmature(1.8f, 0.0f);
        HumanoidArmature newRig = makeArmature(2.22f, 0.0f);
        String newContract = SyncedArmatureValidator.contractOf(newRig).contractHash();

        SyncedArmatureState server = new SyncedArmatureState();
        SyncedArmatureStatus.ClientStore client = new SyncedArmatureStatus.ClientStore();
        server.recordApplied(boss, HumanoidJointPositionsTest.upright(2.22f).canonicalHash(),
                HumanoidJointPositionsTest.upright(2.22f));
        server.recordContractHash(boss, newContract);
        assertTrue(client.apply(server.snapshotMessage()));

        // Same entity UUID: Server still holds oldRig (e.g. pre-update entity),
        // Client holds newRig matching the latest EntityType S2C contract.
        boolean serverMatches = SyncedArmatureValidator.matchesContract(
                oldRig, newRig,
                SyncedArmatureValidator.DEFAULT_POS_EPSILON,
                SyncedArmatureValidator.DEFAULT_MATRIX_EPSILON);
        boolean clientMatches = SyncedArmatureValidator.matchesCachedContractHash(
                newRig, "remote-test", client.entry(boss).contractHash());

        var serverDecision = server.evaluateFollow(boss, true, true, serverMatches);
        assertFalse(serverDecision.allowed(), "Server correctly pauses follow on stale oldRig entity");
        assertEquals(SyncedArmatureState.EntityRole.STALE_EXISTING, serverDecision.role());
        assertTrue(client.entry(boss).followEligible() && clientMatches,
                "Client sees EntityType=APPLIED and newRig==contractHash, so without per-entity pause bit Client allows follow!");
    }
}
