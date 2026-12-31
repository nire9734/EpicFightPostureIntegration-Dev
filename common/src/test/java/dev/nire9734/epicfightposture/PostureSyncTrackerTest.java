package dev.nire9734.epicfightposture;

import dev.nire9734.epicfightposture.client.ClientPostureStore;
import dev.nire9734.epicfightposture.compat.humanoid.RendererDiscoveryReportProcessor;
import dev.nire9734.epicfightposture.compat.humanoid.RendererDiscoveryRuntime;
import dev.nire9734.epicfightposture.compat.humanoid.RendererDiscoverySessions;
import dev.nire9734.epicfightposture.compat.humanoid.RendererDiscoveryStore;
import dev.nire9734.epicfightposture.compat.humanoid.RendererDiscoveryUpload;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unified regression tests for C-07 (stale Posture HUD after revocation) and
 * C-08 (missing initial Posture sync when StartTracking precedes approval),
 * compiled and executed identically on both Forge 1.20.1 and NeoForge 1.21.1.
 */
class PostureSyncTrackerTest {
    private static final String FP = "c".repeat(64);
    private static final PostureSyncTracker.Snapshot PRISTINE = new PostureSyncTracker.Snapshot(100.0F, 100.0F, false);
    private static final PostureSyncTracker.Snapshot DAMAGED = new PostureSyncTracker.Snapshot(65.0F, 100.0F, false);

    private record Sent(String scope, String entity, String player,
                        PostureSyncTracker.Snapshot snapshot, boolean present) {}

    @TempDir Path configDir;

    @Test
    void undamagedStartTrackingOnlyMobClearsOnRevocationAndSurvivesPeriodicSync_C07() {
        PostureSyncTracker<String, String> tracker = new PostureSyncTracker<>();
        List<Sent> sent = new ArrayList<>();

        // Normal undamaged mob primed only via StartTracking.
        assertTrue(tracker.onStartTracking("monstrosity", "playerA", PRISTINE,
                (e, p, s, pr) -> sent.add(new Sent("player", e, p, s, pr))));
        assertEquals(PostureSyncTracker.LifecycleState.PRISTINE_SYNCED, tracker.stateOf("monstrosity"));
        assertEquals(1, sent.size());
        assertTrue(sent.get(0).present());

        // Periodic ticks return null (no active Posture damage) -> MUST NOT wipe pristine HUD!
        assertFalse(tracker.syncPeriodic("monstrosity", null,
                (e, s, pr) -> sent.add(new Sent("track", e, null, s, pr))));
        assertEquals(1, sent.size());
        assertEquals(PostureSyncTracker.LifecycleState.PRISTINE_SYNCED, tracker.stateOf("monstrosity"));

        // Explicit removal (revoke / quarantine) MUST send present=false even though lastBroadcast is null.
        assertTrue(tracker.removeIfTracked("monstrosity",
                (e, s, pr) -> sent.add(new Sent("track", e, null, s, pr))));
        assertEquals(2, sent.size());
        assertEquals("track", sent.get(1).scope());
        assertFalse(sent.get(1).present());
        assertEquals(PostureSyncTracker.LifecycleState.UNTRACKED, tracker.stateOf("monstrosity"));
    }

    @Test
    void damagedMobClearsOnRevocationAndOnPeriodicIneligibility_C07() {
        PostureSyncTracker<String, String> tracker = new PostureSyncTracker<>();
        List<Sent> sent = new ArrayList<>();

        assertTrue(tracker.syncIfChanged("ignis", DAMAGED,
                (e, s, pr) -> sent.add(new Sent("track", e, null, s, pr))));
        assertEquals(PostureSyncTracker.LifecycleState.ACTIVE_SYNCED, tracker.stateOf("ignis"));

        // Becoming ineligible on periodic sync sends present=false and clears state.
        assertTrue(tracker.syncPeriodic("ignis", null,
                (e, s, pr) -> sent.add(new Sent("track", e, null, s, pr))));
        assertEquals(2, sent.size());
        assertFalse(sent.get(1).present());
        assertEquals(DAMAGED, sent.get(1).snapshot());
        assertEquals(PostureSyncTracker.LifecycleState.UNTRACKED, tracker.stateOf("ignis"));

        // Re-damage and remove explicitly via forceRemoveTracking.
        assertTrue(tracker.syncIfChanged("ignis", DAMAGED,
                (e, s, pr) -> sent.add(new Sent("track", e, null, s, pr))));
        tracker.forceRemoveTracking("ignis",
                (e, s, pr) -> sent.add(new Sent("track", e, null, s, pr)));
        assertFalse(sent.get(sent.size() - 1).present());
        assertEquals(PostureSyncTracker.LifecycleState.UNTRACKED, tracker.stateOf("ignis"));
    }

