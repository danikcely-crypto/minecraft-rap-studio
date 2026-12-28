package com.danikcely.mrs.core.sequencer;

import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class StepPatternTest {
    @Test void storesVelocityAndProbability() {
        var pattern = new StepPattern(UUID.randomUUID(), "Kick", 16,
                List.of(new StepEvent(0, 110, 1.0, 0)));
        assertTrue(pattern.isActive(0));
        assertFalse(pattern.isActive(1));
    }
    @Test void togglesStepsWithoutMutatingOriginalPattern() {
        var pattern = new StepPattern(UUID.randomUUID(), "Kick", 16, List.of());
        var enabled = pattern.toggleStep(3);
        assertTrue(enabled.isActive(3));
        assertFalse(pattern.isActive(3));
        assertFalse(enabled.toggleStep(3).isActive(3));
    }

    @Test void replacesStepVelocityAndSupportsClearing() {
        var pattern = new StepPattern(UUID.randomUUID(), "Snare", 16, List.of())
                .setStep(4, 70).setStep(4, 115);
        assertEquals(1, pattern.events().size());
        assertEquals(115, pattern.events().getFirst().velocity());
        assertTrue(pattern.clear().events().isEmpty());
    }

    @Test void rejectsOutOfRangeStepAccess() {
        var pattern = new StepPattern(UUID.randomUUID(), "Hat", 8, List.of());
        assertThrows(IllegalArgumentException.class, () -> pattern.toggleStep(8));
    }

    @Test void rejectsDuplicateStepIndices() {
        assertThrows(IllegalArgumentException.class, () -> new StepPattern(UUID.randomUUID(), "Bad", 16,
                List.of(new StepEvent(0, 100, 1, 0), new StepEvent(0, 90, 1, 0))));
    }
}
