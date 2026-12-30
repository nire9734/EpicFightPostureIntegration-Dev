package dev.nire9734.epicfightposture.compat.profile;

import java.util.Objects;
import java.util.Set;

/**
 * Central mapping between decoupled ({@link ModelBackendKind},
 * {@link BodyProfileKind}) classifications and EFPI's legacy wire/config
 * compatibility categories.
 *
 * <p>Preserves existing dedicated-server discovery protocol categories
 * ({@code VANILLA_HUMANOID}, {@code EXTENDED_HUMANOID}, {@code VANILLA_SPIDER})
 * without binding body-profile recognition to a single model library.</p>
 */
public final class BodyProfileContracts {
    private BodyProfileContracts() {}

    public static CompatClassification classify(ModelBackendKind backend, BodyProfileKind profile) {
        Objects.requireNonNull(backend, "backend");
        Objects.requireNonNull(profile, "profile");
        if (!profile.isSupported() || backend == ModelBackendKind.UNKNOWN) {
            return CompatClassification.unsupported(backend, "unsupported:profile_or_backend");
        }
        if (profile == BodyProfileKind.SPIDER) {
            if (backend == ModelBackendKind.VANILLA_SPIDER_MODEL) {
                return CompatClassification.supported(profile, backend, true, "supported:vanilla_spider");
            }
            return CompatClassification.rejected(profile, backend, "held:extended_spider_deferred");
        }
        // HUMANOID profile is supported across vanilla HumanoidModel and extended backends.
        boolean legacyVanilla = backend == ModelBackendKind.VANILLA_HUMANOID_MODEL;
        if (backend == ModelBackendKind.VANILLA_SPIDER_MODEL) {
            return CompatClassification.rejected(profile, backend, "rejected:backend_profile_mismatch");
        }
        return CompatClassification.supported(
                profile,
                backend,
                legacyVanilla,
                legacyVanilla ? "supported:vanilla_humanoid" : "supported:extended_humanoid_" + backend.id()
        );
    }

    /**
     * Returns true when multiple distinct supported body profiles match the same
     * entity type (ambiguous targets must be held conservatively).
     */
    public static boolean isProfileConflict(Set<BodyProfileKind> matchedProfiles) {
        if (matchedProfiles == null || matchedProfiles.size() <= 1) return false;
        long supported = matchedProfiles.stream().filter(BodyProfileKind::isSupported).count();
        return supported > 1;
    }

    /** Maps a supported classification back to EFPI's legacy category key. */
    public static String toLegacyCategory(CompatClassification classification) {
        Objects.requireNonNull(classification, "classification");
        if (!classification.accepted()) {
            return "UNSUPPORTED";
        }
        return switch (classification.profile()) {
            case HUMANOID -> classification.legacyVanillaPath() ? "VANILLA_HUMANOID" : "EXTENDED_HUMANOID";
            case SPIDER -> "VANILLA_SPIDER";
            case UNSUPPORTED -> "UNSUPPORTED";
        };
    }
}