    @Test
    void forceRemoveTrackingSendsRemovalEvenWhenLastStateIsUnregistered_C07() {
        PostureSyncTracker<String, String> tracker = new PostureSyncTracker<>();
        List<Sent> sent = new ArrayList<>();

        // Simulate a mob primed before tracker state existed (LAST == null).
        assertEquals(PostureSyncTracker.LifecycleState.UNTRACKED, tracker.stateOf("saved_mob"));
        assertFalse(tracker.removeIfTracked("saved_mob",
                (e, s, pr) -> sent.add(new Sent("track", e, null, s, pr))));
        assertTrue(sent.isEmpty());

        // Final approval withdrawal unconditionally clears client HUDs.
        tracker.forceRemoveTracking("saved_mob",
                (e, s, pr) -> sent.add(new Sent("track", e, null, s, pr)));
        assertEquals(1, sent.size());
        assertFalse(sent.get(0).present());
        assertEquals(PostureSyncTracker.Snapshot.REMOVAL, sent.get(0).snapshot());
    }

    @Test
    void startTrackingBeforeApprovalRecoversOnReapprovalEvenWithIdenticalSnapshot_C08() {
        PostureSyncTracker<String, String> tracker = new PostureSyncTracker<>();
        List<Sent> sent = new ArrayList<>();

        // StartTracking runs while unapproved (snapshot == null) -> nothing sent.
        assertFalse(tracker.onStartTracking("maledictus", "playerA", null,
                (e, p, s, pr) -> sent.add(new Sent("player", e, p, s, pr))));
        assertTrue(sent.isEmpty());

        // Re-approval triggers forceResyncTracking (even for SKIPPED already-initialized EFPI patch).
        assertTrue(tracker.forceResyncTracking("maledictus", PRISTINE,
                (e, s, pr) -> sent.add(new Sent("track", e, null, s, pr))));
        assertEquals(1, sent.size());
        assertTrue(sent.get(0).present());
        assertEquals(PRISTINE, sent.get(0).snapshot());

        // Normal syncIfChanged(PRISTINE) suppresses identical duplicate snapshot.
        assertFalse(tracker.syncIfChanged("maledictus", PRISTINE,
                PostureSyncTracker.BroadcastKind.PRISTINE,
                (e, s, pr) -> sent.add(new Sent("track", e, null, s, pr))));
        assertEquals(1, sent.size());

        // Approval transition forceResyncTracking MUST send even when values match lastBroadcast.
        assertTrue(tracker.forceResyncTracking("maledictus", PRISTINE,
                (e, s, pr) -> sent.add(new Sent("track", e, null, s, pr))));
        assertEquals(2, sent.size());
        assertTrue(sent.get(1).present());
        assertEquals(PRISTINE, sent.get(1).snapshot());
    }

