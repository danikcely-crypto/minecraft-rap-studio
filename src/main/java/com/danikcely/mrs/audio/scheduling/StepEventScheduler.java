package com.danikcely.mrs.audio.scheduling;

import com.danikcely.mrs.core.sequencer.StepEvent;
import com.danikcely.mrs.core.sequencer.StepPattern;
import com.danikcely.mrs.core.time.TempoMap;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.SplittableRandom;

/** Expands step-sequencer hits into deterministic sample-frame MIDI events. */
public final class StepEventScheduler {
    private StepEventScheduler() {}

    public static List<ScheduledMidiEvent> schedule(
            StepPattern pattern, TempoMap tempoMap, int sampleRate,
            long ticksPerStep, long gateTicks, int channel, int pitch, long seed) {
        Objects.requireNonNull(pattern, "pattern");
        Objects.requireNonNull(tempoMap, "tempoMap");
        if (sampleRate <= 0) throw new IllegalArgumentException("Sample rate must be positive.");
        if (ticksPerStep <= 0 || gateTicks <= 0) throw new IllegalArgumentException("Step and gate lengths must be positive.");
        if (channel < 0 || channel > 15) throw new IllegalArgumentException("Channel must be 0..15.");
        if (pitch < 0 || pitch > 127) throw new IllegalArgumentException("Pitch must be 0..127.");

        SplittableRandom random = new SplittableRandom(seed);
        List<StepEvent> ordered = pattern.events().stream()
                .sorted(Comparator.comparingInt(StepEvent::stepIndex)).toList();
        List<ScheduledMidiEvent> result = new ArrayList<>(ordered.size() * 2);
        for (StepEvent step : ordered) {
            if (!step.isEnabled() || random.nextDouble() >= step.probability()) continue;
            long baseTick = Math.multiplyExact((long) step.stepIndex(), ticksPerStep);
            long startTick = Math.max(0, Math.addExact(baseTick, step.microOffsetTicks()));
            long endTick = Math.addExact(startTick, gateTicks);
            long startFrame = toFrame(tempoMap.secondsBetween(0, startTick), sampleRate);
            long endFrame = toFrame(tempoMap.secondsBetween(0, endTick), sampleRate);
            result.add(new ScheduledMidiEvent(startFrame, ScheduledMidiEvent.Type.NOTE_ON,
                    channel, pitch, step.velocity()));
            result.add(new ScheduledMidiEvent(endFrame, ScheduledMidiEvent.Type.NOTE_OFF,
                    channel, pitch, 0));
        }
        result.sort(Comparator.comparingLong(ScheduledMidiEvent::sampleFrame)
                .thenComparingInt(event -> event.type().order()));
        return List.copyOf(result);
    }

    private static long toFrame(double seconds, int sampleRate) {
        double frames = seconds * sampleRate;
        if (!Double.isFinite(frames) || frames > Long.MAX_VALUE)
            throw new IllegalArgumentException("Scheduled event exceeds supported timeline range.");
        return Math.round(frames);
    }
}
