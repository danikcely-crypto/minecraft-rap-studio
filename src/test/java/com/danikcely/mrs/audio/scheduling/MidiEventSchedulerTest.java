package com.danikcely.mrs.audio.scheduling;

import com.danikcely.mrs.core.midi.MidiNote;
import com.danikcely.mrs.core.midi.MidiPattern;
import com.danikcely.mrs.core.time.TempoMap;
import com.danikcely.mrs.core.time.TempoChange;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class MidiEventSchedulerTest {
    @Test void convertsOneBeatAt120BpmToHalfSecond() {
        var note = new MidiNote(UUID.randomUUID(), 60, 100, 0, 0, 960);
        var pattern = new MidiPattern(UUID.randomUUID(), "Test", 1920, List.of(note));
        var events = MidiEventScheduler.schedule(pattern, TempoMap.constant(120), 44100);
        assertEquals(0, events.get(0).sampleFrame());
        assertEquals(22050, events.get(1).sampleFrame());
        assertEquals(ScheduledMidiEvent.Type.NOTE_ON, events.get(0).type());
        assertEquals(ScheduledMidiEvent.Type.NOTE_OFF, events.get(1).type());
    }

    @Test void respectsTempoChangesInsidePattern() {
        var note = new MidiNote(UUID.randomUUID(), 60, 100, 0, 0, 1920);
        var pattern = new MidiPattern(UUID.randomUUID(), "Test", 2880, List.of(note));
        var tempo = new TempoMap(List.of(new TempoChange(0, 120), new TempoChange(960, 60)));
        var events = MidiEventScheduler.schedule(pattern, tempo, 48000);
        assertEquals(72000, events.get(1).sampleFrame());
    }
}
