package dev.nire9734.epicfightposture.animation.core;

import dev.nire9734.epicfightposture.animation.registry.GenericArmatureAdapter;
import dev.nire9734.epicfightposture.compat.humanoid.client.ModelPartSnapshotAdapter;
import net.minecraft.client.model.SilverfishModel;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static dev.nire9734.epicfightposture.animation.core.LocalRigAdmission.*;
import static org.junit.jupiter.api.Assertions.*;

class LocalRigAdmissionTest {
    private static final String TYPE = "minecraft:silverfish";
    private static final Epoch EPOCH = new Epoch(new UUID(1, 2), new UUID(3, 4), 1);
    private static final Evidence VARIANT = new Evidence(Evidence.Origin.AUTHORED, "test", "finite baked fixture only");
    private static ModelSnapshot capture(long generation, String variant) {
        var model = new SilverfishModel<>(SilverfishModel.createBodyLayer().bakeRoot());
        var observation = variant == null
                ? Evidence.Observation.<String>unknown(new Evidence(Evidence.Origin.UNKNOWN, "test", "unproven"))
                : Evidence.Observation.present(variant, VARIANT);
        return ModelPartSnapshotAdapter.capture(model, TYPE, observation, generation);
    }
    private static final class Boundary implements ServerBoundary {
        Environment environment = new Environment(EPOCH, true, false, false, true);
        Ownership owner = new Ownership(Owner.UNOWNED, Owner.UNOWNED);
        ModelSnapshot trusted = capture(1, "fixture");
        @Override public Environment environment() { return environment; }
        @Override public Ownership ownership(String type) { return owner; }
        @Override public Optional<ModelSnapshot> authoritativeCapture(String type) { return Optional.ofNullable(trusted); }
    }
    @Test void independentFiniteSilverfishEvidenceAndActualEfArmatures() {
        var b = new Boundary(); var client = capture(1, "fixture");
        var gate = new LocalRigAdmission(b, EPOCH);
        var candidate = gate.prepare(TYPE, client).candidate().orElseThrow();
        assertSame(b.trusted, candidate.descriptor().snapshot());
        assertNotSame(b.trusted, client);
        assertEquals(Status.READY, gate.recheck(candidate));
        var serverArmature = GenericArmatureAdapter.create("efpi:test", candidate.descriptor().snapshot());
        var clientArmature = GenericArmatureAdapter.create("efpi:test", client);
        assertEquals(11, client.rig().joints().size());
        assertEquals(12, serverArmature.armature().getJointNumber());
        assertEquals(12, clientArmature.armature().getJointNumber());
        assertNotSame(serverArmature.armature(), clientArmature.armature());
        assertNotSame(serverArmature.armature().rootJoint, clientArmature.armature().rootJoint);
        assertEquals(serverArmature.bindings(), clientArmature.bindings());
        assertEquals(SnapshotFingerprint.of(GenericArmatureAdapter.captureNative(serverArmature.armature(), TYPE, 1)),
                SnapshotFingerprint.of(GenericArmatureAdapter.captureNative(clientArmature.armature(), TYPE, 1)));
        assertTrue(serverArmature.maxBindError() < 2e-5);
        assertTrue(clientArmature.maxInverseError() < 2e-5);
    }
    @Test void missingSourceAndEchoRejected() {
        var b = new Boundary(); var client = capture(1, "fixture");
        var gate = new LocalRigAdmission(b, EPOCH);
        b.trusted = null;
        assertEquals(Status.SOURCE_UNAVAILABLE, gate.prepare(TYPE, client).status());
        b.trusted = client;
        assertEquals(Status.SOURCE_UNAVAILABLE, gate.prepare(TYPE, client).status());
    }
    @Test void unknownVariantAndMismatchRejected() {
        var b = new Boundary(); var gate = new LocalRigAdmission(b, EPOCH);
        assertEquals(Status.VARIANT_UNPROVEN, gate.prepare(TYPE, capture(1, null)).status());
        assertEquals(Status.MISMATCH, gate.prepare(TYPE, capture(1, "other")).status());
        b.trusted = capture(1, null);
        assertEquals(Status.VARIANT_UNPROVEN, gate.prepare(TYPE, capture(1, "fixture")).status());
    }
    @Test void ownershipBothMapsAndLateConflict() {
        var b = new Boundary(); var gate = new LocalRigAdmission(b, EPOCH);
        for (Owner owner : Owner.values()) {
            if (owner == Owner.UNOWNED) continue;
            b.owner = new Ownership(owner, Owner.UNOWNED);
            assertEquals(Status.OWNERSHIP, gate.prepare(TYPE, capture(1, "fixture")).status());
            b.owner = new Ownership(Owner.UNOWNED, owner);
            assertEquals(Status.OWNERSHIP, gate.prepare(TYPE, capture(1, "fixture")).status());
        }
        b.owner = new Ownership(Owner.UNOWNED, Owner.UNOWNED);
        var c = gate.prepare(TYPE, capture(1, "fixture")).candidate().orElseThrow();
        b.owner = new Ownership(Owner.EXTERNAL, Owner.UNOWNED);
        assertEquals(Status.OWNERSHIP, gate.recheck(c));
        b.owner = new Ownership(Owner.UNOWNED, Owner.UNOWNED);
        assertEquals(Status.STALE, gate.recheck(c));
    }
    @Test void allNonPrivateModesDeniedAndLateLanInvalidates() {
        var b = new Boundary(); var gate = new LocalRigAdmission(b, EPOCH);
        for (var e : new Environment[]{
                new Environment(EPOCH, false, false, false, true),
                new Environment(EPOCH, true, true, false, true),
                new Environment(EPOCH, true, false, true, true),
                new Environment(EPOCH, true, false, false, false)}) {
            b.environment = e;
            assertEquals(Status.ENVIRONMENT, gate.prepare(TYPE, capture(1, "fixture")).status());
        }
        b.environment = new Environment(EPOCH, true, false, false, true);
        var c = gate.prepare(TYPE, capture(1, "fixture")).candidate().orElseThrow();
        b.environment = new Environment(EPOCH, true, true, false, true);
        assertEquals(Status.ENVIRONMENT, gate.recheck(c));
    }
    @Test void epochWrongTypeAndClosedSessionRejected() {
        var b = new Boundary(); var gate = new LocalRigAdmission(b, EPOCH);
        assertEquals(Status.STALE, gate.prepare(TYPE, capture(2, "fixture")).status());
        assertEquals(Status.STALE, gate.prepare("test:other", capture(1, "fixture")).status());
        var c = gate.prepare(TYPE, capture(1, "fixture")).candidate().orElseThrow();
        b.environment = new Environment(new Epoch(EPOCH.session(), EPOCH.world(), 2), true, false, false, true);
        assertEquals(Status.STALE, gate.recheck(c));
        gate.invalidate();
        b.environment = new Environment(EPOCH, true, false, false, true);
        assertEquals(Status.STALE, gate.prepare(TYPE, capture(1, "fixture")).status());
    }
    @Test void wrongThreadAndForeignCandidateDenied() throws InterruptedException {
        var b = new Boundary(); var gate = new LocalRigAdmission(b, EPOCH);
        var client = capture(1, "fixture");
        var c = gate.prepare(TYPE, client).candidate().orElseThrow();
        assertEquals(Status.STALE, new LocalRigAdmission(b, EPOCH).recheck(c));
        var result = new AtomicReference<Status>();
        Thread thread = new Thread(() -> result.set(gate.prepare(TYPE, client).status()));
        thread.start(); thread.join();
        assertEquals(Status.WRONG_THREAD, result.get());
        assertEquals(Status.READY, gate.recheck(c));
    }
    @Test void authoritativeChangesWithoutEpochInvalidateCandidate() {
        var b = new Boundary(); var gate = new LocalRigAdmission(b, EPOCH);
        var candidate = gate.prepare(TYPE, capture(1, "fixture")).candidate().orElseThrow();
        b.trusted = capture(1, "different");
        assertEquals(Status.MISMATCH, gate.recheck(candidate));
        assertEquals(Status.STALE, gate.recheck(candidate));
    }
    @Test void sourceExceptionFailsClosed() {
        var b = new Boundary(); var gate = new LocalRigAdmission(new ServerBoundary() {
            @Override public Environment environment() { return b.environment; }
            @Override public Ownership ownership(String type) { return b.owner; }
            @Override public Optional<ModelSnapshot> authoritativeCapture(String type) {
                throw new IllegalStateException("fixture failure");
            }
        }, EPOCH);
        var result = gate.prepare(TYPE, capture(1, "fixture"));
        assertEquals(Status.SOURCE_UNAVAILABLE, result.status());
        assertTrue(result.candidate().isEmpty());
    }
    @Test void fingerprintsCannotBeForgedAndNewPrepareInvalidatesPrevious() {
        var b = new Boundary(); var gate = new LocalRigAdmission(b, EPOCH);
        var c = gate.prepare(TYPE, capture(1, "fixture")).candidate().orElseThrow();
        assertThrows(IllegalArgumentException.class, () -> new Descriptor(TYPE, "fixture", EPOCH, b.trusted,
                new SnapshotFingerprint("x","x","x","x")));
        var newer = gate.prepare(TYPE, capture(1, "fixture")).candidate().orElseThrow();
        assertEquals(Status.STALE, gate.recheck(c));
        assertEquals(Status.READY, gate.recheck(newer));
    }
}
