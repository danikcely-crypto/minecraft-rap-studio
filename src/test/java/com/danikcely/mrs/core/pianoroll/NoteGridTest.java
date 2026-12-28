package com.danikcely.mrs.core.pianoroll;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class NoteGridTest {
    @Test
    void calculatesCommonSubdivisions() {
        assertEquals(960, NoteGrid.interval(1));
        assertEquals(480, NoteGrid.interval(2));
        assertEquals(240, NoteGrid.interval(4));
        assertEquals(120, NoteGrid.interval(8));
    }

    @Test
    void snapsUsingAllModes() {
        assertEquals(240, NoteGrid.snap(359, 240, NoteGrid.SnapMode.FLOOR));
        assertEquals(240, NoteGrid.snap(359, 240, NoteGrid.SnapMode.NEAREST));
        assertEquals(480, NoteGrid.snap(241, 240, NoteGrid.SnapMode.CEIL));
        assertEquals(240, NoteGrid.snap(240, 240, NoteGrid.SnapMode.CEIL));
    }

    @Test
    void quantizesStartAndKeepsPositiveLength() {
        var note = NoteGrid.quantize(251, 50, 240);
        assertEquals(240, note.startTick());
        assertEquals(240, note.durationTicks());
        assertEquals(480, note.endTick());
    }

    @Test
    void rejectsInvalidInputs() {
        assertThrows(IllegalArgumentException.class, () -> NoteGrid.interval(7));
        assertThrows(IllegalArgumentException.class, () -> NoteGrid.snap(-1, 120, NoteGrid.SnapMode.NEAREST));
        assertThrows(IllegalArgumentException.class, () -> NoteGrid.snap(10, 0, NoteGrid.SnapMode.FLOOR));
        assertThrows(IllegalArgumentException.class, () -> NoteGrid.quantize(0, 0, 120));
    }

    @Test
    void detectsOverflowInsteadOfWrapping() {
        assertThrows(ArithmeticException.class,
                () -> NoteGrid.quantize(Long.MAX_VALUE - 2, 10, 1));
    }
}
