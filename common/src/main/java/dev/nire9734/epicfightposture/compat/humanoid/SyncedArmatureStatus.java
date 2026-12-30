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
    /** Safe per-packet budget leaving headroom for headers and VarInt encoding. */
    public static final int SNAPSHOT_CHUNK_BUDGET_BYTES = 16_000;
    public static final String CANONICAL_HASH = "canonical";
    public static final String NONE_CONTRACT_HASH = "none";

    /** Conservative upper-bound wire size of one encoded entry (UTF-8 ID + fields). */
    public static int estimateEntryBytes(Entry entry) {
        int idBytes = entry.id().toString().getBytes(java.nio.charset.StandardCharsets.UTF_8).length + 5;
        int appliedBytes = entry.appliedHash().getBytes(java.nio.charset.StandardCharsets.UTF_8).length + 2;
        int contractBytes = entry.contractHash().getBytes(java.nio.charset.StandardCharsets.UTF_8).length + 2;
        return idBytes + appliedBytes + contractBytes + 1 + 1 + 10 + 1;
    }

    /**
     * Splits a full snapshot across multiple bounded messages so even
     * {@link #MAX_ENTRIES} (2048) never exceeds {@link #MAX_FRAME_BYTES}.
     * Message 0 carries {@code fullSnapshot = true}; any continuation chunks
     * carry {@code fullSnapshot = false} with monotonically increasing revisions.
     */
    public static List<Message> splitSnapshot(long baseRevision, List<Entry> entries, int byteBudget) {
        if (baseRevision <= 0L) {
            throw new IllegalArgumentException("Invalid base revision: " + baseRevision);
        }
        Objects.requireNonNull(entries, "entries");
        if (entries.isEmpty()) {
            return List.of(new Message(FORMAT_VERSION, true, baseRevision, List.of()));
        }
        List<Message> chunks = new java.util.ArrayList<>();
        List<Entry> current = new java.util.ArrayList<>();
        int used = 0;
        long rev = baseRevision;
        for (Entry entry : entries) {
            int size = estimateEntryBytes(entry);
            if (!current.isEmpty() && used + size > byteBudget) {
                chunks.add(new Message(FORMAT_VERSION, chunks.isEmpty(), rev++, current));
                current = new java.util.ArrayList<>();
                used = 0;
            }
            current.add(entry);
            used += size;
        }
        chunks.add(new Message(FORMAT_VERSION, chunks.isEmpty(), rev, current));
        return List.copyOf(chunks);
    }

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
