package dev.nire9734.epicfightposture.compat.profile;

import java.util.Objects;

/**
 * Decoupled compatibility classification pairing a model acquisition backend
 * with a body-profile contract and an explicit decision reason.
 */
public record CompatClassification(
        BodyProfileKind profile,
        ModelBackendKind backend,
        boolean legacyVanillaPath,
        boolean accepted,
        String reason
) {
    public CompatClassification {
        Objects.requireNonNull(profile, "profile");
        Objects.requireNonNull(backend, "backend");
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("reason must not be blank");
        }
    }

    public static CompatClassification supported(
            BodyProfileKind profile, ModelBackendKind backend, boolean legacyVanillaPath, String reason) {
        if (!profile.isSupported()) {
            throw new IllegalArgumentException("Cannot accept UNSUPPORTED body profile");
        }
        return new CompatClassification(profile, backend, legacyVanillaPath, true, reason);
    }

    public static CompatClassification rejected(
            BodyProfileKind profile, ModelBackendKind backend, String reason) {
        return new CompatClassification(profile, backend, backend.isLegacyVanilla(), false, reason);
    }

    public static CompatClassification unsupported(ModelBackendKind backend, String reason) {
        return new CompatClassification(BodyProfileKind.UNSUPPORTED, backend, false, false, reason);
    }
}
