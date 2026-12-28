package com.danikcely.mrs.audio.scheduling;

import com.danikcely.mrs.core.midi.MidiNote;
import com.danikcely.mrs.core.midi.MidiPattern;
import com.danikcely.mrs.core.time.TempoMap;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/** Converts musical MIDI notes into sample-accurate event positions for an audio backend. */
public final class MidiEventScheduler {
    private MidiEventScheduler() {}

    public static List<ScheduledMidiEvent> schedule(MidiPattern pattern, TempoMap tempoMap, int sampleRate) {
        Objects.requireNonNull(pattern, "pattern");
        Objects.requireNonNull(tempoMap, "tempoMap");
        if (sampleRate <= 0) throw new IllegalArgumentException("Sample rate must be positive.");

        List<ScheduledMidiEvent> events = new ArrayList<>(pattern.notes().size() * 2);
        for (MidiNote note : pattern.notes()) {
            long onFrame = toSampleFrame(tempoMap.secondsBetween(0, note.startTick()), sampleRate);
            long offFrame = toSampleFrame(tempoMap.secondsBetween(0, note.endTick()), sampleRate);
            events.add(new ScheduledMidiEvent(onFrame, ScheduledMidiEvent.Type.NOTE_ON,
                    note.channel(), note.pitch(), note.velocity()));
            events.add(new ScheduledMidiEvent(offFrame, ScheduledMidiEvent.Type.NOTE_OFF,
                    note.channel(), note.pitch(), 0));
        }
        events.sort(Comparator.comparingLong(ScheduledMidiEvent::sampleFrame)
                .thenComparingInt(event -> event.type().order()));
        return List.copyOf(events);
    }

    private static long toSampleFrame(double seconds, int sampleRate) {
        double frames = seconds * sampleRate;
        if (!Double.isFinite(frames) || frames > Long.MAX_VALUE)
            throw new IllegalArgumentException("Scheduled event exceeds supported timeline range.");
        return Math.round(frames);
    }
}
