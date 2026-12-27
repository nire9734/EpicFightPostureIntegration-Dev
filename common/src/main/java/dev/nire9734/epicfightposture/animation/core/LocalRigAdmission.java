package dev.nire9734.epicfightposture.animation.core;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * I1 / I6-pre: finite, server-owned pre-registration gate. This does not
 * attach a patch, mutate an EF registry, authenticate a network packet or
 * establish the trustworthiness of a caller. A production boundary must
 * supply a privately controlled server-side source and lifecycle/ownership
 * probes; a client report is never that source. No global/static session.
 */
public final class LocalRigAdmission {
    public enum Owner { UNOWNED, NATIVE, LEGACY, EXTERNAL, UNKNOWN }
    public enum Status {
        READY, WRONG_THREAD, ENVIRONMENT, STALE, OWNERSHIP,
        SOURCE_UNAVAILABLE, VARIANT_UNPROVEN, INVALID_MODEL, MISMATCH
    }

    /** Distinct world/session identities; epoch increases on reload. */
    public record Epoch(UUID session, UUID world, long generation) {
        public Epoch {
            Objects.requireNonNull(session); Objects.requireNonNull(world);
            if (generation < 0) throw new IllegalArgumentException("negative generation");
        }
    }
    /** Facts must come from the server boundary, not from a request. */
    public record Environment(Epoch epoch, boolean integrated, boolean lanPublished,
                              boolean remoteConnected, boolean privateBoundaryEstablished) {
        public Environment { Objects.requireNonNull(epoch); }
        public boolean eligible() {
            return integrated && !lanPublished && !remoteConnected && privateBoundaryEstablished;
        }
    }
    public record Ownership(Owner patch, Owner armature) {
        public Ownership { Objects.requireNonNull(patch); Objects.requireNonNull(armature); }
        public boolean unowned() { return patch == Owner.UNOWNED && armature == Owner.UNOWNED; }
    }

    /** The implementation must independently obtain trusted local model evidence,
     * never return a snapshot received from the client as authoritative evidence. */
    public interface ServerBoundary {
        Environment environment();
        Ownership ownership(String entityType);
        Optional<ModelSnapshot> authoritativeCapture(String entityType);
    }

    /** Snapshot is already immutable; digests are calculated, never supplied. */
    public record Descriptor(String entityType, String variant, Epoch epoch,
                             ModelSnapshot snapshot, SnapshotFingerprint fingerprint) {
        public Descriptor {
            Evidence.requireId(entityType, "entity type"); Evidence.requireId(variant, "variant");
            Objects.requireNonNull(epoch); Objects.requireNonNull(snapshot); Objects.requireNonNull(fingerprint);
            if (!snapshot.modelId().equals(entityType) || snapshot.generation() != epoch.generation()
                    || !snapshot.variant().value().filter(variant::equals).isPresent()
                    || !SnapshotFingerprint.of(snapshot).equals(fingerprint))
                throw new IllegalArgumentException("descriptor identity mismatch");
            if (!hasProvenVariant(snapshot) || !hasObservedGeometry(snapshot))
                throw new IllegalArgumentException("descriptor lacks local model evidence");
        }
        public static Descriptor from(String entityType, Epoch epoch, ModelSnapshot snapshot) {
            return new Descriptor(entityType, snapshot.variant().value().orElseThrow(),
                    epoch, snapshot, SnapshotFingerprint.of(snapshot));
        }
    }

    /** Opaque finite evidence: not permission to write a registry or publish an EntityPatch. */
    public static final class Candidate {
        private final LocalRigAdmission issuer;
        private final Descriptor descriptor;
        private Candidate(LocalRigAdmission issuer, Descriptor descriptor) {
            this.issuer = issuer; this.descriptor = descriptor;
        }
        public Descriptor descriptor() { return descriptor; }
    }
    public record Result(Status status, Optional<Candidate> candidate) {
        public Result {
            Objects.requireNonNull(status); Objects.requireNonNull(candidate);
            if ((status == Status.READY) != candidate.isPresent())
                throw new IllegalArgumentException("candidate/status mismatch");
        }
    }

    private final ServerBoundary server;
    private final Thread serverThread;
    private final Epoch epoch;
    private boolean closed;
    private Candidate current;

    /** Construct only at the verified server lifecycle boundary. The pure gate
     * intentionally cannot prove that this is a real Minecraft server thread. */
    public LocalRigAdmission(ServerBoundary server, Epoch epoch) {
        this.server = Objects.requireNonNull(server);
        this.epoch = Objects.requireNonNull(epoch);
        this.serverThread = Thread.currentThread();
    }

