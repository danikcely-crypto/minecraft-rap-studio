package com.danikcely.mrs.core.sequencer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.SplittableRandom;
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

    /** Updates velocity while preserving probability and micro-timing for an existing step. */
    public StepPattern setStep(int index, int velocity) {
        checkIndex(index);
        if (velocity < 0 || velocity > 127) throw new IllegalArgumentException("Velocity must be 0..127.");
        StepEvent existing = eventAt(index);
        List<StepEvent> updated = new ArrayList<>(events);
        updated.removeIf(event -> event.stepIndex() == index);
        if (velocity > 0) updated.add(new StepEvent(index, velocity,
                existing == null ? 1.0 : existing.probability(),
                existing == null ? 0 : existing.microOffsetTicks()));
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

    public StepPattern setProbability(int index, double probability) {
        checkIndex(index);
        if (!Double.isFinite(probability) || probability < 0.0 || probability > 1.0)
            throw new IllegalArgumentException("Probability must be between 0 and 1.");
        StepEvent existing = eventAt(index);
        return withEvent(new StepEvent(index, existing == null ? 100 : existing.velocity(),
                probability, existing == null ? 0 : existing.microOffsetTicks()));
    }

    public StepPattern setMicroOffset(int index, int microOffsetTicks) {
        checkIndex(index);
        StepEvent existing = eventAt(index);
        return withEvent(new StepEvent(index, existing == null ? 100 : existing.velocity(),
                existing == null ? 1.0 : existing.probability(), microOffsetTicks));
    }

    /** Rotates all events by a number of steps; positive values move events later. */
    public StepPattern rotate(int amount) {
        int shift = Math.floorMod(amount, stepCount);
        if (shift == 0 || events.isEmpty()) return this;
        List<StepEvent> rotated = events.stream()
                .map(event -> new StepEvent((event.stepIndex() + shift) % stepCount,
                        event.velocity(), event.probability(), event.microOffsetTicks()))
                .toList();
        return new StepPattern(id, name, stepCount, rotated);
    }

    /** Applies repeatable velocity variation without changing step positions or timing. */
    public StepPattern humanizeVelocity(int maxOffset, long seed) {
        if (maxOffset < 0 || maxOffset > 127)
            throw new IllegalArgumentException("Maximum velocity variation must be 0..127.");
        var random = new SplittableRandom(seed);
        List<StepEvent> updated = events.stream().map(event -> {
            int offset = maxOffset == 0 ? 0 : random.nextInt(-maxOffset, maxOffset + 1);
            int velocity = Math.max(0, Math.min(127, event.velocity() + offset));
            return new StepEvent(event.stepIndex(), velocity, event.probability(), event.microOffsetTicks());
        }).toList();
        return new StepPattern(id, name, stepCount, updated);
    }

    public StepPattern clear() {
        return new StepPattern(id, name, stepCount, List.of());
    }

    private StepEvent eventAt(int index) {
        return events.stream().filter(event -> event.stepIndex() == index).findFirst().orElse(null);
    }

    private void checkIndex(int index) {
        if (index < 0 || index >= stepCount)
            throw new IllegalArgumentException("Step index must be within the pattern.");
    }
}
