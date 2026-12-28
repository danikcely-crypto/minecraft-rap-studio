package com.danikcely.mrs.core.time;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/** Piecewise-constant time-signature map. Changes are anchored at their tick. */
public record TimeSignatureMap(List<TimeSignatureChange> changes) {
    public TimeSignatureMap {
        Objects.requireNonNull(changes, "changes");
        changes = changes.stream().sorted(Comparator.comparingLong(TimeSignatureChange::tick)).toList();
        if (changes.isEmpty() || changes.getFirst().tick() != 0)
            throw new IllegalArgumentException("Time-signature map must begin at tick zero.");
        for (int i = 1; i < changes.size(); i++) {
            if (changes.get(i - 1).tick() == changes.get(i).tick())
                throw new IllegalArgumentException("Time-signature change ticks must be unique.");
        }
    }

    public static TimeSignatureMap constant(int numerator, int denominator) {
        return new TimeSignatureMap(List.of(new TimeSignatureChange(0, numerator, denominator)));
    }

    public TimeSignatureChange signatureAt(long tick) {
        if (tick < 0) throw new IllegalArgumentException("Tick cannot be negative.");
        TimeSignatureChange active = changes.getFirst();
        for (TimeSignatureChange change : changes) {
            if (change.tick() > tick) break;
            active = change;
        }
        return active;
    }

    public long ticksPerBarAt(long tick) {
        return signatureAt(tick).ticksPerBar();
    }

    /** Returns the start tick of the bar containing tick, relative to the active signature anchor. */
    public long barStartTickAt(long tick) {
        TimeSignatureChange active = signatureAt(tick);
        long elapsed = tick - active.tick();
        return active.tick() + (elapsed / active.ticksPerBar()) * active.ticksPerBar();
    }

    /** Returns the next bar boundary; if tick is already on one, returns tick. */
    public long nextBarTick(long tick) {
        if (tick < 0) throw new IllegalArgumentException("Tick cannot be negative.");
        long start = barStartTickAt(tick);
        if (start == tick) return tick;
        long nextBar = Math.addExact(start, ticksPerBarAt(tick));
        for (TimeSignatureChange change : changes) {
            if (change.tick() > tick) return Math.min(nextBar, change.tick());
        }
        return nextBar;
    }

    /** Inserts or replaces a signature change at the same tick. */
    public TimeSignatureMap withChange(TimeSignatureChange change) {
        Objects.requireNonNull(change, "change");
        List<TimeSignatureChange> updated = new ArrayList<>(changes);
        updated.removeIf(existing -> existing.tick() == change.tick());
        updated.add(change);
        return new TimeSignatureMap(updated);
    }

    /** Tick-zero signature is required and cannot be removed. */
    public TimeSignatureMap withoutChange(long tick) {
        if (tick < 0) throw new IllegalArgumentException("Tick cannot be negative.");
        if (tick == 0) throw new IllegalArgumentException("Initial time signature cannot be removed.");
        return new TimeSignatureMap(changes.stream().filter(change -> change.tick() != tick).toList());
    }
}