    @Test
    void multiplePlayersTrackingOrderNeverSuppressesOtherPlayersOrBroadcasts() {
        PostureSyncTracker<String, String> tracker = new PostureSyncTracker<>();
        List<Sent> sent = new ArrayList<>();

        // Player A tracks while approved (pristine) -> does NOT poison lastBroadcast.
        assertTrue(tracker.onStartTracking("mob", "playerA", PRISTINE,
                (e, p, s, pr) -> sent.add(new Sent("player", e, p, s, pr))));
        assertTrue(tracker.hasPrimedPlayer("mob", "playerA"));

        // Player B starts tracking while temporarily unapproved (snapshot == null) -> A unaffected.
        assertFalse(tracker.onStartTracking("mob", "playerB", null,
                (e, p, s, pr) -> sent.add(new Sent("player", e, p, s, pr))));
        assertTrue(tracker.hasPrimedPlayer("mob", "playerA"));
        assertFalse(tracker.hasPrimedPlayer("mob", "playerB"));

        // Player B tracks again after approval -> receives pristine snapshot independently.
        assertTrue(tracker.onStartTracking("mob", "playerB", PRISTINE,
                (e, p, s, pr) -> sent.add(new Sent("player", e, p, s, pr))));
        assertEquals(2, sent.size());

        // If Player A re-tracks during revocation, only Player A receives removal.
        assertFalse(tracker.onStartTracking("mob", "playerA", null,
                (e, p, s, pr) -> sent.add(new Sent("player", e, p, s, pr))));
        assertEquals(3, sent.size());
        assertEquals("playerA", sent.get(2).player());
        assertFalse(sent.get(2).present());
        assertTrue(tracker.hasPrimedPlayer("mob", "playerB"));

        // Initial broadcast matching PRISTINE still fires because StartTracking never set lastBroadcast.
        assertTrue(tracker.syncIfChanged("mob", PRISTINE,
                (e, s, pr) -> sent.add(new Sent("track", e, null, s, pr))));
        assertEquals(4, sent.size());
        assertEquals("track", sent.get(3).scope());
        assertTrue(sent.get(3).present());
    }

    @Test
    void ineligibleForeignQuarantinedAndDeferredEntitiesAreNeverResynced() {
        PostureSyncTracker<String, String> tracker = new PostureSyncTracker<>();
        List<Sent> sent = new ArrayList<>();

        // Foreign patch / quarantined / deferred callers pass null snapshot -> zero packets sent.
        assertFalse(tracker.forceResyncTracking("foreign_mob", null,
                (e, s, pr) -> sent.add(new Sent("track", e, null, s, pr))));
        assertFalse(tracker.forceResyncTracking("quarantined_mob", null,
                (e, s, pr) -> sent.add(new Sent("track", e, null, s, pr))));
        assertFalse(tracker.forceResyncTracking("deferred_mob", null,
                (e, s, pr) -> sent.add(new Sent("track", e, null, s, pr))));
        assertTrue(sent.isEmpty());
        assertEquals(PostureSyncTracker.LifecycleState.UNTRACKED, tracker.stateOf("foreign_mob"));
    }

    @Test
    void entityLeaveForgetAndClearDropAllTrackingStateWithoutResidualEntries() {
        PostureSyncTracker<String, String> tracker = new PostureSyncTracker<>();
        List<Sent> sent = new ArrayList<>();

        tracker.onStartTracking("mobA", "playerA", PRISTINE,
                (e, p, s, pr) -> sent.add(new Sent("player", e, p, s, pr)));
        tracker.syncIfChanged("mobB", DAMAGED,
                (e, s, pr) -> sent.add(new Sent("track", e, null, s, pr)));

        tracker.forget("mobA");
        assertEquals(PostureSyncTracker.LifecycleState.UNTRACKED, tracker.stateOf("mobA"));
        assertEquals(PostureSyncTracker.LifecycleState.ACTIVE_SYNCED, tracker.stateOf("mobB"));

        tracker.clear();
        assertEquals(PostureSyncTracker.LifecycleState.UNTRACKED, tracker.stateOf("mobB"));
        // After clear(), removeIfTracked does not emit stale removal packets.
        assertFalse(tracker.removeIfTracked("mobB",
                (e, s, pr) -> sent.add(new Sent("track", e, null, s, pr))));
        assertEquals(2, sent.size());
    }

