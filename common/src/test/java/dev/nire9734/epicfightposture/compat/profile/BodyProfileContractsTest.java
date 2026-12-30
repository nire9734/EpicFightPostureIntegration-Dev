package dev.nire9734.epicfightposture.compat.profile;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class BodyProfileContractsTest {
    @Test
    void humanoidProfileSharedAcrossVanillaAndExtendedBackends() {
        CompatClassification vanilla = BodyProfileContracts.classify(
                ModelBackendKind.VANILLA_HUMANOID_MODEL, BodyProfileKind.HUMANOID);
        assertTrue(vanilla.accepted());
        assertTrue(vanilla.legacyVanillaPath());
        assertEquals("VANILLA_HUMANOID", BodyProfileContracts.toLegacyCategory(vanilla));

        for (ModelBackendKind backend : new ModelBackendKind[]{
                ModelBackendKind.MODEL_PART, ModelBackendKind.GECKO_LIB, ModelBackendKind.LIONFISH}) {
            CompatClassification ext = BodyProfileContracts.classify(backend, BodyProfileKind.HUMANOID);
            assertTrue(ext.accepted(), backend + " should support HUMANOID");
            assertFalse(ext.legacyVanillaPath());
            assertEquals("EXTENDED_HUMANOID", BodyProfileContracts.toLegacyCategory(ext));
        }
    }

    @Test
    void spiderProfileKeepsVanillaOnlyAndDefersExtended() {
        CompatClassification vanilla = BodyProfileContracts.classify(
                ModelBackendKind.VANILLA_SPIDER_MODEL, BodyProfileKind.SPIDER);
        assertTrue(vanilla.accepted());
        assertEquals("VANILLA_SPIDER", BodyProfileContracts.toLegacyCategory(vanilla));

        CompatClassification extModelPart = BodyProfileContracts.classify(
                ModelBackendKind.MODEL_PART, BodyProfileKind.SPIDER);
        assertFalse(extModelPart.accepted());
        assertEquals("UNSUPPORTED", BodyProfileContracts.toLegacyCategory(extModelPart));
    }

    @Test
    void mismatchesAndUnsupportedProfilesAreRejected() {
        assertFalse(BodyProfileContracts.classify(
                ModelBackendKind.VANILLA_SPIDER_MODEL, BodyProfileKind.HUMANOID).accepted());
        assertFalse(BodyProfileContracts.classify(
                ModelBackendKind.UNKNOWN, BodyProfileKind.HUMANOID).accepted());
        assertFalse(BodyProfileContracts.classify(
                ModelBackendKind.MODEL_PART, BodyProfileKind.UNSUPPORTED).accepted());
    }

    @Test
    void detectsConflictAcrossDistinctSupportedProfiles() {
        assertFalse(BodyProfileContracts.isProfileConflict(Set.of(BodyProfileKind.HUMANOID)));
        assertFalse(BodyProfileContracts.isProfileConflict(Set.of(BodyProfileKind.HUMANOID, BodyProfileKind.UNSUPPORTED)));
        assertTrue(BodyProfileContracts.isProfileConflict(Set.of(BodyProfileKind.HUMANOID, BodyProfileKind.SPIDER)));
    }
}
