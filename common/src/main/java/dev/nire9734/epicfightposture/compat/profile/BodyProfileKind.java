package dev.nire9734.epicfightposture.compat.profile;

/**
 * Identifies the semantic body-plan profile used for rig/mesh/animation
 * compatibility, independently of which model library rendered the entity.
 *
 * <p>Vanilla and extended humanoids share {@link #HUMANOID}; registration and
 * configuration differences remain explicitly tracked on
 * {@link CompatClassification#legacyVanillaPath()}.</p>
 */
public enum BodyProfileKind {
    HUMANOID("humanoid"),
    SPIDER("spider"),
    UNSUPPORTED("unsupported");

    private final String id;

    BodyProfileKind(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    public boolean isSupported() {
        return this != UNSUPPORTED;
    }
}
