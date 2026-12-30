package dev.nire9734.epicfightposture.compat.humanoid;

import net.minecraft.resources.ResourceLocation;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Tracks the separation between requested, validated, and actually applied
 * synced humanoid armatures (M-24 / M-25 / M-27).
 *
 * <p>A combat-deferred update is NEVER recorded as applied success. While an
 * entity type is in {@link Status#DEFERRED_IN_COMBAT},
 * {@link Status#WITHHELD_CONFLICT}, or {@link Status#REJECTED_INVALID},
 * part-following is disqualified (fail-closed) without forcibly mutating an
 * active entity's live armature mid-combat.</p>
 */
public final class SyncedArmatureState {
    public enum Status {
        /** No custom synced skeleton requested; canonical BIPED is active. */
        CANONICAL,
        /** Requested validated skeleton is actually installed on EntityType. */
        APPLIED,
        /** Update (new, changed, conflict-revert, or revoke-revert) deferred while in combat. */
        DEFERRED_IN_COMBAT,
        /** Conflicting or missing skeletons across OP reports; custom rig withheld. */
        WITHHELD_CONFLICT,
        /** Requested or persisted skeleton failed validation; custom rig rejected. */
        REJECTED_INVALID
    }

    public enum EntityRole {
        /** Patch was attached with an older generation before the latest applied update. */
        EXISTING,
        /** Type currently has an unapplied update deferred due to active combat. */
        DEFERRED,
        /** Patch was attached with the current applied armature generation. */
        NEW_SPAWN
    }

    public record Entry(
            String requestedHash,
            String appliedHash,
            HumanoidJointPositions appliedPositions,
            Status status,
            long generation,
            String detail) {
        public boolean followEligible() {
            return status == Status.APPLIED || status == Status.CANONICAL;
        }

        public boolean needsRetry() {
            return status == Status.DEFERRED_IN_COMBAT;
        }

        public boolean isSyncedApplied() {
            return status == Status.APPLIED && appliedPositions != null;
        }
    }

    private final Map<ResourceLocation, Entry> entries = new HashMap<>();
    private final Set<ResourceLocation> pendingUpdates = new HashSet<>();
    private long nextGeneration = 1L;

    /** Records an actual installation of a validated synced armature or canonical fallback. */
    public synchronized Entry recordApplied(
            ResourceLocation id,
            String requestedHash,
            HumanoidJointPositions appliedPositions) {
        Objects.requireNonNull(id, "id");
        Entry prev = entries.get(id);
        String newAppliedHash = appliedPositions == null ? "canonical" : appliedPositions.canonicalHash();
        long gen = (prev != null && Objects.equals(prev.appliedHash(), newAppliedHash)
                && prev.status() == (appliedPositions == null ? Status.CANONICAL : Status.APPLIED))
                ? prev.generation()
                : nextGeneration++;
        Status status = appliedPositions == null ? Status.CANONICAL : Status.APPLIED;
        Entry next = new Entry(
                requestedHash == null ? newAppliedHash : requestedHash,
                newAppliedHash,
                appliedPositions,
                status,
                gen,
                status.name());
        entries.put(id, next);
        pendingUpdates.remove(id);
        return next;
    }

    /**
     * Records a combat-deferred update while preserving the previously installed
     * armature so live combat entities are never mutated mid-animation.
     */
    public synchronized Entry recordDeferred(
            ResourceLocation id,
            String requestedHash,
            String detail) {
        Objects.requireNonNull(id, "id");
        Entry prev = entries.get(id);
        String prevAppliedHash = prev == null ? "canonical" : prev.appliedHash();
        HumanoidJointPositions prevPos = prev == null ? null : prev.appliedPositions();
        long prevGen = prev == null ? 0L : prev.generation();
        Entry next = new Entry(
                requestedHash == null ? "canonical" : requestedHash,
                prevAppliedHash,
                prevPos,
                Status.DEFERRED_IN_COMBAT,
                prevGen,
                detail == null ? "active_combat" : detail);
        entries.put(id, next);
        pendingUpdates.add(id);
        return next;
    }

    /** Marks a type as withheld due to conflicting/missing skeletons across OP reports. */
    public synchronized Entry recordWithheldConflict(
            ResourceLocation id,
            boolean combatDeferred,
            String detail) {
        Objects.requireNonNull(id, "id");
        if (combatDeferred) {
            return recordDeferred(id, "conflict", detail == null ? "conflict_deferred" : detail);
        }
        Entry prev = entries.get(id);
        long gen = (prev != null && "canonical".equals(prev.appliedHash())
                && prev.status() == Status.WITHHELD_CONFLICT)
                ? prev.generation()
                : nextGeneration++;
        Entry next = new Entry(
                "conflict",
                "canonical",
                null,
                Status.WITHHELD_CONFLICT,
                gen,
                detail == null ? "skeleton_conflict" : detail);
        entries.put(id, next);
        pendingUpdates.remove(id);
        return next;
    }

    /** Marks a type as rejected because requested or persisted skeleton data failed validation. */
    public synchronized Entry recordRejectedInvalid(
            ResourceLocation id,
            boolean combatDeferred,
            String detail) {
        Objects.requireNonNull(id, "id");
        if (combatDeferred) {
            return recordDeferred(id, "invalid", detail == null ? "invalid_deferred" : detail);
        }
        Entry prev = entries.get(id);
        long gen = (prev != null && "canonical".equals(prev.appliedHash())
                && prev.status() == Status.REJECTED_INVALID)
                ? prev.generation()
                : nextGeneration++;
        Entry next = new Entry(
                "invalid",
                "canonical",
                null,
                Status.REJECTED_INVALID,
                gen,
                detail == null ? "validation_failed" : detail);
        entries.put(id, next);
        pendingUpdates.remove(id);
        return next;
    }

    public synchronized Entry entry(ResourceLocation id) {
        return id == null ? null : entries.get(id);
    }

    public synchronized boolean hasPendingUpdate(ResourceLocation id) {
        return id != null && pendingUpdates.contains(id);
    }

    public synchronized boolean hasAnyPending() {
        return !pendingUpdates.isEmpty();
    }

    public synchronized Set<ResourceLocation> pendingIds() {
        return Set.copyOf(pendingUpdates);
    }

    public synchronized boolean isFollowEligible(ResourceLocation id) {
        Entry e = id == null ? null : entries.get(id);
        return e == null || e.followEligible();
    }

    public synchronized String appliedHash(ResourceLocation id) {
        Entry e = id == null ? null : entries.get(id);
        return e == null ? "canonical" : e.appliedHash();
    }

    public synchronized String requestedHash(ResourceLocation id) {
        Entry e = id == null ? null : entries.get(id);
        return e == null ? "canonical" : e.requestedHash();
    }

    public synchronized Status status(ResourceLocation id) {
        Entry e = id == null ? null : entries.get(id);
        return e == null ? Status.CANONICAL : e.status();
    }

    public synchronized long generation(ResourceLocation id) {
        Entry e = id == null ? null : entries.get(id);
        return e == null ? 0L : e.generation();
    }

    public synchronized EntityRole entityRole(ResourceLocation id, long patchGeneration) {
        if (hasPendingUpdate(id)) {
            return EntityRole.DEFERRED;
        }
        long current = generation(id);
        return patchGeneration == current ? EntityRole.NEW_SPAWN : EntityRole.EXISTING;
    }

    public synchronized void clear(ResourceLocation id) {
        if (id != null) {
            entries.remove(id);
            pendingUpdates.remove(id);
        }
    }

    public synchronized void clearAll() {
        entries.clear();
        pendingUpdates.clear();
    }
}
