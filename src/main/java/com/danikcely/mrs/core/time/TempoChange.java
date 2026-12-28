package com.danikcely.mrs.core.time;

public record TempoChange(long tick, int bpm) {
    public TempoChange {
        if (tick < 0) throw new IllegalArgumentException("Tempo change tick cannot be negative.");
        if (bpm < 20 || bpm > 300) throw new IllegalArgumentException("BPM must be between 20 and 300.");
    }
}
