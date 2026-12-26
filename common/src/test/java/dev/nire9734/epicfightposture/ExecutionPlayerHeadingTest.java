package dev.nire9734.epicfightposture;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ExecutionPlayerHeadingTest {
    @Test void serverRequiresConfirmedTaskAndActiveAction() {
        assertFalse(ExecutionPlayerHeading.retain(false, true, false, true));
        assertFalse(ExecutionPlayerHeading.retain(false, true, true, false));
        assertTrue(ExecutionPlayerHeading.retain(false, true, true, true));
    }

    @Test void exactCeClassNotAnArbitraryAddonClass() {
        assertTrue(ExecutionInputAuthority.isNativeExecutorClass(
                net.shelmarow.combat_evolution.gameassets.animation.ExecutionAttackAnimation.class));
        assertFalse(ExecutionInputAuthority.isNativeExecutorClass(Object.class));
        assertFalse(ExecutionInputAuthority.isNativeExecutorClass(null));
    }

    @Test void clientUsesExactExecutorClassAndReleasesAtEnd() {
        // The class gate is independent of an animation provider's registry namespace.
        assertTrue(ExecutionPlayerHeading.retain(true, true, false, true));
        assertFalse(ExecutionPlayerHeading.retain(true, false, false, true));
        assertFalse(ExecutionPlayerHeading.retain(false, false, true, true));
        assertFalse(ExecutionPlayerHeading.retain(true, true, false, false));
    }
    @Test void startupOnlyDefaultProviderAndLockedTurning() {
        assertTrue(ExecutionPlayerHeading.startupEligible(true, false, true, true, true));
        assertFalse(ExecutionPlayerHeading.startupEligible(false, false, true, true, true));
        assertFalse(ExecutionPlayerHeading.startupEligible(true, true, true, true, true));
        assertFalse(ExecutionPlayerHeading.startupEligible(true, false, false, true, true));
        assertFalse(ExecutionPlayerHeading.startupEligible(true, false, true, false, true));
        assertFalse(ExecutionPlayerHeading.startupEligible(true, false, true, true, false));
    }

    @Test void packetChangeUsesCircularAnglesAndRejectsNonfiniteInput() {
        assertFalse(ExecutionPlayerHeading.packetWouldChange(38.658463F, 38.658463F, false));
        assertFalse(ExecutionPlayerHeading.packetWouldChange(180F, -180F, false));
        assertTrue(ExecutionPlayerHeading.packetWouldChange(38.658463F, -14.637466F, false));
        assertTrue(ExecutionPlayerHeading.packetWouldChange(0F, Float.NaN, false));
        assertTrue(ExecutionPlayerHeading.packetWouldChange(0F, 0F, true));
        assertFalse(ExecutionPlayerHeading.packetWouldChange(Float.NaN, 0F, true));
    }
}