    @Test
    void forceResyncPristineSurvivesPeriodicTicksAndClearsOnRevocation_C09() {
        PostureSyncTracker<String, String> tracker = new PostureSyncTracker<>();
        List<Sent> sent = new ArrayList<>();

        // 1. StartTracking while unapproved.
        assertFalse(tracker.onStartTracking("maledictus", "playerA", null,
                (e, p, s, pr) -> sent.add(new Sent("player", e, p, s, pr))));
        assertTrue(sent.isEmpty());

        // 2. Re-approval pushes pristine initial snapshot (undamaged eligible mob).
        assertTrue(tracker.forceResyncTracking("maledictus", PRISTINE,
                (e, s, pr) -> sent.add(new Sent("track", e, null, s, pr))));
        assertEquals(1, sent.size());
        assertTrue(sent.get(0).present());

        // 3. Multiple periodic ticks with activeSnapshot == null (still eligible, just undamaged).
        for (int i = 0; i < 5; i++) {
            assertFalse(tracker.syncPeriodic("maledictus", null,
                    (e, s, pr) -> sent.add(new Sent("track", e, null, s, pr))),
                    "C-09: periodic sync must NOT erase pristine HUD restored by forceResyncTracking");
        }
        // 4. HUD kept, zero present=false emitted.
        assertEquals(1, sent.size());
        assertTrue(sent.stream().allMatch(Sent::present));

        // 5. Final revocation clears HUD reliably.
        tracker.forceRemoveTracking("maledictus",
                (e, s, pr) -> sent.add(new Sent("track", e, null, s, pr)));
        assertEquals(2, sent.size());
        assertFalse(sent.get(1).present());
        assertEquals(PostureSyncTracker.LifecycleState.UNTRACKED, tracker.stateOf("maledictus"));
    }

    @Test
    void syncInitialNowPristineSurvivesPeriodicTicks_C09() {
        PostureSyncTracker<String, String> tracker = new PostureSyncTracker<>();
        List<Sent> sent = new ArrayList<>();

        // Pristine initial broadcast via syncInitialNow (e.g. dynamic late attach).
        assertTrue(tracker.syncIfChanged("monstrosity", PRISTINE,
                PostureSyncTracker.BroadcastKind.PRISTINE,
                (e, s, pr) -> sent.add(new Sent("track", e, null, s, pr))));
        assertEquals(1, sent.size());
        assertTrue(sent.get(0).present());

        // Duplicate pristine push suppressed while active state is absent.
        assertFalse(tracker.syncIfChanged("monstrosity", PRISTINE,
                PostureSyncTracker.BroadcastKind.PRISTINE,
                (e, s, pr) -> sent.add(new Sent("track", e, null, s, pr))));

        for (int i = 0; i < 5; i++) {
            assertFalse(tracker.syncPeriodic("monstrosity", null, () -> true,
                    (e, s, pr) -> sent.add(new Sent("track", e, null, s, pr))),
                    "C-09: periodic sync must NOT erase pristine HUD sent by syncInitialNow");
        }
        assertEquals(1, sent.size());

        // When eligibility is later lost, periodic sync clears the pristine HUD.
        assertTrue(tracker.syncPeriodic("monstrosity", null, () -> false,
                (e, s, pr) -> sent.add(new Sent("track", e, null, s, pr))));
        assertEquals(2, sent.size());
        assertFalse(sent.get(1).present());
        assertEquals(PostureSyncTracker.LifecycleState.UNTRACKED, tracker.stateOf("monstrosity"));
    }

