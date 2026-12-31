package dev.nire9734.epicfightposture;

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
        assertEquals(PostureSyncTracker.LifecycleState.BROADCAST_SYNCED, tracker.stateOf("ignis"));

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

        // Normal syncIfChanged suppresses identical duplicate snapshot.
        assertFalse(tracker.syncIfChanged("maledictus", PRISTINE,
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
        assertEquals(PostureSyncTracker.LifecycleState.BROADCAST_SYNCED, tracker.stateOf("mobB"));

        tracker.clear();
        assertEquals(PostureSyncTracker.LifecycleState.UNTRACKED, tracker.stateOf("mobB"));
        // After clear(), removeIfTracked does not emit stale removal packets.
        assertFalse(tracker.removeIfTracked("mobB",
                (e, s, pr) -> sent.add(new Sent("track", e, null, s, pr))));
        assertEquals(2, sent.size());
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
        assertEquals(PostureSyncTracker.LifecycleState.BROADCAST_SYNCED, tracker.stateOf("mal_1"));
    }

    private static Set<ResourceLocation> withdrawnAll(
            RendererDiscoveryStore.ActiveTargets previous,
            RendererDiscoveryStore.ActiveTargets current) {
        Set<ResourceLocation> withdrawn = new HashSet<>();
        withdrawn.addAll(previous.vanillaHumanoid());
        withdrawn.addAll(previous.extendedHumanoid());
        withdrawn.addAll(previous.vanillaSpider());
        withdrawn.removeAll(current.vanillaHumanoid());
        withdrawn.removeAll(current.extendedHumanoid());
        withdrawn.removeAll(current.vanillaSpider());
        return withdrawn;
    }
}
