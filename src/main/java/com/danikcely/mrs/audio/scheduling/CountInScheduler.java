package com.danikcely.mrs.audio.scheduling;

import com.danikcely.mrs.core.time.MusicalTime;
import com.danikcely.mrs.core.time.TempoMap;
import com.danikcely.mrs.core.time.TimeSignatureMap;
import java.util.List;
import java.util.Objects;

/** Builds a pre-recording count-in plan on the musical timeline. */
public final class CountInScheduler {
    private CountInScheduler() {}

    public record Plan(long startTick, long recordingStartTick, long recordingStartFrame,
                       List<MetronomeScheduler.Click> clicks) {
        public Plan {
            if (startTick < 0 || recordingStartTick < startTick || recordingStartFrame < 0)
                throw new IllegalArgumentException("Invalid count-in plan.");
            clicks = List.copyOf(Objects.requireNonNull(clicks, "clicks"));
        }

        public long countInFrames() {
            return recordingStartFrame - (clicks.isEmpty() ? recordingStartFrame : clicks.getFirst().sampleFrame());
        }
    }

    /**
     * Schedules complete bars before recordingStartTick. The count-in uses the
     * signature active at the recording start and is clamped at timeline zero.
     */
    public static Plan schedule(int bars, long recordingStartTick, TempoMap tempo,
                                TimeSignatureMap signatures, int sampleRate) {
        Objects.requireNonNull(tempo, "tempo");
        Objects.requireNonNull(signatures, "signatures");
        if (bars < 1 || bars > 16)
            throw new IllegalArgumentException("Count-in must contain 1..16 bars.");
        if (recordingStartTick < 0)
            throw new IllegalArgumentException("Recording start tick cannot be negative.");

        long barStart = signatures.barStartTickAt(recordingStartTick);
        long barTicks = signatures.ticksPerBarAt(recordingStartTick);
        long requestedStart;
        try {
            requestedStart = Math.subtractExact(barStart, Math.multiplyExact((long) bars, barTicks));
        } catch (ArithmeticException overflow) {
            requestedStart = 0;
        }
        long startTick = Math.max(0, requestedStart);
        long recordingFrame = toFrame(tempo.secondsBetween(0, recordingStartTick), sampleRate);
        List<MetronomeScheduler.Click> clicks = MetronomeScheduler.schedule(
                startTick, recordingStartTick, tempo, signatures, sampleRate);
        return new Plan(startTick, recordingStartTick, recordingFrame, clicks);
    }

    private static long toFrame(double seconds, int sampleRate) {
        if (sampleRate < 8000 || sampleRate > 384000)
            throw new IllegalArgumentException("Sample rate must be between 8 and 384 kHz.");
        double frames = seconds * sampleRate;
        if (!Double.isFinite(frames) || frames > Long.MAX_VALUE)
            throw new IllegalArgumentException("Count-in exceeds supported sample-frame range.");
        return Math.round(frames);
    }
}
