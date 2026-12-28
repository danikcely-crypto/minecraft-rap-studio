package com.danikcely.mrs.core.sequencer;

public record StepEvent(int stepIndex, int velocity, double probability, int microOffsetTicks) {
    public StepEvent {
        if (stepIndex < 0) throw new IllegalArgumentException("Step index cannot be negative.");
        if (velocity < 0 || velocity > 127) throw new IllegalArgumentException("Velocity must be 0..127.");
        if (!Double.isFinite(probability) || probability < 0.0 || probability > 1.0)
            throw new IllegalArgumentException("Probability must be between 0 and 1.");
    }
    public boolean isEnabled() { return velocity > 0 && probability > 0.0; }
}
