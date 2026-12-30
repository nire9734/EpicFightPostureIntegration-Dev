package dev.nire9734.epicfightposture.compat.profile;

import dev.nire9734.epicfightposture.compat.humanoid.rig.SourceNodeSnapshot;
import dev.nire9734.epicfightposture.compat.humanoid.rig.SourceRigSnapshot;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.BodyBounds;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.RigidTransform;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonKey;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonQuat;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.SkeletonVec3;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class BodyProfilePipelineTest {
    private static SourceNodeSnapshot node(String id, String name, String parent, float x, float y, float z, float w, float h, float d) {
        return new SourceNodeSnapshot(
                id, name, parent,
                new RigidTransform(new SkeletonVec3(x, y, z), new SkeletonQuat(0, 0, 0, 1)),
                new BodyBounds(new SkeletonVec3(x - w, y - h, z - d), new SkeletonVec3(x + w, y + h, z + d)),
                true
        );
    }

    private static SourceRigSnapshot minimalHumanoidRig() {
        Map<String, SourceNodeSnapshot> nodes = new LinkedHashMap<>();
        nodes.put("r0", node("r0", "root", null, 0, 0, 0, 0.25f, 0.05f, 0.12f));
        nodes.put("body", node("body", "body", "r0", 0, 1.1f, 0, 0.25f, 0.35f, 0.12f));
        nodes.put("head", node("head", "head", "body", 0, 1.7f, 0, 0.25f, 0.25f, 0.25f));
        nodes.put("rarm", node("rarm", "right_arm", "body", 0.38f, 1.1f, 0, 0.12f, 0.35f, 0.12f));
        nodes.put("larm", node("larm", "left_arm", "body", -0.38f, 1.1f, 0, 0.12f, 0.35f, 0.12f));
        nodes.put("rleg", node("rleg", "right_leg", "r0", 0.13f, 0.38f, 0, 0.12f, 0.38f, 0.12f));
        nodes.put("lleg", node("lleg", "left_leg", "r0", -0.13f, 0.38f, 0, 0.12f, 0.38f, 0.12f));
        return new SourceRigSnapshot(
                new SkeletonKey("test:humanoid", "sig"),
                nodes,
                new BodyBounds(new SkeletonVec3(-0.5f, 0, -0.25f), new SkeletonVec3(0.5f, 1.95f, 0.25f)),
                false
        );
    }

    private static SourceRigSnapshot nonHumanoidRig() {
        Map<String, SourceNodeSnapshot> nodes = new LinkedHashMap<>();
        nodes.put("r0", node("r0", "segment_0", null, 0, 0.2f, 0, 0.2f, 0.2f, 0.2f));
        nodes.put("r1", node("r1", "segment_1", "r0", 0, 0.2f, 0.4f, 0.2f, 0.2f, 0.2f));
        return new SourceRigSnapshot(
                new SkeletonKey("test:worm", "sig"),
                nodes,
                new BodyBounds(new SkeletonVec3(-0.2f, 0, -0.2f), new SkeletonVec3(0.2f, 0.4f, 0.6f)),
                false
        );
    }

    @Test
    void acceptsHumanoidSnapshotAcrossAllExtendedBackends() {
        BodyProfilePipeline pipeline = BodyProfilePipeline.defaultHumanoidPipeline();
        SourceRigSnapshot rig = minimalHumanoidRig();
        for (ModelBackendKind backend : new ModelBackendKind[]{
                ModelBackendKind.MODEL_PART, ModelBackendKind.GECKO_LIB, ModelBackendKind.LIONFISH}) {
            BodyProfilePipeline.Outcome outcome = pipeline.evaluate(backend, rig);
            assertTrue(outcome.accepted(), backend + " should accept humanoid snapshot: " + outcome.reason());
            assertEquals(BodyProfileKind.HUMANOID, outcome.classification().profile());
            assertEquals(backend, outcome.classification().backend());
            assertInstanceOf(HumanoidBodyProfileDetector.HumanoidRigArtifact.class, outcome.artifact());
        }
    }

    @Test
    void rejectsNonHumanoidSnapshotWithExplicitReason() {
        BodyProfilePipeline.Outcome outcome = BodyProfilePipeline.defaultHumanoidPipeline()
                .evaluate(ModelBackendKind.MODEL_PART, nonHumanoidRig());
        assertFalse(outcome.accepted());
        assertTrue(outcome.reason().startsWith("rejected:humanoid_analysis"), outcome.reason());
    }

    @Test
    void rejectsAmbiguousTargetAcceptedByTwoDistinctProfiles() {
        BodyProfileDetector<String> secondProfile = new BodyProfileDetector<>() {
            @Override public BodyProfileKind profile() { return BodyProfileKind.SPIDER; }
            @Override public DetectionResult<String> detect(ModelBackendKind backend, SourceRigSnapshot snapshot) {
                return DetectionResult.accepted(ModelBackendKind.VANILLA_SPIDER_MODEL, BodyProfileKind.SPIDER, "dup", "dup");
            }
        };
        BodyProfilePipeline pipeline = new BodyProfilePipeline(List.of(HumanoidBodyProfileDetector.INSTANCE, secondProfile));
        BodyProfilePipeline.Outcome outcome = pipeline.evaluate(ModelBackendKind.MODEL_PART, minimalHumanoidRig());
        assertFalse(outcome.accepted());
        assertEquals("rejected:ambiguous_profiles", outcome.reason());
    }

    @Test
    void uniqueBackendEnforcesExactOneCandidate() {
        assertNull(BodyProfilePipeline.uniqueBackend(null));
        assertNull(BodyProfilePipeline.uniqueBackend(List.of()));
        assertEquals("only", BodyProfilePipeline.uniqueBackend(List.of("only")));
        assertNull(BodyProfilePipeline.uniqueBackend(List.of("a", "b")));
    }
}