    @Test
    void syncPeriodicSkipsEligibilityCheckForUntrackedMobsAndNeverLetsPristineOverrideActive_C09() {
        PostureSyncTracker<String, String> tracker = new PostureSyncTracker<>();
        List<Sent> sent = new ArrayList<>();
        int[] checks = {0};

        // Untracked mob incurs zero eligibility checks.
        assertFalse(tracker.syncPeriodic("sheep", null, () -> { checks[0]++; return false; },
                (e, s, pr) -> sent.add(new Sent("track", e, null, s, pr))));
        assertEquals(0, checks[0]);

        // Pristine -> active transition -> pristine must NOT overwrite active bar.
        assertTrue(tracker.forceResyncTracking("ignis", PRISTINE,
                PostureSyncTracker.BroadcastKind.PRISTINE,
                (e, s, pr) -> sent.add(new Sent("track", e, null, s, pr))));
        assertTrue(tracker.syncIfChanged("ignis", DAMAGED,
                PostureSyncTracker.BroadcastKind.ACTIVE,
                (e, s, pr) -> sent.add(new Sent("track", e, null, s, pr))));
        assertEquals(PostureSyncTracker.LifecycleState.ACTIVE_SYNCED, tracker.stateOf("ignis"));
        assertFalse(tracker.syncIfChanged("ignis", PRISTINE,
                PostureSyncTracker.BroadcastKind.PRISTINE,
                (e, s, pr) -> sent.add(new Sent("track", e, null, s, pr))));

        // Active state expiring to null clears the HUD even while entity stays eligible.
        assertTrue(tracker.syncPeriodic("ignis", null, () -> true,
                (e, s, pr) -> sent.add(new Sent("track", e, null, s, pr))));
        assertFalse(sent.get(sent.size() - 1).present());
        assertEquals(PostureSyncTracker.LifecycleState.UNTRACKED, tracker.stateOf("ignis"));
    }

    @Test
    void shouldResyncExistingPatchGuardsForeignUninitializedQuarantinedAndDeferred_C10() {
        // Only the exact fully eligible EFPI-owned initialized state passes.
        assertTrue(PostureSyncTracker.shouldResyncExistingPatch(true, true, true, true, true, false, false));
        assertFalse(PostureSyncTracker.shouldResyncExistingPatch(false, true, true, true, true, false, false));
        assertFalse(PostureSyncTracker.shouldResyncExistingPatch(true, false, true, true, true, false, false));
        assertFalse(PostureSyncTracker.shouldResyncExistingPatch(true, true, false, true, true, false, false));
        assertFalse(PostureSyncTracker.shouldResyncExistingPatch(true, true, true, false, true, false, false));
        assertFalse(PostureSyncTracker.shouldResyncExistingPatch(true, true, true, true, false, false, false));
        assertFalse(PostureSyncTracker.shouldResyncExistingPatch(true, true, true, true, true, true, false));
        assertFalse(PostureSyncTracker.shouldResyncExistingPatch(true, true, true, true, true, false, true));
    }

