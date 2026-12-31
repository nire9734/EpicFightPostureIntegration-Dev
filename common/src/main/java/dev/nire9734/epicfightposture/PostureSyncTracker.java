package dev.nire9734.epicfightposture;

import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.BooleanSupplier;

/**
 * Shared, loader-independent Posture HUD synchronization state machine (C-07 / C-08 / C-09 / C-10).
 *
 * <p>Explicitly separates three independent client sync states per entity:
 * <ul>
 *   <li>{@code lastActive}: last active combat Posture snapshot broadcast
 *       ({@code includePristine=false}).</li>
 *   <li>{@code lastPristine}: last pristine initial snapshot broadcast
 *       ({@code includePristine=true}, e.g. late attach or post-approval resync).</li>
 *   <li>{@code primedPlayers}: individual players primed via {@code StartTracking}
 *       (never mutates entity-wide broadcast deduplication).</li>
 * </ul>
 *
 * <p>Because {@code lastPristine} is kept distinct from {@code lastActive}, periodic
 * ticks ({@code activeSnapshot == null}) never erase a pristine HUD while the entity
 * remains eligible (C-09). Conversely, if the entity becomes ineligible (revoked,
 * blacklisted, quarantined, report-updated to unsupported), the lazy eligibility
 * check clears {@code lastActive}, {@code lastPristine}, and {@code primedPlayers}.</p>
 *
 * @param <E> server-side living entity type
 * @param <P> server-side player type
 */
public final class PostureSyncTracker<E, P> {
    public record Snapshot(float current, float max, boolean broken) {
        public static final Snapshot REMOVAL = new Snapshot(0.0F, 0.0F, false);

        public boolean same(Snapshot other) {
            return other != null
                    && Float.floatToIntBits(current) == Float.floatToIntBits(other.current)
                    && Float.floatToIntBits(max) == Float.floatToIntBits(other.max)
                    && broken == other.broken;
        }
    }

    /** Explicitly distinguishes active server Posture state from pristine initial bars. */
    public enum BroadcastKind {
        ACTIVE,
        PRISTINE
    }

    public enum LifecycleState {
        /** No broadcast sent and no player primed via StartTracking. */
        UNTRACKED,
        /** Pristine HUD sent (StartTracking and/or pristine broadcast), no active combat state yet. */
        PRISTINE_SYNCED,
        /** Active server Posture state was broadcast to all tracking players. */
        ACTIVE_SYNCED
    }

    @FunctionalInterface
    public interface TrackingSender<E, P> {
        void send(E entity, P player, Snapshot snapshot, boolean present);
    }

    @FunctionalInterface
    public interface BroadcastSender<E> {
        void send(E entity, Snapshot snapshot, boolean present);
    }

    private static final class Entry<P> {
        Snapshot lastActive;
        Snapshot lastPristine;
        final Set<P> primedPlayers = Collections.newSetFromMap(new WeakHashMap<>());

        boolean hasAnyClientEntry() {
            return lastActive != null || lastPristine != null || !primedPlayers.isEmpty();
        }

        Snapshot removalPayload() {
            if (lastActive != null) return lastActive;
            if (lastPristine != null) return lastPristine;
            return Snapshot.REMOVAL;
        }
    }

    private final Map<E, Entry<P>> entries = new WeakHashMap<>();

    /** Shared withdrawal computation used identically by Forge and NeoForge discovery servers. */
    public static <T> Set<T> withdrawnTargets(Set<T> previous, Set<T> current) {
        if (previous == null || previous.isEmpty()) {
            return Set.of();
        }
        Set<T> withdrawn = new HashSet<>(previous);
        if (current != null && !current.isEmpty()) {
            withdrawn.removeAll(current);
        }
        return withdrawn;
    }

    /**
     * Shared C-08 admission gate for resyncing an already-initialized existing patch
     * after approval/re-approval or deferred combat resolution.
     */
    public static boolean shouldResyncExistingPatch(
            boolean compatEnabled,
            boolean efpiTypeOwned,
            boolean efpiPatchOwned,
            boolean patchInitialized,
            boolean patchUsable,
            boolean quarantined,
            boolean deferred) {
        return compatEnabled
                && efpiTypeOwned
                && efpiPatchOwned
                && patchInitialized
                && patchUsable
                && !quarantined
                && !deferred;
    }