    /** Requires a fresh independent capture; a matching digest alone is insufficient. */
    public synchronized Result prepare(String entityType, ModelSnapshot client) {
        if (Thread.currentThread() != serverThread) return fail(Status.WRONG_THREAD);
        current = null;
        Status before = boundaryStatus(entityType);
        if (before != Status.READY) return fail(before);
        try {
            Optional<ModelSnapshot> trusted = server.authoritativeCapture(entityType);
            if (trusted == null || trusted.isEmpty()) return fail(Status.SOURCE_UNAVAILABLE);
            ModelSnapshot source = trusted.get();
            // A snapshot returned verbatim from the request is not independent evidence.
            if (source == client) return fail(Status.SOURCE_UNAVAILABLE);
            if (client == null || !hasProvenVariant(source) || !hasProvenVariant(client))
                return fail(Status.VARIANT_UNPROVEN);
            if (!hasObservedGeometry(source) || !hasObservedGeometry(client))
                return fail(Status.INVALID_MODEL);
            if (!entityType.equals(source.modelId()) || !entityType.equals(client.modelId())
                    || source.generation() != epoch.generation() || client.generation() != epoch.generation())
                return fail(Status.STALE);
            Descriptor expected = Descriptor.from(entityType, epoch, source);
            Descriptor observed = Descriptor.from(entityType, epoch, client);
            if (!expected.variant().equals(observed.variant())
                    || !expected.fingerprint().equals(observed.fingerprint()))
                return fail(Status.MISMATCH);
            Status after = boundaryStatus(entityType);
            if (after != Status.READY) return fail(after);
            current = new Candidate(this, expected);
            return new Result(Status.READY, Optional.of(current));
        } catch (RuntimeException | LinkageError ex) {
            return fail(Status.SOURCE_UNAVAILABLE);
        }
    }

    /** Re-check at the pre-write boundary, before *any* EF map mutation.
     * Rejected evidence is invalidated; READY is not an atomic publication guarantee. */
    public synchronized Status recheck(Candidate candidate) {
        if (Thread.currentThread() != serverThread) return Status.WRONG_THREAD;
        if (candidate == null || candidate.issuer != this || candidate != current || closed)
            return Status.STALE;
        Status status = boundaryStatus(candidate.descriptor.entityType());
        if (status == Status.READY) {
            try {
                var source = server.authoritativeCapture(candidate.descriptor.entityType());
                if (source == null || source.isEmpty()) status = Status.SOURCE_UNAVAILABLE;
                else if (!hasProvenVariant(source.get())) status = Status.VARIANT_UNPROVEN;
                else if (!hasObservedGeometry(source.get())) status = Status.INVALID_MODEL;
                else if (source.get().generation() != epoch.generation()
                        || !source.get().modelId().equals(candidate.descriptor.entityType())) status = Status.STALE;
                else if (!SnapshotFingerprint.of(source.get()).equals(candidate.descriptor.fingerprint()))
                    status = Status.MISMATCH;
                else status = boundaryStatus(candidate.descriptor.entityType());
            } catch (RuntimeException | LinkageError ex) { status = Status.SOURCE_UNAVAILABLE; }
        }
        if (status != Status.READY) current = null;
        return status;
    }

    /** Safe even if invoked by a shutdown signal on another thread; no registry writes. */
    public synchronized void invalidate() { closed = true; current = null; }

    private Status boundaryStatus(String type) {
        if (closed) return Status.STALE;
        try {
            Evidence.requireId(type, "entity type");
            Environment state = server.environment();
            if (state == null || !state.eligible()) return Status.ENVIRONMENT;
            if (!epoch.equals(state.epoch())) return Status.STALE;
            Ownership owner = server.ownership(type);
            return owner != null && owner.unowned() ? Status.READY : Status.OWNERSHIP;
        } catch (RuntimeException | LinkageError ex) {
            return Status.SOURCE_UNAVAILABLE;
        }
    }

    private static boolean hasProvenVariant(ModelSnapshot source) {
        return source.variant().value().isPresent()
                && source.variant().evidence().origin() == Evidence.Origin.AUTHORED;
    }
    private static boolean hasObservedGeometry(ModelSnapshot source) {
        return source.evidence().origin() == Evidence.Origin.AUTHORED
                && source.sourceFrame().value().isPresent()
                && source.sourceFrame().evidence().origin() == Evidence.Origin.AUTHORED
                && source.rig().joints().size() < 512
                && source.rig().joints().stream().allMatch(j -> j.evidence().origin() == Evidence.Origin.AUTHORED)
                && source.mesh().value().filter(m -> !m.faces().isEmpty() && !m.vertices().isEmpty()
                        && m.faces().size() <= 100_000 && m.vertices().size() <= 200_000).isPresent()
                && source.mesh().evidence().origin() == Evidence.Origin.AUTHORED;
    }
    private static Result fail(Status status) { return new Result(status, Optional.empty()); }
}