    @Test
    void reportUpdateAndConflictWithdrawTargetAndClearStaleHud_C10() {
        RendererDiscoveryStore.bootstrap("srv-c10", configDir);
        RendererDiscoveryReportProcessor.invalidateRuntimeValidation();

        ResourceLocation maledictus = ResourceLocation.tryParse("cataclysm:maledictus");
        UUID opA = UUID.randomUUID();
        UUID opB = UUID.randomUUID();
        RendererDiscoverySessions sessions = new RendererDiscoverySessions();
        RendererDiscoveryUpload.Assembler<ResourceLocation> uploads = new RendererDiscoveryUpload.Assembler<>();
        PostureSyncTracker<String, String> tracker = new PostureSyncTracker<>();
        List<Sent> sent = new ArrayList<>();

        // Initial approval by OP A.
        RendererDiscoveryReportProcessor.process(opA, FP, Set.of(maledictus), Set.of(),
                Set.of(maledictus), Set.of(), id -> true, (id, kind) -> true,
                ids -> new RendererDiscoveryRuntime.LiveRefresh(0, 0));
        assertTrue(tracker.forceResyncTracking("mal_c10", PRISTINE,
                PostureSyncTracker.BroadcastKind.PRISTINE,
                (e, s, pr) -> sent.add(new Sent("track", e, null, s, pr))));

        // OP B reports the same entity as unsupported -> CONFLICT withdraws it via shared withdrawnTargets().
        var beforeConflict = RendererDiscoveryStore.pendingTargets();
        RendererDiscoveryReportProcessor.process(opB, FP, Set.of(maledictus), Set.of(),
                Set.of(), Set.of(), id -> true, (id, kind) -> true,
                ids -> new RendererDiscoveryRuntime.LiveRefresh(0, 0));
        Set<ResourceLocation> withdrawnOnConflict = withdrawnAll(beforeConflict, RendererDiscoveryStore.pendingTargets());
        assertEquals(Set.of(maledictus), withdrawnOnConflict);
        tracker.forceRemoveTracking("mal_c10",
                (e, s, pr) -> sent.add(new Sent("track", e, null, s, pr)));
        assertFalse(sent.get(sent.size() - 1).present());
        assertEquals(PostureSyncTracker.LifecycleState.UNTRACKED, tracker.stateOf("mal_c10"));

        // Revoking OP B restores OP A's approval -> resync survives periodic ticks (C-09 + C-10).
        assertEquals(RendererDiscoveryStore.Revocation.REMOVED,
                RendererDiscoveryReportProcessor.revoke(FP + "@" + opB, sessions, uploads,
                        (id, kind) -> true, ids -> new RendererDiscoveryRuntime.LiveRefresh(0, 0)).status());
        assertTrue(RendererDiscoveryStore.isRuntimeApproved(maledictus, RendererDiscoveryRuntime.Kind.EXTENDED_HUMANOID));
        assertTrue(tracker.forceResyncTracking("mal_c10", PRISTINE,
                PostureSyncTracker.BroadcastKind.PRISTINE,
                (e, s, pr) -> sent.add(new Sent("track", e, null, s, pr))));
        assertFalse(tracker.syncPeriodic("mal_c10", null, () -> true,
                (e, s, pr) -> sent.add(new Sent("track", e, null, s, pr))));

        // OP A updates its own report to unsupported -> withdrawn & cleared immediately.
        var beforeUpdate = RendererDiscoveryStore.pendingTargets();
        RendererDiscoveryReportProcessor.process(opA, FP, Set.of(maledictus), Set.of(),
                Set.of(), Set.of(), id -> true, (id, kind) -> true,
                ids -> new RendererDiscoveryRuntime.LiveRefresh(0, 0));
        assertEquals(Set.of(maledictus), withdrawnAll(beforeUpdate, RendererDiscoveryStore.pendingTargets()));
        tracker.forceRemoveTracking("mal_c10",
                (e, s, pr) -> sent.add(new Sent("track", e, null, s, pr)));
        assertFalse(sent.get(sent.size() - 1).present());
    }

    @Test
    void removalSnapshotIntegratesCleanlyWithClientPostureStore_C10() {
        ClientPostureStore.clear();
        int entityId = 4242;
        UUID uuid = UUID.randomUUID();
        ClientPostureStore.update(entityId, uuid, PRISTINE.current(), PRISTINE.max(), PRISTINE.broken());
        assertNotNull(ClientPostureStore.get(entityId, uuid));

        // Both Forge PostureSyncPacket.handle and NeoForgePostureNetworking.receiveOnClient
        // call ClientPostureStore.remove(id, uuid) whenever present == false, ignoring REMOVAL values.
        PostureSyncTracker<String, String> tracker = new PostureSyncTracker<>();
        tracker.forceRemoveTracking("saved_mob", (e, snapshot, present) -> {
            assertEquals(PostureSyncTracker.Snapshot.REMOVAL, snapshot);
            assertFalse(present);
            if (!present) {
                ClientPostureStore.remove(entityId, uuid);
            }
        });
        assertNull(ClientPostureStore.get(entityId, uuid));
        ClientPostureStore.clear();
    }