    /**
     * Handles {@code StartTracking} for a single {@code player}. Never mutates
     * {@code lastActive} or {@code lastPristine}, so Player A's tracking order
     * never suppresses Player B or subsequent broadcasts.
     */
    public synchronized boolean onStartTracking(
            E entity,
            P player,
            Snapshot snapshot,
            TrackingSender<E, P> sender) {
        if (entity == null || player == null) {
            return false;
        }
        if (snapshot == null) {
            Entry<P> entry = entries.get(entity);
            if (entry != null && entry.primedPlayers.remove(player)) {
                sender.send(entity, player, Snapshot.REMOVAL, false);
                if (!entry.hasAnyClientEntry()) {
                    entries.remove(entity);
                }
            }
            return false;
        }
        Entry<P> entry = entries.computeIfAbsent(entity, ignored -> new Entry<>());
        entry.primedPlayers.add(player);
        sender.send(entity, player, snapshot, true);
        return true;
    }

    /**
     * Periodic tick synchronization for active Posture state only ({@code includePristine=false}),
     * with lazy eligibility verification when an entity is tracked without an active state (C-09).
     *
     * <p>Untracked entities ({@code entry == null}) return immediately without invoking
     * {@code stillEligible}. Normal undamaged eligible entities keep their pristine HUD
     * with zero extra packets. Entities that lose eligibility (revoke, conflict, report
     * update, blacklist, quarantine) are cleared even when only pristine state was sent.</p>
     */
    public synchronized boolean syncPeriodic(
            E entity,
            Snapshot activeSnapshot,
            BooleanSupplier stillEligible,
            BroadcastSender<E> sender) {
        if (entity == null) {
            return false;
        }
        Entry<P> entry = entries.get(entity);
        if (activeSnapshot == null) {
            if (entry == null || !entry.hasAnyClientEntry()) {
                return false;
            }
            boolean eligible = stillEligible == null || stillEligible.getAsBoolean();
            if (!eligible) {
                Snapshot removed = entry.removalPayload();
                entries.remove(entity);
                sender.send(entity, removed, false);
                return true;
            }
            if (entry.lastActive != null) {
                Snapshot removed = entry.lastActive;
                entries.remove(entity);
                sender.send(entity, removed, false);
                return true;
            }
            return false;
        }
        return broadcastIfChanged(entity, entry, activeSnapshot, BroadcastKind.ACTIVE, sender);
    }

    /** Convenience overload assuming an entity without active state remains eligible. */
    public synchronized boolean syncPeriodic(
            E entity,
            Snapshot activeSnapshot,
            BroadcastSender<E> sender) {
        return syncPeriodic(entity, activeSnapshot, () -> true, sender);
    }

    /**
     * Periodic eligibility guard for entities where {@code PostureEngine.tick()}
     * returned {@code false} (no internal active Posture state — either pristine
     * tracked or fully regenerated and disposable, C-11).
     *
     * <ul>
     *   <li>Untracked entities ({@code entry == null}) return immediately without
     *       invoking {@code stillEligible} (zero extra load).</li>
     *   <li>Eligible pristine AND eligible fully-regenerated entities keep their
     *       client HUD bar intact (preserving {@code PostureEngine.tick()}'s
     *       full-bar contract after regeneration, zero extra packets).</li>
     *   <li>Any entity that loses eligibility (config blacklist, patch loss,
     *       quarantine, revocation, death) clears its client HUD immediately.</li>
     * </ul>
     */
    public synchronized boolean checkTrackedEligibility(
            E entity,
            BooleanSupplier stillEligible,
            BroadcastSender<E> sender) {
        if (entity == null) {
            return false;
        }
        Entry<P> entry = entries.get(entity);
        if (entry == null || !entry.hasAnyClientEntry()) {
            return false;
        }
        if (stillEligible == null || stillEligible.getAsBoolean()) {
            return false;
        }
        Snapshot removed = entry.removalPayload();
        entries.remove(entity);
        sender.send(entity, removed, false);
        return true;
    }

    /** Sends an immediate active-state update only when changed from {@code lastActive}. */
    public synchronized boolean syncIfChanged(
            E entity,
            Snapshot snapshot,
            BroadcastSender<E> sender) {
        return syncIfChanged(entity, snapshot, BroadcastKind.ACTIVE, sender);
    }

