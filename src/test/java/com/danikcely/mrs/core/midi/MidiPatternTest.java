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
    @Test void rejectsNoteOutsidePattern() {
        var note = new MidiNote(UUID.randomUUID(), 60, 100, 0, 90, 20);
        assertThrows(IllegalArgumentException.class,
                () -> new MidiPattern(UUID.randomUUID(), "Bad", 100, List.of(note)));
    }
}
