package dev.nire9734.epicfightposture.compat.humanoid;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class RendererDiscoverySkeletonSyncTest {
    private static final String FP = "a".repeat(64);
    @TempDir Path configDir;

    @Test
    void uploadSplitsAndReassemblesSkeletonsOutOfOrderWithinBudget() {
        Set<String> extended = Set.of("mod:boss_a", "mod:boss_b", "mod:boss_c");
        Map<String, HumanoidJointPositions> skeletons = Map.of(
                "mod:boss_a", HumanoidJointPositionsTest.upright(2.0f),
                "mod:boss_b", HumanoidJointPositionsTest.upright(1.5f),
                "mod:boss_c", HumanoidJointPositionsTest.upright(2.5f)
        );

        // Tight budget forces multiple chunks containing skeleton payloads.
        List<RendererDiscoveryUpload.Chunk<String>> chunks = RendererDiscoveryUpload.split(
                extended, Set.of(), extended, Set.of(), skeletons, s -> s, 300);
        assertTrue(chunks.size() >= 3);

        List<RendererDiscoveryUpload.Chunk<String>> reversed = new ArrayList<>(chunks);
        Collections.reverse(reversed);
        RendererDiscoveryUpload.Assembler<String> assembler = new RendererDiscoveryUpload.Assembler<>();
        UUID op = UUID.randomUUID();
        UUID nonce = UUID.randomUUID();
        RendererDiscoveryUpload.Result<String> result = null;
        for (int i = 0; i < reversed.size(); i++) {
            var c = reversed.get(i);
            assertEquals(RendererDiscoveryUpload.REPORT_FORMAT_V2, c.formatVersion());
            result = assembler.accept(op, nonce, FP, c.index(), c.count(),
                    c.inspected(), c.vanillaHumanoid(), c.extendedHumanoid(), c.vanillaSpider(),
                    c.formatVersion(), c.skeletons());
            assertEquals(i == reversed.size() - 1
                    ? RendererDiscoveryUpload.Status.COMPLETE
                    : RendererDiscoveryUpload.Status.INCOMPLETE, result.status());
        }
        assertEquals(RendererDiscoveryUpload.REPORT_FORMAT_V2, result.report().formatVersion());
        assertEquals(skeletons, result.report().skeletons());
    }

    @Test
    void uploadRejectsDuplicateMixedVersionAndOrphanSkeletons() {
        HumanoidJointPositions skel = HumanoidJointPositionsTest.upright(1.0f);
        UUID op = UUID.randomUUID();
        UUID nonce = UUID.randomUUID();

        // Duplicate skeleton key across chunks.
        RendererDiscoveryUpload.Assembler<String> dup = new RendererDiscoveryUpload.Assembler<>();
        assertEquals(RendererDiscoveryUpload.Status.INCOMPLETE,
                dup.accept(op, nonce, FP, 0, 2, List.of("m:a"), List.of(), List.of("m:a"), List.of(),
                        RendererDiscoveryUpload.REPORT_FORMAT_V2, Map.of("m:a", skel)).status());
        assertEquals(RendererDiscoveryUpload.Status.REJECTED,
                dup.accept(op, nonce, FP, 1, 2, List.of(), List.of(), List.of(), List.of(),
                        RendererDiscoveryUpload.REPORT_FORMAT_V2, Map.of("m:a", skel)).status());

        // Mixed v1/v2 chunks under the same nonce.
        RendererDiscoveryUpload.Assembler<String> mixed = new RendererDiscoveryUpload.Assembler<>();
        mixed.accept(op, nonce, FP, 0, 2, List.of("m:a"), List.of(), List.of("m:a"), List.of(),
                RendererDiscoveryUpload.REPORT_FORMAT_V1, Map.of());
        assertEquals(RendererDiscoveryUpload.Status.REJECTED,
                mixed.accept(op, nonce, FP, 1, 2, List.of(), List.of(), List.of(), List.of(),
                        RendererDiscoveryUpload.REPORT_FORMAT_V2, Map.of("m:a", skel)).status());

        // Skeleton key missing from extendedHumanoid.
        RendererDiscoveryUpload.Assembler<String> orphan = new RendererDiscoveryUpload.Assembler<>();
        assertEquals(RendererDiscoveryUpload.Status.REJECTED,
                orphan.accept(op, nonce, FP, 0, 1, List.of("m:a"), List.of("m:a"), List.of(), List.of(),
                        RendererDiscoveryUpload.REPORT_FORMAT_V2, Map.of("m:a", skel)).status());

        // Unsupported format version.
        RendererDiscoveryUpload.Assembler<String> badVer = new RendererDiscoveryUpload.Assembler<>();
        assertEquals(RendererDiscoveryUpload.Status.REJECTED,
                badVer.accept(op, nonce, FP, 0, 1, List.of(), List.of(), List.of(), List.of(),
                        99, Map.of()).status());
    }

    @Test
    void storePersistsConsensusRejectsConflictsAndRecoversOnRevoke() throws Exception {
        ResourceLocation boss = ResourceLocation.tryParse("cataclysm:boss");
        RendererDiscoveryStore.bootstrap("srv", configDir);

        UUID opA = UUID.randomUUID();
        UUID opB = UUID.randomUUID();
        HumanoidJointPositions skelA = HumanoidJointPositionsTest.upright(2.2f);
        float[] nearCoords = skelA.toFloatArray();
        nearCoords[1] += 0.005f;
        HumanoidJointPositions skelNear = new HumanoidJointPositions(nearCoords);
        HumanoidJointPositions skelConflict = HumanoidJointPositionsTest.upright(1.0f);

        assertTrue(RendererDiscoveryStore.acceptOperatorReport(
                opA, FP, Set.of(boss), Set.of(), Set.of(boss), Set.of(), Map.of(boss, skelA)).accepted());
        assertEquals(skelA, RendererDiscoveryStore.approvedSkeleton(boss));
        assertTrue(RendererDiscoveryStore.skeletonConflicts().isEmpty());

        // Within epsilon -> consensus maintained.
        assertTrue(RendererDiscoveryStore.acceptOperatorReport(
                opB, FP, Set.of(boss), Set.of(), Set.of(boss), Set.of(), Map.of(boss, skelNear)).accepted());
        assertNotNull(RendererDiscoveryStore.approvedSkeleton(boss));
        assertTrue(RendererDiscoveryStore.skeletonConflicts().isEmpty());

        // Persists across restart (schema 3).
        RendererDiscoveryStore.bootstrap("srv", configDir);
        assertNotNull(RendererDiscoveryStore.approvedSkeleton(boss));

        // Differing skeleton -> conflict, custom armature withheld.
        assertTrue(RendererDiscoveryStore.acceptOperatorReport(
                opB, FP, Set.of(boss), Set.of(), Set.of(boss), Set.of(), Map.of(boss, skelConflict)).accepted());
        assertNull(RendererDiscoveryStore.approvedSkeleton(boss));
        assertTrue(RendererDiscoveryStore.skeletonConflicts().contains(boss));
        assertEquals("SKELETON_CONFLICT",
                RendererDiscoveryReportProcessor.diagnosticSnapshot(Set.of(boss)).get(boss.toString()));

        // Missing skeleton from one OP -> conflict, custom armature withheld.
        assertTrue(RendererDiscoveryStore.acceptOperatorReport(
                opB, FP, Set.of(boss), Set.of(), Set.of(boss), Set.of(), Map.of()).accepted());
        assertNull(RendererDiscoveryStore.approvedSkeleton(boss));
        assertTrue(RendererDiscoveryStore.skeletonConflicts().contains(boss));

        // Revoking opB restores opA's valid skeleton.
        assertEquals(RendererDiscoveryStore.Revocation.REMOVED,
                RendererDiscoveryStore.revokeReport(FP + "@" + opB));
        assertEquals(skelA, RendererDiscoveryStore.approvedSkeleton(boss));
        assertTrue(RendererDiscoveryStore.skeletonConflicts().isEmpty());

        // Legacy schema-2 cache is ignored on bootstrap.
        Path cache = configDir.resolve("epicfight_posture_integration/cache/renderer-discovery.json");
        Files.writeString(cache, "{\"schema\":2,\"server_fingerprint\":\"srv\"}");
        assertTrue(RendererDiscoveryStore.bootstrap("srv", configDir).extendedHumanoid().isEmpty());
        assertNull(RendererDiscoveryStore.approvedSkeleton(boss));
    }

    @Test
    void processorValidatesDimensionsArmatureAndTriggersRefreshOnSkeletonConflict() {
        ResourceLocation boss = ResourceLocation.tryParse("cataclysm:boss");
        RendererDiscoveryStore.bootstrap("srv-proc", configDir);
        RendererDiscoveryReportProcessor.invalidateRuntimeValidation();

        UUID opA = UUID.randomUUID();
        UUID opB = UUID.randomUUID();
        HumanoidJointPositions valid = HumanoidJointPositionsTest.upright(2.22f);
        HumanoidJointPositions wrongSize = HumanoidJointPositionsTest.upright(1.0f);

        // Tampered size rejected without polluting store.
        var bad = RendererDiscoveryReportProcessor.process(
                opA, FP, Set.of(boss), Set.of(), Set.of(boss), Set.of(),
                Map.of(boss, wrongSize),
                id -> new float[]{2.5f, 4.0f},
                (id, pos) -> true,
                id -> true,
                (id, kind) -> true,
                affected -> new RendererDiscoveryRuntime.LiveRefresh(0, 0));
        assertEquals(RendererDiscoveryShared.ValidationError.INVALID_SKELETON, bad.validationError());
        assertFalse(bad.accepted());
        assertNull(RendererDiscoveryStore.approvedSkeleton(boss));

        // Armature build failure rejected.
        var badArm = RendererDiscoveryReportProcessor.process(
                opA, FP, Set.of(boss), Set.of(), Set.of(boss), Set.of(),
                Map.of(boss, valid),
                id -> new float[]{2.5f, 4.0f},
                (id, pos) -> false,
                id -> true,
                (id, kind) -> true,
                affected -> new RendererDiscoveryRuntime.LiveRefresh(0, 0));
        assertEquals(RendererDiscoveryShared.ValidationError.INVALID_SKELETON, badArm.validationError());

        // Valid report succeeds.
        int[] registerCalls = {0};
        var ok = RendererDiscoveryReportProcessor.process(
                opA, FP, Set.of(boss), Set.of(), Set.of(boss), Set.of(),
                Map.of(boss, valid),
                id -> new float[]{2.5f, 4.0f},
                (id, pos) -> true,
                id -> true,
                (id, kind) -> { registerCalls[0]++; return true; },
                affected -> new RendererDiscoveryRuntime.LiveRefresh(affected.size(), 0));
        assertTrue(ok.accepted());
        assertEquals(1, registerCalls[0]);
        assertEquals(valid, RendererDiscoveryStore.approvedSkeleton(boss));

        // Second OP submits a different valid-for-entity skeleton -> bypasses short-circuit and re-registers!
        float[] shifted = valid.toFloatArray();
        shifted[4] += 0.25f;
        HumanoidJointPositions validDifferent = new HumanoidJointPositions(shifted);
        Map<ResourceLocation, HumanoidJointPositions> conflictMap = new HashMap<>();
        conflictMap.put(boss, validDifferent);
        var conflict = RendererDiscoveryReportProcessor.process(
                opB, FP, Set.of(boss), Set.of(), Set.of(boss), Set.of(),
                conflictMap,
                id -> new float[]{2.5f, 4.0f},
                (id, pos) -> true,
                id -> true,
                (id, kind) -> { registerCalls[0]++; return true; },
                affected -> new RendererDiscoveryRuntime.LiveRefresh(affected.size(), 0));
        assertTrue(conflict.accepted());
        assertEquals(2, registerCalls[0], "conflict must re-invoke register instead of hitting no-op cache");
        assertNull(RendererDiscoveryStore.approvedSkeleton(boss));
        assertTrue(RendererDiscoveryStore.skeletonConflicts().contains(boss));
    }
}
