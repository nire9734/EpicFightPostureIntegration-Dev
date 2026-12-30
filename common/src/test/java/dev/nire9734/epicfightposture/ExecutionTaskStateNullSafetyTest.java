package dev.nire9734.epicfightposture;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ExecutionTaskStateNullSafetyTest {
    @Test
    void nullOrUnregisteredAnimationNamesNeverMatch() {
        ResourceLocation clip = ResourceLocation.tryParse("combat_evolution:biped/execution/sword");
        assertNotNull(clip);

        assertFalse(ExecutionTaskState.matchesAnimationName(clip.toString(), null));
        assertFalse(ExecutionTaskState.matchesAnimationName((String) null, clip));
        assertFalse(ExecutionTaskState.matchesAnimationName((String) null, null));
        assertFalse(ExecutionTaskState.matchesAnimationName((ResourceLocation) null, clip));
        assertFalse(ExecutionTaskState.matchesAnimationName(clip, null));
        assertFalse(ExecutionTaskState.matchesAnimationName((ResourceLocation) null, null));

        assertFalse(ExecutionTaskState.matchesAnimationName("combat_evolution:other", clip));
        assertTrue(ExecutionTaskState.matchesAnimationName(clip.toString(), clip));
        assertTrue(ExecutionTaskState.matchesAnimationName(clip, clip));
    }

    @Test
    void matchesPlaybackHandlesNullEntityAndNullExpectedSafely() {
        assertFalse(ExecutionTaskState.matchesPlayback(null, "combat_evolution:biped/execution/sword"));
        assertFalse(ExecutionTaskState.matchesPlayback(null, null));
    }
}
