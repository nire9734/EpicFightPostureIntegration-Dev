package dev.nire9734.epicfightposture;

import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Shared, loader-independent Posture HUD synchronization state machine (C-07 / C-08).
 *
 * <p>Explicitly separates entity-wide broadcast state ({@code lastBroadcast}) from
 * single-player {@code StartTracking} priming ({@code primedPlayers}) so that:
 * <ul>
 *   <li>A single player's {@code StartTracking} never poisons entity-wide
 *       deduplication for other players or active combat updates.</li>
 *   <li>Normal undamaged eligible mobs keep their HUD across periodic ticks
 *       (zero spurious removals, zero extra periodic packets).</li>
 *   <li>Explicit removal on final approval withdrawal (C-07) clears client HUDs
 *       even when only a pristine {@code StartTracking} snapshot was ever sent
 *       (i.e. {@code lastBroadcast == null}).</li>
 *   <li>Approval/re-approval and deferred-combat completion (C-08) can force a
 *       tracking resync even when the snapshot values match {@code lastBroadcast}.</li>
 * </ul>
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

    public enum LifecycleState {
        /** No broadcast sent and no player primed via StartTracking. */
        UNTRACKED,
        /** One or more players received a pristine snapshot via StartTracking only. */
        PRISTINE_SYNCED,
        /** Active or broadcast snapshot was sent to all tracking players. */
        BROADCAST_SYNCED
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
        Snapshot lastBroadcast;
        final Set<P> primedPlayers = Collections.newSetFromMap(new WeakHashMap<>());

        boolean hasAnyClientEntry() {
            return lastBroadcast != null || !primedPlayers.isEmpty();
        }
    }

    private final Map<E, Entry<P>> entries = new WeakHashMap<>();

    /**
     * Handles {@code StartTracking} for a single {@code player}. Never mutates
     * {@code lastBroadcast}, so Player A's tracking order never suppresses
     * Player B or subsequent active combat broadcasts.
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
     * Periodic tick synchronization for active Posture state only ({@code includePristine=false}).
     *
     * <p>When {@code activeSnapshot == null}:
     * <ul>
     *   <li>If {@code lastBroadcast != null}, the previously broadcast active state
     *       became ineligible and must be cleared for all tracking players.</li>
     *   <li>If {@code lastBroadcast == null} (e.g. a normal undamaged mob primed only
     *       via {@code StartTracking}), nothing is sent so its pristine HUD stays intact.</li>
     * </ul>
     */
    public synchronized boolean syncPeriodic(
            E entity,
            Snapshot activeSnapshot,
            BroadcastSender<E> sender) {
        if (entity == null) {
            return false;
        }
        Entry<P> entry = entries.get(entity);
        if (activeSnapshot == null) {
            if (entry != null && entry.lastBroadcast != null) {
                Snapshot removed = entry.lastBroadcast;
                entries.remove(entity);
                sender.send(entity, removed, false);
                return true;
            }
            return false;
        }
        return broadcastIfChanged(entity, entry, activeSnapshot, sender);
    }

    /** Sends an immediate update only when the snapshot changed from {@code lastBroadcast}. */
    public synchronized boolean syncIfChanged(
            E entity,
            Snapshot snapshot,
            BroadcastSender<E> sender) {
        if (entity == null || snapshot == null) {
            return false;
        }
        return broadcastIfChanged(entity, entries.get(entity), snapshot, sender);
    }

    /**
     * Forces a tracking broadcast on approval/re-approval transition or deferred
     * combat resolution (C-08), even when {@code snapshot} equals {@code lastBroadcast}.
     * Callers must pass {@code null} whenever the entity is ineligible, unapproved,
     * foreign-owned, uninitialized, quarantined, or deferred.
     */
    public synchronized boolean forceResyncTracking(
            E entity,
            Snapshot snapshot,
            BroadcastSender<E> sender) {
        if (entity == null || snapshot == null) {
            return false;
        }
        Entry<P> entry = entries.computeIfAbsent(entity, ignored -> new Entry<>());
        entry.lastBroadcast = snapshot;
        entry.primedPlayers.clear();
        sender.send(entity, snapshot, true);
        return true;
    }

    /**
     * Clears client state when an entity becomes ineligible, quarantined, or dead.
     * Sends {@code present=false} if either {@code lastBroadcast} was sent OR any
     * player was primed via {@code StartTracking} (C-07).
     */
    public synchronized boolean removeIfTracked(E entity, BroadcastSender<E> sender) {
        if (entity == null) {
            return false;
        }
        Entry<P> entry = entries.remove(entity);
        if (entry != null && entry.hasAnyClientEntry()) {
            Snapshot removed = entry.lastBroadcast != null ? entry.lastBroadcast : Snapshot.REMOVAL;
            sender.send(entity, removed, false);
            return true;
        }
        return false;
    }

    /**
     * Unconditionally broadcasts {@code present=false} and drops local tracking state.
     * Reserved for explicit final approval withdrawal (C-07) so even entities whose
     * prior prime packet predated tracker state cannot leave a stale client HUD.
     */
    public synchronized void forceRemoveTracking(E entity, BroadcastSender<E> sender) {
        if (entity == null) {
            return;
        }
        Entry<P> entry = entries.remove(entity);
        Snapshot removed = (entry != null && entry.lastBroadcast != null)
                ? entry.lastBroadcast
                : Snapshot.REMOVAL;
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
        return entry.lastBroadcast != null
                ? LifecycleState.BROADCAST_SYNCED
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
            BroadcastSender<E> sender) {
        if (existing != null && snapshot.same(existing.lastBroadcast)) {
            return false;
        }
        Entry<P> entry = existing != null ? existing : entries.computeIfAbsent(entity, ignored -> new Entry<>());
        entry.lastBroadcast = snapshot;
        entry.primedPlayers.clear();
        sender.send(entity, snapshot, true);
        return true;
    }
}
