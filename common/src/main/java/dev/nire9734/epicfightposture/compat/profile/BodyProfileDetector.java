package dev.nire9734.epicfightposture.compat.profile;

import dev.nire9734.epicfightposture.compat.humanoid.rig.SourceRigSnapshot;

import java.util.Objects;

/**
 * Body-profile-specific recognizer and rig-descriptor builder operating strictly
 * on EFPI's common {@link SourceRigSnapshot}.
 *
 * <p>Implementations do not depend on {@code ModelPart}, GeckoLib, or Lionfish
 * classes. Adding a new body profile (e.g. spider, quadruped, dragon) therefore
 * requires registering a new detector rather than rewriting model backends.</p>
 */
public interface BodyProfileDetector<A> {
    BodyProfileKind profile();

    DetectionResult<A> detect(ModelBackendKind backend, SourceRigSnapshot snapshot);

    record DetectionResult<A>(
            boolean matched,
            CompatClassification classification,
            A artifact,
            String reason
    ) {
        public DetectionResult {
            Objects.requireNonNull(classification, "classification");
            if (reason == null || reason.isBlank()) {
                throw new IllegalArgumentException("reason must not be blank");
            }
        }

        public static <A> DetectionResult<A> accepted(
                ModelBackendKind backend, BodyProfileKind profile, A artifact, String reason) {
            Objects.requireNonNull(artifact, "artifact");
            CompatClassification cls = BodyProfileContracts.classify(backend, profile);
            if (!cls.accepted()) {
                return new DetectionResult<>(true, cls, null, cls.reason());
            }
            return new DetectionResult<>(true, cls, artifact, reason);
        }

        public static <A> DetectionResult<A> rejected(
                ModelBackendKind backend, BodyProfileKind profile, String reason) {
            return new DetectionResult<>(true,
                    CompatClassification.rejected(profile, backend, reason), null, reason);
        }

        public static <A> DetectionResult<A> unmatched(
                ModelBackendKind backend, BodyProfileKind profile, String reason) {
            return new DetectionResult<>(false,
                    CompatClassification.unsupported(backend, reason), null, reason);
        }
    }
}
