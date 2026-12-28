package com.danikcely.mrs.audio.scheduling;

import com.danikcely.mrs.core.sequencer.StepEvent;
import com.danikcely.mrs.core.sequencer.StepPattern;
import com.danikcely.mrs.core.time.TempoMap;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class StepEventSchedulerTest {
    @Test void convertsStepsToMidiEvents() {
        var pattern = new StepPattern(UUID.randomUUID(), "Kick", 4,
                List.of(new StepEvent(0, 110, 1.0, 0), new StepEvent(2, 90, 1.0, 0)));
        var events = StepEventScheduler.schedule(pattern, TempoMap.constant(120), 48000,
                240, 120, 9, 36, 7L);

        assertEquals(4, events.size());
        assertEquals(0, events.get(0).sampleFrame());
        assertEquals(12000, events.get(1).sampleFrame());
        assertEquals(12000, events.get(2).sampleFrame());
        assertEquals(24000, events.get(3).sampleFrame());
    }

    @Test void probabilityIsReproducibleForSameSeed() {
        var pattern = new StepPattern(UUID.randomUUID(), "Hats", 8,
                List.of(new StepEvent(0, 100, 0.5, 0), new StepEvent(1, 100, 0.5, 0),
                        new StepEvent(2, 100, 0.5, 0), new StepEvent(3, 100, 0.5, 0)));
        var first = StepEventScheduler.schedule(pattern, TempoMap.constant(120), 48000,
                240, 100, 9, 42, 123L);
        var second = StepEventScheduler.schedule(pattern, TempoMap.constant(120), 48000,
                240, 100, 9, 42, 123L);
        assertEquals(first, second);
    }

    @Test void rejectsInvalidStepTiming() {
        var pattern = new StepPattern(UUID.randomUUID(), "Kick", 4, List.of());
        assertThrows(IllegalArgumentException.class, () -> StepEventScheduler.schedule(
                pattern, TempoMap.constant(120), 48000, 0, 120, 9, 36, 1L));
    }
}
