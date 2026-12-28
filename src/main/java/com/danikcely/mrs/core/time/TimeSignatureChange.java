package com.danikcely.mrs.core.time;

/** Time-signature change at an absolute musical tick. */
public record TimeSignatureChange(long tick, int numerator, int denominator) {
    public TimeSignatureChange {
        if (tick < 0) throw new IllegalArgumentException("Time-signature tick cannot be negative.");
        if (numerator < 1 || numerator > 32)
            throw new IllegalArgumentException("Numerator must be between 1 and 32.");
        if (denominator < 1 || denominator > 32 || (denominator & (denominator - 1)) != 0)
            throw new IllegalArgumentException("Denominator must be a power of two up to 32.");
    }

    public long ticksPerBar() {
        return MusicalTime.ticksPerBar(numerator, denominator);
    }
}
