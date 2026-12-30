package dev.nire9734.epicfightposture.neoforge.client;

import dev.nire9734.epicfightposture.compat.profile.BodyProfilePipeline;

import java.util.List;

/** Portable implementation of Forge's exact-one-backend admission rule. */
public final class NeoForgeBackendSelection {
    public static <T> T unique(List<? extends T> prepared) {
        return BodyProfilePipeline.uniqueBackend(prepared);
    }

    private NeoForgeBackendSelection() {}
}
