package dev.nire9734.epicfightposture.compat.profile;

import dev.nire9734.epicfightposture.compat.humanoid.rig.ConservativeHumanoidSemanticAnalyzer;
import dev.nire9734.epicfightposture.compat.humanoid.rig.HumanoidSemanticAnalysis;
import dev.nire9734.epicfightposture.compat.humanoid.rig.HumanoidSkeletonResolver;
import dev.nire9734.epicfightposture.compat.humanoid.rig.SourceRigSnapshot;
import dev.nire9734.epicfightposture.compat.humanoid.skeleton.HumanoidSkeletonDescriptor;

import java.util.Objects;

/**
 * Concrete {@link BodyProfileDetector} for {@link BodyProfileKind#HUMANOID},
 * reusing EFPI 3.4.1's conservative semantic analyzer and skeleton resolver
 * independently of the model acquisition backend.
 */
public final class HumanoidBodyProfileDetector
        implements BodyProfileDetector<HumanoidBodyProfileDetector.HumanoidRigArtifact> {
    public static final HumanoidBodyProfileDetector INSTANCE = new HumanoidBodyProfileDetector();

    public record HumanoidRigArtifact(
            SourceRigSnapshot snapshot,
            HumanoidSemanticAnalysis analysis,
            HumanoidSkeletonDescriptor descriptor
    ) {
        public HumanoidRigArtifact {
            Objects.requireNonNull(snapshot, "snapshot");
            Objects.requireNonNull(analysis, "analysis");
            Objects.requireNonNull(descriptor, "descriptor");
        }
    }

    @Override
    public BodyProfileKind profile() {
        return BodyProfileKind.HUMANOID;
    }

    @Override
    public DetectionResult<HumanoidRigArtifact> detect(ModelBackendKind backend, SourceRigSnapshot snapshot) {
        Objects.requireNonNull(backend, "backend");
        Objects.requireNonNull(snapshot, "snapshot");
        try {
            HumanoidSemanticAnalysis analysis = ConservativeHumanoidSemanticAnalyzer.INSTANCE.analyze(snapshot);
            HumanoidSkeletonDescriptor descriptor = HumanoidSkeletonResolver.resolve(snapshot, analysis);
            return DetectionResult.accepted(
                    backend,
                    BodyProfileKind.HUMANOID,
                    new HumanoidRigArtifact(snapshot, analysis, descriptor),
                    "accepted:humanoid_" + backend.id()
            );
        } catch (IllegalArgumentException rejected) {
            String msg = rejected.getMessage();
            return DetectionResult.rejected(
                    backend,
                    BodyProfileKind.HUMANOID,
                    "rejected:humanoid_analysis" + (msg == null || msg.isBlank() ? "" : ":" + msg)
            );
        }
    }

    private HumanoidBodyProfileDetector() {}
}
