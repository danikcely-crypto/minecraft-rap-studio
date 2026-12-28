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

    @Test void resizesNotesAndRejectsPatternOverflow() {
        var note = new MidiNote(UUID.randomUUID(), 60, 100, 0, 120, 120);
        var pattern = new MidiPattern(UUID.randomUUID(), "Verse", 960, List.of(note));
        assertEquals(240, pattern.resizeNote(note.id(), 240).notes().getFirst().durationTicks());
        assertThrows(IllegalArgumentException.class, () -> pattern.resizeNote(note.id(), 900));
        assertEquals(120, pattern.notes().getFirst().durationTicks());
    }

    @Test void updatesVelocityAndTransposesWithoutMutation() {
        var note = new MidiNote(UUID.randomUUID(), 60, 100, 0, 0, 120);
        var pattern = new MidiPattern(UUID.randomUUID(), "Verse", 960, List.of(note));
        var edited = pattern.setVelocity(note.id(), 80).transpose(12);
        assertEquals(72, edited.notes().getFirst().pitch());
        assertEquals(80, edited.notes().getFirst().velocity());
        assertEquals(60, pattern.notes().getFirst().pitch());
        assertThrows(IllegalArgumentException.class, () -> pattern.transpose(100));
        assertThrows(IllegalArgumentException.class, () -> pattern.setVelocity(note.id(), 128));
    }

    @Test void duplicatesNotesWithFreshIdentity() {
        var note = new MidiNote(UUID.randomUUID(), 60, 90, 2, 0, 120);
        var pattern = new MidiPattern(UUID.randomUUID(), "Verse", 960, List.of(note));
        var duplicated = pattern.duplicateNote(note.id(), 240);
        assertEquals(2, duplicated.notes().size());
        var copy = duplicated.notes().stream().filter(n -> !n.id().equals(note.id())).findFirst().orElseThrow();
        assertNotEquals(note.id(), copy.id());
        assertEquals(60, copy.pitch());
        assertEquals(240, copy.startTick());
        assertThrows(IllegalArgumentException.class, () -> pattern.duplicateNote(UUID.randomUUID(), 0));
    }

    @Test void invertsPitchesAroundPivot() {
        var low = new MidiNote(UUID.randomUUID(), 55, 90, 0, 0, 120);
        var high = new MidiNote(UUID.randomUUID(), 65, 90, 0, 120, 120);
        var pattern = new MidiPattern(UUID.randomUUID(), "Verse", 960, List.of(low, high));
        var inverted = pattern.invert(60);
        assertEquals(65, inverted.notes().getFirst().pitch());
        assertEquals(55, inverted.notes().get(1).pitch());
        assertThrows(IllegalArgumentException.class, () -> pattern.invert(200));
    }

    @Test void humanizeIsDeterministicAndKeepsNotesInsidePattern() {
        var note = new MidiNote(UUID.randomUUID(), 60, 126, 0, 0, 120);
        var pattern = new MidiPattern(UUID.randomUUID(), "Verse", 960, List.of(note));
        var first = pattern.humanize(30, 20, 1234L);
        var second = pattern.humanize(30, 20, 1234L);
        assertEquals(first, second);
        assertTrue(first.notes().getFirst().startTick() >= 0);
        assertTrue(first.notes().getFirst().endTick() <= 960);
        assertTrue(first.notes().getFirst().velocity() <= 127);
        assertEquals(0, pattern.notes().getFirst().startTick());
    }

    @Test void quantizationUsesIntegerMathAndKeepsNotesInsidePattern() {
        var note = new MidiNote(UUID.randomUUID(), 60, 100, 0, 899, 61);
        var pattern = new MidiPattern(UUID.randomUUID(), "Verse", 960, List.of(note));
        var quantized = pattern.quantizeStarts(120);
        assertEquals(840, quantized.notes().getFirst().startTick());
        assertEquals(61, quantized.notes().getFirst().durationTicks());
    }
}
