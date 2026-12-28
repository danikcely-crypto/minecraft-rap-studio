package com.danikcely.mrs.core.time;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/** Piecewise-constant tempo map. Tick zero must always have an initial tempo. */
public record TempoMap(List<TempoChange> changes) {
    public TempoMap {
        Objects.requireNonNull(changes, "changes");
        changes = changes.stream().sorted(Comparator.comparingLong(TempoChange::tick)).toList();
        if (changes.isEmpty() || changes.getFirst().tick() != 0)
            throw new IllegalArgumentException("Tempo map must begin at tick zero.");
        for (int i = 1; i < changes.size(); i++) {
            if (changes.get(i - 1).tick() == changes.get(i).tick())
                throw new IllegalArgumentException("Tempo change ticks must be unique.");
        }
    }

    public static TempoMap constant(int bpm) {
        return new TempoMap(List.of(new TempoChange(0, bpm)));
    }

    public int bpmAt(long tick) {
        if (tick < 0) throw new IllegalArgumentException("Tick cannot be negative.");
        int bpm = changes.getFirst().bpm();
        for (TempoChange change : changes) {
            if (change.tick() > tick) break;
            bpm = change.bpm();
        }
        return bpm;
    }

    /** Converts an elapsed time from tick zero to the nearest lower timeline tick. */
    public long tickAtSeconds(double seconds) {
        if (!Double.isFinite(seconds) || seconds < 0)
            throw new IllegalArgumentException("Elapsed seconds must be finite and non-negative.");
        if (seconds == 0) return 0;
        long high = 1;
        while (secondsBetween(0, high) < seconds) {
            if (high > Long.MAX_VALUE / 2)
                throw new IllegalArgumentException("Elapsed time exceeds the supported timeline range.");
            high *= 2;
        }
        long low = 0;
        while (low < high) {
            long middle = low + (high - low + 1) / 2;
            if (secondsBetween(0, middle) <= seconds) low = middle;
            else high = middle - 1;
        }
        return low;
    }

    /** Converts a tick interval to seconds, integrating across tempo changes. */
    public double secondsBetween(long startTick, long endTick) {
        if (startTick < 0 || endTick < startTick)
            throw new IllegalArgumentException("Invalid tick interval.");
        long cursor = startTick;
        double seconds = 0.0;
        while (cursor < endTick) {
            int bpm = bpmAt(cursor);
            long nextChange = endTick;
            for (TempoChange change : changes) {
                if (change.tick() > cursor) {
                    nextChange = Math.min(nextChange, change.tick());
                    break;
                }
            }
            long segmentTicks = nextChange - cursor;
            seconds += segmentTicks * 60.0 / (MusicalTime.TICKS_PER_QUARTER * bpm);
            cursor = nextChange;
        }
        return seconds;
    }
}
