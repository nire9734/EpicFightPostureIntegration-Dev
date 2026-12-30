package dev.nire9734.epicfightposture.compat.profile;

import dev.nire9734.epicfightposture.compat.humanoid.rig.SourceRigSnapshot;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Evaluates a common {@link SourceRigSnapshot} against registered
 * {@link BodyProfileDetector}s without coupling detection to any model library.
 *
 * <p>Enforces exact-one-profile admission: targets accepted by multiple distinct
 * supported body profiles are held conservatively as ambiguous.</p>
 */
public final class BodyProfilePipeline {
    private final List<BodyProfileDetector<?>> detectors;

    public BodyProfilePipeline(List<? extends BodyProfileDetector<?>> detectors) {
        Objects.requireNonNull(detectors, "detectors");
        this.detectors = List.copyOf(detectors);
    }

    /** Default active body-profile pipeline (currently HUMANOID; extensible for future profiles). */
    public static BodyProfilePipeline defaultPipeline() {
        return defaultHumanoidPipeline();
    }

    public static BodyProfilePipeline defaultHumanoidPipeline() {
        return new BodyProfilePipeline(List.of(HumanoidBodyProfileDetector.INSTANCE));
    }

    /** Exact-one-backend admission rule shared between Forge and NeoForge. */
    public static <T> T uniqueBackend(List<? extends T> prepared) {
        return prepared != null && prepared.size() == 1 ? prepared.get(0) : null;
    }

    public record Outcome(
            boolean accepted,
            CompatClassification classification,
            Object artifact,
            String reason
    ) {
        public Outcome {
            Objects.requireNonNull(classification, "classification");
            if (reason == null || reason.isBlank()) {
                throw new IllegalArgumentException("reason must not be blank");
            }
        }
    }

    public Outcome evaluate(ModelBackendKind backend, SourceRigSnapshot snapshot) {
        Objects.requireNonNull(backend, "backend");
        Objects.requireNonNull(snapshot, "snapshot");

        List<BodyProfileDetector.DetectionResult<?>> accepted = new ArrayList<>();
        Set<BodyProfileKind> acceptedProfiles = new LinkedHashSet<>();
        String firstRejection = null;

        for (BodyProfileDetector<?> detector : detectors) {
            BodyProfileDetector.DetectionResult<?> result = detector.detect(backend, snapshot);
            if (!result.matched()) continue;
            if (result.classification().accepted() && result.artifact() != null) {
                accepted.add(result);
                acceptedProfiles.add(result.classification().profile());
            } else if (firstRejection == null) {
                firstRejection = result.reason();
            }
        }

        if (BodyProfileContracts.isProfileConflict(acceptedProfiles) || accepted.size() > 1) {
            return new Outcome(
                    false,
                    CompatClassification.unsupported(backend, "rejected:ambiguous_profiles"),
                    null,
                    "rejected:ambiguous_profiles"
            );
        }
        if (accepted.size() == 1) {
            BodyProfileDetector.DetectionResult<?> winner = accepted.get(0);
            return new Outcome(true, winner.classification(), winner.artifact(), winner.reason());
        }
        String reason = firstRejection != null ? firstRejection : "unsupported:no_matching_profile";
        return new Outcome(false, CompatClassification.unsupported(backend, reason), null, reason);
    }
}
