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

    @Test void probabilityAndMicroTimingAreEditableAndPreserved() {
        var pattern = new StepPattern(UUID.randomUUID(), "Hat", 16, List.of())
                .setStep(3, 90)
                .setProbability(3, 0.35)
                .setMicroOffset(3, -12);
        var event = pattern.events().getFirst();
        assertEquals(0.35, event.probability());
        assertEquals(-12, event.microOffsetTicks());

        var changedVelocity = pattern.setStep(3, 110).events().getFirst();
        assertEquals(110, changedVelocity.velocity());
        assertEquals(0.35, changedVelocity.probability());
        assertEquals(-12, changedVelocity.microOffsetTicks());
    }

    @Test void rotationWrapsEventsAndSupportsNegativeAmounts() {
        var pattern = new StepPattern(UUID.randomUUID(), "Kick", 8,
                List.of(new StepEvent(0, 100, 1.0, 0), new StepEvent(7, 80, 0.5, 2)));
        var rotated = pattern.rotate(2);
        assertTrue(rotated.isActive(2));
        assertTrue(rotated.isActive(1));
        assertFalse(rotated.isActive(0));
        assertTrue(pattern.rotate(-1).isActive(6));
        assertEquals(pattern, pattern.rotate(8));
    }

    @Test void velocityHumanizeIsDeterministicAndKeepsOtherEventData() {
        var pattern = new StepPattern(UUID.randomUUID(), "Snare", 16,
                List.of(new StepEvent(4, 126, 0.7, -3), new StepEvent(9, 2, 0.4, 5)));
        var first = pattern.humanizeVelocity(20, 42L);
        var second = pattern.humanizeVelocity(20, 42L);
        assertEquals(first, second);
        assertTrue(first.events().stream().allMatch(event -> event.velocity() >= 0 && event.velocity() <= 127));
        assertEquals(0.7, first.events().getFirst().probability());
        assertEquals(-3, first.events().getFirst().microOffsetTicks());
        assertEquals(126, pattern.events().getFirst().velocity());
        assertThrows(IllegalArgumentException.class, () -> pattern.humanizeVelocity(128, 1L));
    }

    @Test void rejectsInvalidProbability() {
        var pattern = new StepPattern(UUID.randomUUID(), "Hat", 8, List.of());
        assertThrows(IllegalArgumentException.class, () -> pattern.setProbability(2, 1.1));
        assertThrows(IllegalArgumentException.class, () -> pattern.setProbability(8, 0.5));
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
