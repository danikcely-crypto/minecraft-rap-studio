package com.danikcely.mrs.core.time;

/** Integer musical timeline helpers using 960 ticks per quarter note. */
public final class MusicalTime {
    public static final long TICKS_PER_QUARTER = 960L;
    private MusicalTime() {}

    public static long ticksPerBeat(int denominator) {
        if (denominator <= 0 || (denominator & (denominator - 1)) != 0) {
            throw new IllegalArgumentException("Denominator must be a positive power of two.");
        }
        return TICKS_PER_QUARTER * 4L / denominator;
    }

    public static long ticksPerBar(int numerator, int denominator) {
        if (numerator <= 0) throw new IllegalArgumentException("Numerator must be positive.");
        return Math.multiplyExact(numerator, ticksPerBeat(denominator));
    }

    public static long barsToTicks(long bars, int numerator, int denominator) {
        if (bars < 0) throw new IllegalArgumentException("Bars cannot be negative.");
        return Math.multiplyExact(bars, ticksPerBar(numerator, denominator));
    }
}
