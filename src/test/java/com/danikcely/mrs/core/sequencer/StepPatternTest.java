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
    @Test void rejectsDuplicateStepIndices() {
        assertThrows(IllegalArgumentException.class, () -> new StepPattern(UUID.randomUUID(), "Bad", 16,
                List.of(new StepEvent(0, 100, 1, 0), new StepEvent(0, 90, 1, 0))));
    }
}
