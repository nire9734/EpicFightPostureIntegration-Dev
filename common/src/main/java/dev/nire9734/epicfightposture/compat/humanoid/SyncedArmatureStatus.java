package dev.nire9734.epicfightposture.compat.humanoid;

import net.minecraft.resources.ResourceLocation;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Loader-independent S2C protocol contract and client-side authoritative store
 * synchronizing dedicated-server {@link SyncedArmatureState} to all clients
 * (including non-OP clients).
 *
 * <p>Combines EntityType-level approval state ({@code status}, {@code appliedHash},
 * {@code contractHash}, {@code revision}) with per-entity live Armature contract
 * verification on both sides, avoiding per-entity packets while still rejecting
 * stale or reloaded entities.</p>
 */
public final class SyncedArmatureStatus {
    public static final int FORMAT_VERSION = 1;
    public static final int MAX_ENTRIES = 2048;
    public static final int MAX_FRAME_BYTES = 24_000;
    public static final String CANONICAL_HASH = "canonical";
    public static final String NONE_CONTRACT_HASH = "none";

    /** Shared client-side singleton cleared on disconnect, server switch, and world stop. */
    public static final ClientStore CLIENT = new ClientStore();

    public enum Action {
        UPSERT(0),
        REMOVE(1);

        public final int wireCode;

        Action(int wireCode) {
            this.wireCode = wireCode;
        }

        public static Action fromWire(int code) {
            return switch (code) {
                case 0 -> UPSERT;
                case 1 -> REMOVE;
                default -> throw new IllegalArgumentException("Unknown armature status action code: " + code);
            };
        }
    }

    public static int statusToWire(SyncedArmatureState.Status status) {
        return switch (Objects.requireNonNull(status, "status")) {
            case CANONICAL -> 0;
            case APPLIED -> 1;
            case DEFERRED_IN_COMBAT -> 2;
            case WITHHELD_CONFLICT -> 3;
            case REJECTED_INVALID -> 4;
        };
    }

    public static SyncedArmatureState.Status statusFromWire(int code) {
        return switch (code) {
            case 0 -> SyncedArmatureState.Status.CANONICAL;
            case 1 -> SyncedArmatureState.Status.APPLIED;
            case 2 -> SyncedArmatureState.Status.DEFERRED_IN_COMBAT;
            case 3 -> SyncedArmatureState.Status.WITHHELD_CONFLICT;
            case 4 -> SyncedArmatureState.Status.REJECTED_INVALID;
            default -> throw new IllegalArgumentException("Unknown armature status code: " + code);
        };
    }

    public record Entry(
            ResourceLocation id,
            Action action,
            SyncedArmatureState.Status status,
            String appliedHash,
            String contractHash,
            long generation,
            boolean followEligible) {
        public Entry {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(action, "action");
            Objects.requireNonNull(status, "status");
            if (generation < 0L) {
                throw new IllegalArgumentException("Negative generation: " + generation);
            }
            if (appliedHash == null || appliedHash.isEmpty() || appliedHash.length() > 32) {
                throw new IllegalArgumentException("Invalid appliedHash: " + appliedHash);
            }
            if (contractHash == null || contractHash.isEmpty() || contractHash.length() > 32) {
                throw new IllegalArgumentException("Invalid contractHash: " + contractHash);
            }
        }

        public static Entry remove(ResourceLocation id) {
            return new Entry(id, Action.REMOVE, SyncedArmatureState.Status.CANONICAL,
                    CANONICAL_HASH, NONE_CONTRACT_HASH, 0L, false);
        }

        public static Entry upsert(ResourceLocation id,
                                   SyncedArmatureState.Status status,
                                   String appliedHash,
                                   String contractHash,
                                   long generation,
                                   boolean followEligible) {
            return new Entry(id, Action.UPSERT, status, appliedHash, contractHash, generation, followEligible);
        }
    }

    public record Message(
            int formatVersion,
            boolean fullSnapshot,
            long revision,
            List<Entry> entries) {
        public Message {
            if (formatVersion != FORMAT_VERSION) {
                throw new IllegalArgumentException("Unsupported SyncedArmatureStatus format version: " + formatVersion);
            }
            if (revision <= 0L) {
                throw new IllegalArgumentException("Invalid SyncedArmatureStatus revision: " + revision);
            }
            Objects.requireNonNull(entries, "entries");
            if (entries.size() > MAX_ENTRIES) {
                throw new IllegalArgumentException("Too many SyncedArmatureStatus entries: " + entries.size());
            }
            Set<ResourceLocation> seen = new HashSet<>(entries.size() * 2 + 1);
            for (Entry entry : entries) {
                if (entry == null) {
                    throw new IllegalArgumentException("Null entry in SyncedArmatureStatus message");
                }
                if (!seen.add(entry.id())) {
                    throw new IllegalArgumentException("Duplicate entity ID in SyncedArmatureStatus: " + entry.id());
                }
            }
            entries = List.copyOf(entries);
        }
    }

    /** Client-side authoritative cache of server armature status (M-28 / M-30). */
    public static final class ClientStore {
        private boolean snapshotReceived;
        private long lastRevision;
        private final Map<ResourceLocation, Entry> entries = new HashMap<>();

        /**
         * Applies a snapshot or delta if and only if it advances the revision.
         * Deltas received before the baseline full snapshot are ignored.
         */
        public synchronized boolean apply(Message message) {
            if (message == null || message.formatVersion() != FORMAT_VERSION) {
                return false;
            }
            if (message.revision() <= lastRevision) {
                return false;
            }
            if (message.fullSnapshot()) {
                entries.clear();
                for (Entry entry : message.entries()) {
                    if (entry.action() == Action.UPSERT) {
                        entries.put(entry.id(), entry);
                    }
                }
                snapshotReceived = true;
                lastRevision = message.revision();
                return true;
            }
            if (!snapshotReceived) {
                return false;
            }
            for (Entry entry : message.entries()) {
                if (entry.action() == Action.REMOVE) {
                    entries.remove(entry.id());
                } else {
                    entries.put(entry.id(), entry);
                }
            }
            lastRevision = message.revision();
            return true;
        }

        public synchronized void clear() {
            snapshotReceived = false;
            lastRevision = 0L;
            entries.clear();
        }

        public synchronized boolean isSynced() {
            return snapshotReceived;
        }

        public synchronized long lastRevision() {
            return lastRevision;
        }

        public synchronized Entry entry(ResourceLocation id) {
            return (!snapshotReceived || id == null) ? null : entries.get(id);
        }

        public synchronized Map<ResourceLocation, Entry> snapshot() {
            return Map.copyOf(entries);
        }
    }

    private SyncedArmatureStatus() {}
}
