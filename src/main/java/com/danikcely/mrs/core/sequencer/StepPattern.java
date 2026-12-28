package com.danikcely.mrs.core.sequencer;

import java.util.ArrayList;
import java.util.Comparator;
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
        events = events.stream().sorted(Comparator.comparingInt(StepEvent::stepIndex)).toList();
        if (events.stream().anyMatch(event -> event.stepIndex() >= stepCount))
            throw new IllegalArgumentException("Step event is outside the pattern.");
        long unique = events.stream().map(StepEvent::stepIndex).distinct().count();
        if (unique != events.size()) throw new IllegalArgumentException("Duplicate step indices are not allowed.");
    }

    public boolean isActive(int index) {
        checkIndex(index);
        return events.stream().anyMatch(event -> event.stepIndex() == index && event.isEnabled());
    }

    public StepPattern setStep(int index, int velocity) {
        checkIndex(index);
        if (velocity < 0 || velocity > 127) throw new IllegalArgumentException("Velocity must be 0..127.");
        List<StepEvent> updated = new ArrayList<>(events);
        updated.removeIf(event -> event.stepIndex() == index);
        if (velocity > 0) updated.add(new StepEvent(index, velocity, 1.0, 0));
        return new StepPattern(id, name, stepCount, updated);
    }

    public StepPattern toggleStep(int index) {
        checkIndex(index);
        if (isActive(index)) return setStep(index, 0);
        return setStep(index, 100);
    }

    public StepPattern withEvent(StepEvent event) {
        Objects.requireNonNull(event, "event");
        checkIndex(event.stepIndex());
        List<StepEvent> updated = new ArrayList<>(events);
        updated.removeIf(existing -> existing.stepIndex() == event.stepIndex());
        updated.add(event);
        return new StepPattern(id, name, stepCount, updated);
    }

    public StepPattern clear() {
        return new StepPattern(id, name, stepCount, List.of());
    }

    private void checkIndex(int index) {
        if (index < 0 || index >= stepCount)
            throw new IllegalArgumentException("Step index must be within the pattern.");
    }
}