    @Test
    void checkTrackedEligibilityHandlesTickFalsePristineAndRegeneratedContracts_C11() {
        PostureSyncTracker<String, String> tracker = new PostureSyncTracker<>();
        List<Sent> sent = new ArrayList<>();
        int[] checks = {0};

        // 1. Untracked mob when ENGINE.tick() == false -> zero eligibility checks, zero packets.
        assertFalse(tracker.checkTrackedEligibility("untracked", () -> { checks[0]++; return false; },
                (e, s, pr) -> sent.add(new Sent("track", e, null, s, pr))));
        assertEquals(0, checks[0]);
        assertTrue(sent.isEmpty());

        // 2. Pristine tracked mob when ENGINE.tick() == false:
        //    eligible -> preserved; ineligible (blacklist/patch loss/quarantine) -> cleared.
        assertTrue(tracker.forceResyncTracking("pristine_mob", PRISTINE,
                PostureSyncTracker.BroadcastKind.PRISTINE,
                (e, s, pr) -> sent.add(new Sent("track", e, null, s, pr))));
        assertFalse(tracker.checkTrackedEligibility("pristine_mob", () -> { checks[0]++; return true; },
                (e, s, pr) -> sent.add(new Sent("track", e, null, s, pr))));
        assertEquals(1, checks[0]);
        assertEquals(1, sent.size());
        assertTrue(tracker.checkTrackedEligibility("pristine_mob", () -> { checks[0]++; return false; },
                (e, s, pr) -> sent.add(new Sent("track", e, null, s, pr))));
        assertEquals(2, sent.size());
        assertFalse(sent.get(1).present());
        assertEquals(PostureSyncTracker.LifecycleState.UNTRACKED, tracker.stateOf("pristine_mob"));

        // 3. Fully-regenerated mob (PostureEngine.tick() line 320 contract):
        //    final full ACTIVE snapshot sent, state disposed -> tick() returns false.
        //    While still eligible, full bar MUST be preserved (never erased!).
        assertTrue(tracker.syncIfChanged("regen_mob", PRISTINE,
                PostureSyncTracker.BroadcastKind.ACTIVE,
                (e, s, pr) -> sent.add(new Sent("track", e, null, s, pr))));
        assertFalse(tracker.checkTrackedEligibility("regen_mob", () -> true,
                (e, s, pr) -> sent.add(new Sent("track", e, null, s, pr))));
        assertEquals(3, sent.size());
        assertEquals(PostureSyncTracker.LifecycleState.ACTIVE_SYNCED, tracker.stateOf("regen_mob"));

        //    Once eligibility is lost, full bar is cleared reliably.
        assertTrue(tracker.checkTrackedEligibility("regen_mob", () -> false,
                (e, s, pr) -> sent.add(new Sent("track", e, null, s, pr))));
        assertEquals(4, sent.size());
        assertFalse(sent.get(3).present());
        assertEquals(PostureSyncTracker.LifecycleState.UNTRACKED, tracker.stateOf("regen_mob"));
    }

