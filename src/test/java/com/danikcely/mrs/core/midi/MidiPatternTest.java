package com.danikcely.mrs.core.midi;

import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class MidiPatternTest {
    @Test void sortsNotesByStartTick() {
        var late = new MidiNote(UUID.randomUUID(), 60, 100, 0, 100, 50);
        var early = new MidiNote(UUID.randomUUID(), 64, 90, 0, 0, 50);
        var pattern = new MidiPattern(UUID.randomUUID(), "Verse", 200, List.of(late, early));
        assertEquals(early, pattern.notes().getFirst());
    }
    @Test void addsMovesAndRemovesNotesImmutably() {
        var note = new MidiNote(UUID.randomUUID(), 60, 100, 0, 0, 120);
        var pattern = new MidiPattern(UUID.randomUUID(), "Verse", 960, List.of()).addNote(note);
        var moved = pattern.moveNote(note.id(), 240);
        assertEquals(240, moved.notes().getFirst().startTick());
        assertEquals(0, pattern.notes().getFirst().startTick());
        assertTrue(moved.removeNote(note.id()).notes().isEmpty());
    }

    @Test void quantizesNoteStartsAndPreservesDuration() {
        var note = new MidiNote(UUID.randomUUID(), 60, 100, 0, 110, 100);
        var pattern = new MidiPattern(UUID.randomUUID(), "Verse", 960, List.of(note));
        var quantized = pattern.quantizeStarts(120);
        assertEquals(120, quantized.notes().getFirst().startTick());
        assertEquals(100, quantized.notes().getFirst().durationTicks());
    }

    @Test void rejectsNoteOutsidePattern() {
        var note = new MidiNote(UUID.randomUUID(), 60, 100, 0, 90, 20);
        assertThrows(IllegalArgumentException.class,
                () -> new MidiPattern(UUID.randomUUID(), "Bad", 100, List.of(note)));
    }
}
