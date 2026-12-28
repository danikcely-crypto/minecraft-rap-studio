package com.danikcely.mrs.core.midi;

import java.util.Objects;
import java.util.UUID;

/** Immutable MIDI note. Pitch and velocity use the standard 7-bit MIDI range. */
public record MidiNote(UUID id, int pitch, int velocity, int channel, long startTick, long durationTicks) {
    public MidiNote {
        Objects.requireNonNull(id, "id");
        if (pitch < 0 || pitch > 127) throw new IllegalArgumentException("Pitch must be 0..127.");
        if (velocity < 0 || velocity > 127) throw new IllegalArgumentException("Velocity must be 0..127.");
        if (channel < 0 || channel > 15) throw new IllegalArgumentException("Channel must be 0..15.");
        if (startTick < 0) throw new IllegalArgumentException("Start tick cannot be negative.");
        if (durationTicks <= 0) throw new IllegalArgumentException("Duration must be positive.");
        Math.addExact(startTick, durationTicks);
    }
    public long endTick() { return startTick + durationTicks; }
    public MidiNote moveTo(long tick) { return new MidiNote(id, pitch, velocity, channel, tick, durationTicks); }
    public MidiNote withPitch(int value) { return new MidiNote(id, value, velocity, channel, startTick, durationTicks); }
    public MidiNote withVelocity(int value) { return new MidiNote(id, pitch, value, channel, startTick, durationTicks); }
}
