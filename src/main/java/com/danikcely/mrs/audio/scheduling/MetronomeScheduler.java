package com.danikcely.mrs.audio.scheduling;

import com.danikcely.mrs.core.time.TempoMap;
import com.danikcely.mrs.core.time.TimeSignatureMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Deterministic click-track scheduler that follows tempo and time-signature changes. */
public final class MetronomeScheduler {
    private MetronomeScheduler() {}

    public record Click(long tick, long sampleFrame, int beatInBar, boolean downbeat) {
        public Click {
            if (tick < 0 || sampleFrame < 0 || beatInBar < 0)
                throw new IllegalArgumentException("Invalid metronome click.");
        }
    }

    /**
     * Schedules one click per denominator beat in [startTick, endTick).
     * Signature changes reset the bar/beat anchor at their exact tick.
     */
    public static List<Click> schedule(long startTick, long endTick, TempoMap tempo,
                                       TimeSignatureMap signatures, int sampleRate) {
        Objects.requireNonNull(tempo, "tempo");
        Objects.requireNonNull(signatures, "signatures");
        if (startTick < 0 || endTick < startTick)
            throw new IllegalArgumentException("Invalid metronome timeline range.");
        if (sampleRate < 8000 || sampleRate > 384000)
            throw new IllegalArgumentException("Sample rate must be between 8 and 384 kHz.");
        if (startTick == endTick) return List.of();

        List<Click> clicks = new ArrayList<>();
        long tick = 0;
        int beatInBar = 0;
        while (tick < endTick) {
            var signature = signatures.signatureAt(tick);
            long beatTicks = com.danikcely.mrs.core.time.MusicalTime.ticksPerBeat(signature.denominator());
            long barStart = signatures.barStartTickAt(tick);
            beatInBar = (int) ((tick - barStart) / beatTicks);
            if (tick >= startTick) {
                double seconds = tempo.secondsBetween(0, tick);
                long frame = Math.round(seconds * sampleRate);
                clicks.add(new Click(tick, frame, beatInBar, beatInBar == 0));
            }

            long next = Math.addExact(tick, beatTicks);
            for (var change : signatures.changes()) {
                if (change.tick() > tick) {
                    next = Math.min(next, change.tick());
                    break;
                }
            }
            if (next <= tick) throw new IllegalStateException("Metronome scheduler did not advance.");
            tick = next;
        }
        return List.copyOf(clicks);
    }
}
