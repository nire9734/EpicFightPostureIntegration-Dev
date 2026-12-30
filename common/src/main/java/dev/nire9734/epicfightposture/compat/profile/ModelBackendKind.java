package dev.nire9734.epicfightposture.compat.profile;

/**
 * Identifies how a source entity model is implemented / rendered, independently
 * of what body profile (humanoid, spider, etc.) it represents.
 */
public enum ModelBackendKind {
    VANILLA_HUMANOID_MODEL("vanilla_humanoid_model", true),
    VANILLA_SPIDER_MODEL("vanilla_spider_model", true),
    MODEL_PART("modelpart", false),
    GECKO_LIB("geckolib", false),
    LIONFISH("lionfish", false),
    UNKNOWN("unknown", false);

    private final String id;
    private final boolean legacyVanilla;

    ModelBackendKind(String id, boolean legacyVanilla) {
        this.id = id;
        this.legacyVanilla = legacyVanilla;
    }

    public String id() {
        return id;
    }

    public boolean isLegacyVanilla() {
        return legacyVanilla;
    }

    public static ModelBackendKind fromBackendId(String id) {
        if (id == null || id.isBlank()) return UNKNOWN;
        for (ModelBackendKind kind : values()) {
            if (kind.id.equals(id)) return kind;
        }
        return UNKNOWN;
    }
}
