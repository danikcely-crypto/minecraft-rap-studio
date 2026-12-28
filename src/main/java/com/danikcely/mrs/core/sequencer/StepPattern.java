package com.danikcely.mrs.core.sequencer;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Step-sequencer lane. stepCount is explicit, so patterns are not restricted to 16 steps. */
public record StepPattern(UUID id, String name, int stepCount, List<StepEvent> events) {
    public StepPattern {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(events, "events");
        if (name.isBlank()) throw new IllegalArgumentException("Pattern name cannot be blank.");
        if (stepCount < 1 || stepCount > 4096) throw new IllegalArgumentException("Step count must be 1..4096.");
        events = List.copyOf(events);
        if (events.stream().anyMatch(event -> event.stepIndex() >= stepCount))
            throw new IllegalArgumentException("Step event is outside the pattern.");
        long unique = events.stream().map(StepEvent::stepIndex).distinct().count();
        if (unique != events.size()) throw new IllegalArgumentException("Duplicate step indices are not allowed.");
    }
    public boolean isActive(int index) {
        return events.stream().anyMatch(event -> event.stepIndex() == index && event.isEnabled());
    }
}
