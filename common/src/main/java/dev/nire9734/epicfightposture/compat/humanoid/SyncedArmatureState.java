package dev.nire9734.epicfightposture.compat.humanoid;

import net.minecraft.resources.ResourceLocation;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Unified state machine for synced humanoid armatures across request,
 * validation, application, revocation, and Part-follow eligibility (M-24–M-29).
 *
 * <p>Key invariants:
 * <ul>
 *   <li>Deferred combat updates never record as applied success and always keep
 *       a pending retry marker until actually resolved.</li>
 *   <li>Conflict, invalid, withdrawn-deferred, and update-deferred states all
 *       disqualify Part-following immediately without mutating a live combat rig.</li>
 *   <li>Freshness is never inferred from first-observation timing of a patch.
 *       Callers must compare the actual live {@code patch.getArmature()} against
 *       either {@code appliedPositions} (when {@link Status#APPLIED}) or the
 *       canonical BIPED armature (when {@link Status#CANONICAL}).</li>
 *   <li>Remote clients without authoritative server state surface
 *       {@link EntityRole#UNVERIFIED_REMOTE} rather than claiming parity.</li>
 * </ul></p>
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
        /** Live patch Armature matches the currently applied authoritative rig. */
        CURRENT_MATCH,
        /** Type has an unapplied update deferred due to active combat. */
        DEFERRED,
        /** Live patch Armature does not match the currently applied rig (stale/reloaded/pre-update). */
        STALE_EXISTING,
        /** Type is withheld due to conflicting or missing OP skeleton reports. */
        CONFLICT_WITHHELD,
        /** Type's skeleton failed structural, dimension, or armature validation. */
        INVALID_REJECTED,
        /** Remote client has not yet received authoritative server armature state. */
        UNVERIFIED_REMOTE
    }

    public record FollowDecision(
            boolean allowed,
            EntityRole role,
            String reason) {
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

        public boolean isCanonicalApplied() {
            return status == Status.CANONICAL && appliedPositions == null;
        }
    }

    private final Map<ResourceLocation, Entry> entries = new HashMap<>();
    private final Set<ResourceLocation> pendingUpdates = new HashSet<>();
    private final Map<ResourceLocation, String> contractHashes = new HashMap<>();
    private long nextGeneration = 1L;
    private long revision = 1L;

    /** Records an actual confirmed installation of a validated synced armature or canonical fallback. */
    public synchronized Entry recordApplied(
            ResourceLocation id,
            String requestedHash,
            HumanoidJointPositions appliedPositions) {
        Objects.requireNonNull(id, "id");
        Entry prev = entries.get(id);
        String newAppliedHash = appliedPositions == null ? "canonical" : appliedPositions.canonicalHash();
        Status status = appliedPositions == null ? Status.CANONICAL : Status.APPLIED;
        long gen = (prev != null && Objects.equals(prev.appliedHash(), newAppliedHash)
                && prev.status() == status)
                ? prev.generation()
                : nextGeneration++;
        Entry next = new Entry(
                requestedHash == null ? newAppliedHash : requestedHash,
                newAppliedHash,
                appliedPositions,
                status,
                gen,
                status.name());
        entries.put(id, next);
        pendingUpdates.remove(id);
        revision++;
        return next;
    }

    /** Records the verified full-contract hash for an applied EntityType rig (M-31). */
    public synchronized void recordContractHash(ResourceLocation id, String contractHash) {
        if (id == null) return;
        if (contractHash == null || contractHash.isEmpty()) {
            contractHashes.remove(id);
        } else {
            contractHashes.put(id, contractHash);
        }
        revision++;
    }

    public synchronized String contractHash(ResourceLocation id) {
        return id == null ? SyncedArmatureStatus.NONE_CONTRACT_HASH
                : contractHashes.getOrDefault(id, SyncedArmatureStatus.NONE_CONTRACT_HASH);
    }

    public synchronized long currentRevision() {
        return revision;
    }

    /** Builds a full S2C snapshot message (single chunk when small). */
    public synchronized SyncedArmatureStatus.Message snapshotMessage() {
        var list = entries.entrySet().stream()
                .sorted(Map.Entry.comparingByKey(java.util.Comparator.comparing(ResourceLocation::toString)))
                .map(e -> toStatusEntry(e.getKey(), e.getValue()))
                .toList();
        return new SyncedArmatureStatus.Message(SyncedArmatureStatus.FORMAT_VERSION, true, revision, list);
    }

    /**
     * Builds size-bounded S2C snapshot packets safe for up to
     * {@link SyncedArmatureStatus#MAX_ENTRIES} entries, reserving monotonic
     * revisions atomically when multiple chunks are required.
     */
    public synchronized List<SyncedArmatureStatus.Message> snapshotMessages() {
        var list = entries.entrySet().stream()
                .sorted(Map.Entry.comparingByKey(java.util.Comparator.comparing(ResourceLocation::toString)))
                .map(e -> toStatusEntry(e.getKey(), e.getValue()))
                .toList();
        List<SyncedArmatureStatus.Message> messages = SyncedArmatureStatus.splitSnapshot(
                revision, list, SyncedArmatureStatus.SNAPSHOT_CHUNK_BUDGET_BYTES);
        if (messages.size() > 1) {
            revision = messages.get(messages.size() - 1).revision();
        }
        return messages;
    }

    /** Builds a single-type S2C UPSERT delta message at the current revision. */
    public synchronized SyncedArmatureStatus.Message upsertDelta(ResourceLocation id) {
        Entry e = id == null ? null : entries.get(id);
        if (e == null) {
            return removeDelta(id);
        }
        return new SyncedArmatureStatus.Message(
                SyncedArmatureStatus.FORMAT_VERSION, false, revision,
                List.of(toStatusEntry(id, e)));
    }

    /** Builds a single-type S2C REMOVE delta message at the current revision. */
    public synchronized SyncedArmatureStatus.Message removeDelta(ResourceLocation id) {
        Objects.requireNonNull(id, "id");
        return new SyncedArmatureStatus.Message(
                SyncedArmatureStatus.FORMAT_VERSION, false, revision,
                List.of(SyncedArmatureStatus.Entry.remove(id)));
    }

    private SyncedArmatureStatus.Entry toStatusEntry(ResourceLocation id, Entry e) {
        return SyncedArmatureStatus.Entry.upsert(
                id,
                e.status(),
                e.appliedHash(),
                contractHashes.getOrDefault(id, SyncedArmatureStatus.NONE_CONTRACT_HASH),
                e.generation(),
                e.followEligible()
        );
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
        revision++;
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
        contractHashes.put(id, SyncedArmatureStatus.NONE_CONTRACT_HASH);
        pendingUpdates.remove(id);
        revision++;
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
        contractHashes.put(id, SyncedArmatureStatus.NONE_CONTRACT_HASH);
        pendingUpdates.remove(id);
        revision++;
        return next;
    }

    /**
     * Single shared follow-eligibility evaluator used by both Server and Client
     * (M-25 / M-28 / M-29). Never relies on first-observation timing of a patch.
     *
     * @param hasAuthoritativeState true on server / integrated client, false on remote dedicated client
     * @param liveRigValid true when live {@code patch.getArmature()} is non-null, finite, and structurally valid
     * @param matchesExpectedRig true when live {@code patch.getArmature()} matches the currently applied rig
     *                           (synced positions for {@link Status#APPLIED}, or canonical BIPED for {@link Status#CANONICAL})
     */
    public synchronized FollowDecision evaluateFollow(
            ResourceLocation id,
            boolean hasAuthoritativeState,
            boolean liveRigValid,
            boolean matchesExpectedRig) {
        if (!liveRigValid) {
            return new FollowDecision(false, EntityRole.STALE_EXISTING, "INVALID_LIVE_ARMATURE");
        }
        if (!hasAuthoritativeState) {
            // M-30: unsynced remote state MUST NOT permit Part-following.
            return new FollowDecision(false, EntityRole.UNVERIFIED_REMOTE, "NO_SERVER_STATE_SYNC");
        }
        Entry e = id == null ? null : entries.get(id);
        if (e != null) {
            switch (e.status()) {
                case DEFERRED_IN_COMBAT -> {
                    return new FollowDecision(false, EntityRole.DEFERRED, "DEFERRED_IN_COMBAT:" + e.detail());
                }
                case WITHHELD_CONFLICT -> {
                    return new FollowDecision(false, EntityRole.CONFLICT_WITHHELD, "WITHHELD_CONFLICT:" + e.detail());
                }
                case REJECTED_INVALID -> {
                    return new FollowDecision(false, EntityRole.INVALID_REJECTED, "REJECTED_INVALID:" + e.detail());
                }
                case APPLIED, CANONICAL -> {
                    // Fall through to live rig freshness check below.
                }
            }
        }
        if (!matchesExpectedRig) {
            return new FollowDecision(false, EntityRole.STALE_EXISTING, "STALE_ENTITY_ARMATURE");
        }
        return new FollowDecision(true, EntityRole.CURRENT_MATCH,
                e != null && e.isSyncedApplied() ? "SYNCED_MATCH" : "CANONICAL_MATCH");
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

    public synchronized void clear(ResourceLocation id) {
        if (id != null) {
            entries.remove(id);
            pendingUpdates.remove(id);
            contractHashes.remove(id);
            revision++;
        }
    }

    public synchronized void clearAll() {
        entries.clear();
        pendingUpdates.clear();
        contractHashes.clear();
        revision++;
    }
}
