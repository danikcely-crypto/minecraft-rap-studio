package com.danikcely.mrs.core.sampler;

import com.danikcely.mrs.core.midi.MidiNote;
import com.danikcely.mrs.core.midi.MidiPattern;
import com.danikcely.mrs.core.time.MusicalTime;
import com.danikcely.mrs.core.time.TempoMap;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Offline MIDI-pattern renderer for a sampler instrument and a piecewise tempo map. */
public final class MidiSamplerRenderer {
    private static final double MAX_RENDER_SECONDS = 300.0;

    private MidiSamplerRenderer() {}

    public static float[] render(MidiPattern pattern, TempoMap tempoMap,
                                 PolyphonicSampler sampler, double sampleRate) {
        Objects.requireNonNull(pattern);
        Objects.requireNonNull(tempoMap);
        Objects.requireNonNull(sampler);
        if (!Double.isFinite(sampleRate) || sampleRate < 8000 || sampleRate > 384000)
            throw new IllegalArgumentException("Render sample rate must be between 8 and 384 kHz.");
        long totalFrames = framesAt(pattern.lengthTicks(), tempoMap, sampleRate);
        if (totalFrames < 1 || totalFrames > (long) (MAX_RENDER_SECONDS * sampleRate))
            throw new IllegalArgumentException("MIDI render duration exceeds the five-minute safety limit.");
        float[] output = new float[Math.toIntExact(totalFrames * 2)];
        List<Event> events = new ArrayList<>(pattern.notes().size() * 2);
        for (MidiNote note : pattern.notes()) {
            long start = framesAt(note.startTick(), tempoMap, sampleRate);
            long end = framesAt(note.endTick(), tempoMap, sampleRate);
            if (note.velocity() > 0) events.add(new Event(start, true, note));
            events.add(new Event(end, false, note));
        }
        events.sort(Comparator.comparingLong(Event::frame).thenComparing(Event::noteOn));
        long cursor = 0;
        for (Event event : events) {
            long eventFrame = Math.min(totalFrames, Math.max(cursor, event.frame()));
            int segment = Math.toIntExact(eventFrame - cursor);
            if (segment > 0) sampler.render(output, Math.toIntExact(cursor), segment);
            cursor = eventFrame;
            if (event.noteOn()) sampler.noteOn(event.note().id(), event.note().pitch(), event.note().velocity());
            else sampler.noteOff(event.note().id());
        }
        if (cursor < totalFrames)
            sampler.render(output, Math.toIntExact(cursor), Math.toIntExact(totalFrames - cursor));
        return output;
    }

    private static long framesAt(long tick, TempoMap tempoMap, double sampleRate) {
        double seconds = tempoMap.secondsBetween(0, tick);
        double frames = seconds * sampleRate;
        if (!Double.isFinite(frames) || frames > Integer.MAX_VALUE / 2.0)
            throw new IllegalArgumentException("MIDI render is too large.");
        return Math.round(frames);
    }

    private record Event(long frame, boolean noteOn, MidiNote note) {}
}
