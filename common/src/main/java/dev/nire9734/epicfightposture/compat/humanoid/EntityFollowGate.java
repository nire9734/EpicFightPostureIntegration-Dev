package dev.nire9734.epicfightposture.compat.humanoid;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Minimal per-entity S2C follow-gate synchronization closing the gap where
 * EntityType-level status matches on Client while Server still holds a stale
 * pre-update Armature on that specific entity (or vice versa).
 *
 * <p>Every message is keyed by {@code (entityId, entityUuid, approvalGeneration)}
 * with a monotonically increasing sequence number. Zero per-tick spam: the
 * server sends only on StartTracking, initial evaluation, state change, or
 * generation change.</p>
 */
public final class EntityFollowGate {
    public static final int FORMAT_VERSION = 1;
    public static final int MAX_FRAME_BYTES = 128;

    /** Shared client-side singleton wiped on leave, level unload, disconnect, and server switch. */
    public static final ClientStore CLIENT = new ClientStore();

    public record Message(
            int formatVersion,
            int entityId,
            UUID entityUuid,
            long approvalGeneration,
            long sequence,
            boolean allowed) {
        public Message {
            if (formatVersion != FORMAT_VERSION) {
                throw new IllegalArgumentException("Unsupported EntityFollowGate format version: " + formatVersion);
            }
            Objects.requireNonNull(entityUuid, "entityUuid");
            if (approvalGeneration < 0L) {
                throw new IllegalArgumentException("Negative approvalGeneration: " + approvalGeneration);
            }
            if (sequence <= 0L) {
                throw new IllegalArgumentException("Invalid EntityFollowGate sequence: " + sequence);
            }
        }
    }

    /** Client-side per-entity cache enforcing fail-closed validation. */
    public static final class ClientStore {
        private record Entry(UUID uuid, long approvalGeneration, long sequence, boolean allowed) {}

        private final Map<Integer, Entry> entries = new HashMap<>();

        /**
         * Applies a server follow-gate update. Rejects older generations or
         * stale/duplicate sequences for the same UUID. When an Entity ID is
         * reused by a different UUID, the old entry is cleanly replaced.
         */
        public synchronized boolean apply(Message message) {
            if (message == null || message.formatVersion() != FORMAT_VERSION) {
                return false;
            }
            Entry existing = entries.get(message.entityId());
            if (existing != null && existing.uuid().equals(message.entityUuid())) {
                if (message.approvalGeneration() < existing.approvalGeneration()) {
                    return false;
                }
                if (message.approvalGeneration() == existing.approvalGeneration()
                        && message.sequence() <= existing.sequence()) {
                    return false;
                }
            }
            entries.put(message.entityId(), new Entry(
                    message.entityUuid(),
                    message.approvalGeneration(),
                    message.sequence(),
                    message.allowed()));
            return true;
        }

        /**
         * Returns {@code true} ONLY when an entry exists for {@code entityId}
         * whose UUID and {@code approvalGeneration} match exactly and whose
         * server decision is {@code allowed = true}.
         */
        public synchronized boolean isAllowed(int entityId, UUID uuid, long expectedApprovalGeneration) {
            if (uuid == null || expectedApprovalGeneration < 0L) {
                return false;
            }
            Entry entry = entries.get(entityId);
            return entry != null
                    && entry.uuid().equals(uuid)
                    && entry.approvalGeneration() == expectedApprovalGeneration
                    && entry.allowed();
        }

        /** Diagnostic helper distinguishing missing gate vs explicit denial/mismatch. */
        public synchronized String denyReason(int entityId, UUID uuid, long expectedApprovalGeneration) {
            if (uuid == null) return "MISSING_ENTITY_UUID";
            Entry entry = entries.get(entityId);
            if (entry == null) return "MISSING_ENTITY_FOLLOW_GATE";
            if (!entry.uuid().equals(uuid)) return "ENTITY_UUID_MISMATCH";
            if (entry.approvalGeneration() != expectedApprovalGeneration) return "STALE_ENTITY_APPROVAL_GEN";
            if (!entry.allowed()) return "SERVER_ENTITY_FOLLOW_DENIED";
            return "ALLOWED";
        }

        /** Removes only when UUID matches so Entity ID reuse never deletes a fresh entity. */
        public synchronized void remove(int entityId, UUID uuid) {
            Entry entry = entries.get(entityId);
            if (entry != null && (uuid == null || entry.uuid().equals(uuid))) {
                entries.remove(entityId);
            }
        }

        public synchronized void clear() {
            entries.clear();
        }

        public synchronized int size() {
            return entries.size();
        }
    }

    /** Server-side change tracker suppressing duplicate per-tick packets. */
    public static final class ServerTracker {
        private record Sent(int entityId, long approvalGeneration, boolean allowed, long sequence) {}

        private final Map<UUID, Sent> sentByUuid = new HashMap<>();
        private long nextSequence = 1L;

        /**
         * Returns a message to transmit if this is the first observation, any
         * field changed, or {@code forceSend} is true (e.g. StartTracking).
         * Returns {@code null} when unchanged to avoid per-tick spam.
         */
        public synchronized Message prepareUpdate(
                int entityId,
                UUID uuid,
                long approvalGeneration,
                boolean allowed,
                boolean forceSend) {
            Objects.requireNonNull(uuid, "uuid");
            Sent prev = sentByUuid.get(uuid);
            if (!forceSend && prev != null
                    && prev.entityId() == entityId
                    && prev.approvalGeneration() == approvalGeneration
                    && prev.allowed() == allowed) {
                return null;
            }
            long seq = nextSequence++;
            sentByUuid.put(uuid, new Sent(entityId, approvalGeneration, allowed, seq));
            return new Message(FORMAT_VERSION, entityId, uuid, approvalGeneration, seq, allowed);
        }

        /** Builds a terminal deny packet when a previously tracked entity leaves or dies. */
        public synchronized Message prepareDenyAndForget(int entityId, UUID uuid) {
            if (uuid == null) return null;
            Sent prev = sentByUuid.remove(uuid);
            if (prev == null || !prev.allowed()) {
                return null;
            }
            long seq = nextSequence++;
            return new Message(FORMAT_VERSION, entityId, uuid, prev.approvalGeneration(), seq, false);
        }

        public synchronized void forget(UUID uuid) {
            if (uuid != null) {
                sentByUuid.remove(uuid);
            }
        }

        public synchronized void clear() {
            sentByUuid.clear();
        }
    }

    private EntityFollowGate() {}
}