    @Test
    void partialRevokePreservesHudWhileFinalRevokeAndDeferredRecoverySyncAccurately() {
        RendererDiscoveryStore.bootstrap("srv-lifecycle", configDir);
        RendererDiscoveryReportProcessor.invalidateRuntimeValidation();

        ResourceLocation maledictus = ResourceLocation.tryParse("cataclysm:maledictus");
        UUID opA = UUID.randomUUID();
        UUID opB = UUID.randomUUID();
        RendererDiscoverySessions sessions = new RendererDiscoverySessions();
        RendererDiscoveryUpload.Assembler<ResourceLocation> uploads = new RendererDiscoveryUpload.Assembler<>();
        PostureSyncTracker<String, String> tracker = new PostureSyncTracker<>();
        List<Sent> sent = new ArrayList<>();

        // Initial approval from OP A and OP B.
        RendererDiscoveryReportProcessor.process(opA, FP, Set.of(maledictus), Set.of(),
                Set.of(maledictus), Set.of(), id -> true, (id, kind) -> true,
                ids -> new RendererDiscoveryRuntime.LiveRefresh(0, 0));
        RendererDiscoveryReportProcessor.process(opB, FP, Set.of(maledictus), Set.of(),
                Set.of(maledictus), Set.of(), id -> true, (id, kind) -> true,
                ids -> new RendererDiscoveryRuntime.LiveRefresh(0, 0));

        tracker.onStartTracking("mal_1", "viewer", PRISTINE,
                (e, p, s, pr) -> sent.add(new Sent("player", e, p, s, pr)));

        // Partial revoke (OP A only): OP B still approves -> withdrawn set MUST be empty!
        var prevPartial = RendererDiscoveryStore.pendingTargets();
        assertEquals(RendererDiscoveryStore.Revocation.REMOVED,
                RendererDiscoveryReportProcessor.revoke(FP + "@" + opA, sessions, uploads,
                        (id, kind) -> true, ids -> new RendererDiscoveryRuntime.LiveRefresh(0, 0)).status());
        Set<ResourceLocation> withdrawnPartial = withdrawnAll(prevPartial, RendererDiscoveryStore.pendingTargets());
        assertTrue(withdrawnPartial.isEmpty());
        assertEquals(PostureSyncTracker.LifecycleState.PRISTINE_SYNCED, tracker.stateOf("mal_1"));

        // Final revoke (OP B): withdrawn set contains maledictus -> forceRemoveTracking clears HUD!
        var prevFinal = RendererDiscoveryStore.pendingTargets();
        assertEquals(RendererDiscoveryStore.Revocation.REMOVED,
                RendererDiscoveryReportProcessor.revoke(FP + "@" + opB, sessions, uploads,
                        (id, kind) -> true, ids -> new RendererDiscoveryRuntime.LiveRefresh(0, 0)).status());
        Set<ResourceLocation> withdrawnFinal = withdrawnAll(prevFinal, RendererDiscoveryStore.pendingTargets());
        assertEquals(Set.of(maledictus), withdrawnFinal);
        for (ResourceLocation ignored : withdrawnFinal) {
            tracker.forceRemoveTracking("mal_1",
                    (e, s, pr) -> sent.add(new Sent("track", e, null, s, pr)));
        }
        assertFalse(sent.get(sent.size() - 1).present());
        assertEquals(PostureSyncTracker.LifecycleState.UNTRACKED, tracker.stateOf("mal_1"));

        // StartTracking runs while revoked -> nothing sent.
        assertFalse(tracker.onStartTracking("mal_1", "viewer", null,
                (e, p, s, pr) -> sent.add(new Sent("player", e, p, s, pr))));

        // Re-approval while combat deferred -> NOT resynced until combat ends.
        boolean[] inCombat = {true};
        RendererDiscoveryReportProcessor.process(opA, FP, Set.of(maledictus), Set.of(),
                Set.of(maledictus), Set.of(), id -> true, (id, kind) -> true,
                ids -> {
                    if (!inCombat[0]) {
                        tracker.forceResyncTracking("mal_1", PRISTINE,
                                (e, s, pr) -> sent.add(new Sent("track", e, null, s, pr)));
                    }
                    return new RendererDiscoveryRuntime.LiveRefresh(0, 0);
                });
        assertEquals(PostureSyncTracker.LifecycleState.UNTRACKED, tracker.stateOf("mal_1"));

        // Combat ends -> deferred update resolves -> forceResyncTracking pushes PRISTINE immediately.
        inCombat[0] = false;
        tracker.forceResyncTracking("mal_1", PRISTINE,
                (e, s, pr) -> sent.add(new Sent("track", e, null, s, pr)));
        assertTrue(sent.get(sent.size() - 1).present());
        assertEquals(PRISTINE, sent.get(sent.size() - 1).snapshot());
        assertEquals(PostureSyncTracker.LifecycleState.PRISTINE_SYNCED, tracker.stateOf("mal_1"));
        // Verify C-09: deferred recovery pristine bar survives subsequent periodic ticks!
        assertFalse(tracker.syncPeriodic("mal_1", null, () -> true,
                (e, s, pr) -> sent.add(new Sent("track", e, null, s, pr))));
    }

    private static Set<ResourceLocation> withdrawnAll(
            RendererDiscoveryStore.ActiveTargets previous,
            RendererDiscoveryStore.ActiveTargets current) {
        Set<ResourceLocation> prevAll = new HashSet<>();
        prevAll.addAll(previous.vanillaHumanoid());
        prevAll.addAll(previous.extendedHumanoid());
        prevAll.addAll(previous.vanillaSpider());
        Set<ResourceLocation> currAll = new HashSet<>();
        currAll.addAll(current.vanillaHumanoid());
        currAll.addAll(current.extendedHumanoid());
        currAll.addAll(current.vanillaSpider());
        return PostureSyncTracker.withdrawnTargets(prevAll, currAll);
    }
}