    /**
     * Sends an immediate update only when changed from the corresponding slot
     * ({@code lastActive} for {@link BroadcastKind#ACTIVE}, {@code lastPristine}
     * for {@link BroadcastKind#PRISTINE}). A pristine push never overwrites an
     * already-broadcast active bar.
     */
    public synchronized boolean syncIfChanged(
            E entity,
            Snapshot snapshot,
            BroadcastKind kind,
            BroadcastSender<E> sender) {
        if (entity == null || snapshot == null || kind == null) {
            return false;
        }
        return broadcastIfChanged(entity, entries.get(entity), snapshot, kind, sender);
    }

    /**
     * Forces a tracking broadcast on approval/re-approval transition or deferred
     * combat resolution (C-08), even when {@code snapshot} equals the previous value.
     * Callers must pass {@code null} whenever the entity is ineligible, unapproved,
     * foreign-owned, uninitialized, quarantined, or deferred.
     */
    public synchronized boolean forceResyncTracking(
            E entity,
            Snapshot snapshot,
            BroadcastKind kind,
            BroadcastSender<E> sender) {
        if (entity == null || snapshot == null || kind == null) {
            return false;
        }
        Entry<P> entry = entries.computeIfAbsent(entity, ignored -> new Entry<>());
        recordBroadcast(entry, snapshot, kind);
        sender.send(entity, snapshot, true);
        return true;
    }

    /** Convenience overload defaulting to {@link BroadcastKind#PRISTINE} (initial resync). */
    public synchronized boolean forceResyncTracking(
            E entity,
            Snapshot snapshot,
            BroadcastSender<E> sender) {
        return forceResyncTracking(entity, snapshot, BroadcastKind.PRISTINE, sender);
    }

    /**
     * Clears client state when an entity becomes ineligible, quarantined, or dead.
     * Sends {@code present=false} if {@code lastActive}, {@code lastPristine}, or
     * any {@code StartTracking}-primed player exists (C-07 / C-09).
     */
    public synchronized boolean removeIfTracked(E entity, BroadcastSender<E> sender) {
        if (entity == null) {
            return false;
        }
        Entry<P> entry = entries.remove(entity);
        if (entry != null && entry.hasAnyClientEntry()) {
            sender.send(entity, entry.removalPayload(), false);
            return true;
        }
        return false;
    }

    /**
     * Unconditionally broadcasts {@code present=false} and drops local tracking state.
     * Reserved for explicit final approval withdrawal / report conflict (C-07 / C-10).
     */
    public synchronized void forceRemoveTracking(E entity, BroadcastSender<E> sender) {
        if (entity == null) {
            return;
        }
        Entry<P> entry = entries.remove(entity);
        Snapshot removed = entry != null ? entry.removalPayload() : Snapshot.REMOVAL;
        sender.send(entity, removed, false);
    }

    /** Drops server tracking memory without sending packets (entity leave/unload/death). */
    public synchronized void forget(E entity) {
        if (entity != null) {
            entries.remove(entity);
        }
    }

    /** Clears all tracking state (server shutdown/world teardown). */
    public synchronized void clear() {
        entries.clear();
    }

    public synchronized LifecycleState stateOf(E entity) {
        Entry<P> entry = entries.get(entity);
        if (entry == null || !entry.hasAnyClientEntry()) {
            return LifecycleState.UNTRACKED;
        }
        return entry.lastActive != null
                ? LifecycleState.ACTIVE_SYNCED
                : LifecycleState.PRISTINE_SYNCED;
    }

    public synchronized boolean hasPrimedPlayer(E entity, P player) {
        Entry<P> entry = entries.get(entity);
        return entry != null && entry.primedPlayers.contains(player);
    }

    private boolean broadcastIfChanged(
            E entity,
            Entry<P> existing,
            Snapshot snapshot,
            BroadcastKind kind,
            BroadcastSender<E> sender) {
        if (kind == BroadcastKind.PRISTINE) {
            if (existing != null && (existing.lastActive != null || snapshot.same(existing.lastPristine))) {
                return false;
            }
        } else if (existing != null && snapshot.same(existing.lastActive)) {
            return false;
        }
        Entry<P> entry = existing != null ? existing : entries.computeIfAbsent(entity, ignored -> new Entry<>());
        recordBroadcast(entry, snapshot, kind);
        sender.send(entity, snapshot, true);
        return true;
    }

    private static <P> void recordBroadcast(Entry<P> entry, Snapshot snapshot, BroadcastKind kind) {
        if (kind == BroadcastKind.ACTIVE) {
            entry.lastActive = snapshot;
            entry.lastPristine = null;
        } else {
            entry.lastPristine = snapshot;
            entry.lastActive = null;
        }
        entry.primedPlayers.clear();
    }
}
