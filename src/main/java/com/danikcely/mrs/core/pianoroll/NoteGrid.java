package com.danikcely.mrs.core.pianoroll;

/**
 * Integer-tick grid math for Piano Roll editing.
 *
 * <p>This class deliberately has no Minecraft, UI, or audio-device dependencies.
 * A quarter note is 960 ticks in MRS. All operations use integer arithmetic so
 * snapping remains deterministic at any zoom level.</p>
 */
public final class NoteGrid {
    public static final long TICKS_PER_QUARTER = 960L;

    public enum SnapMode { FLOOR, NEAREST, CEIL }

    private NoteGrid() {}

    /**
     * Returns the tick interval for a subdivision of a quarter note.
     * Examples: 1 = quarter, 2 = eighth, 4 = sixteenth, 8 = thirty-second.
     */
    public static long interval(int subdivisionsPerQuarter) {
        if (subdivisionsPerQuarter <= 0 || TICKS_PER_QUARTER % subdivisionsPerQuarter != 0) {
            throw new IllegalArgumentException("Subdivision must be a positive divisor of 960");
        }
        return TICKS_PER_QUARTER / subdivisionsPerQuarter;
    }

    /** Snap an absolute tick position to a grid interval. */
    public static long snap(long tick, long gridInterval, SnapMode mode) {
        if (tick < 0) throw new IllegalArgumentException("tick must be >= 0");
        if (gridInterval <= 0) throw new IllegalArgumentException("gridInterval must be > 0");
        if (mode == null) throw new IllegalArgumentException("mode cannot be null");

        long quotient = tick / gridInterval;
        long remainder = tick % gridInterval;
        return switch (mode) {
            case FLOOR -> quotient * gridInterval;
            case CEIL -> remainder == 0 ? tick : Math.addExact(quotient, 1) * gridInterval;
            case NEAREST -> (remainder * 2L < gridInterval
                    ? quotient
                    : remainder * 2L > gridInterval
                        ? Math.addExact(quotient, 1)
                        : Math.addExact(quotient, 1)) * gridInterval;
        };
    }

    /**
     * Quantize a note while preserving a minimum positive duration.
     * The note's start is snapped to the nearest grid point; its end is snapped
     * upward, ensuring quantization never produces a zero-length note.
     */
    public static QuantizedNote quantize(long startTick, long durationTicks, long gridInterval) {
        if (startTick < 0) throw new IllegalArgumentException("startTick must be >= 0");
        if (durationTicks <= 0) throw new IllegalArgumentException("durationTicks must be > 0");
        if (gridInterval <= 0) throw new IllegalArgumentException("gridInterval must be > 0");

        long originalEnd = Math.addExact(startTick, durationTicks);
        long start = snap(startTick, gridInterval, SnapMode.NEAREST);
        long end = snap(originalEnd, gridInterval, SnapMode.CEIL);
        if (end <= start) end = Math.addExact(start, gridInterval);
        return new QuantizedNote(start, end - start);
    }

    public record QuantizedNote(long startTick, long durationTicks) {
        public QuantizedNote {
            if (startTick < 0) throw new IllegalArgumentException("startTick must be >= 0");
            if (durationTicks <= 0) throw new IllegalArgumentException("durationTicks must be > 0");
            Math.addExact(startTick, durationTicks);
        }
        public long endTick() { return Math.addExact(startTick, durationTicks); }
    }
}
