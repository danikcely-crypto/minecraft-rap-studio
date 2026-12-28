package com.danikcely.mrs.core.midi;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import javax.sound.midi.InvalidMidiDataException;
import javax.sound.midi.MidiSystem;
import javax.sound.midi.Sequence;
import javax.sound.midi.ShortMessage;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class MidiFileIOTest {
    @TempDir Path tempDir;

    @Test void exportsAndImportsPatternWithTempoAndChannels() throws Exception {
        var first = new MidiNote(UUID.randomUUID(), 60, 101, 2, 0, 480);
        var second = new MidiNote(UUID.randomUUID(), 48, 88, 9, 960, 240);
        var pattern = new MidiPattern(UUID.randomUUID(), "Beat", 1920, List.of(first, second));
        Path file = tempDir.resolve("beat.mid");

        MidiFileIO.write(file, pattern, 128);
        var imported = MidiFileIO.read(file);

        assertEquals(128, imported.bpm());
        assertEquals("beat", imported.pattern().name());
        assertEquals(2, imported.pattern().notes().size());
        assertEquals(first.pitch(), imported.pattern().notes().get(0).pitch());
        assertEquals(first.velocity(), imported.pattern().notes().get(0).velocity());
        assertEquals(first.channel(), imported.pattern().notes().get(0).channel());
        assertEquals(first.durationTicks(), imported.pattern().notes().get(0).durationTicks());
        assertEquals(second.startTick(), imported.pattern().notes().get(1).startTick());
    }

    @Test void importsOtherPpqResolutionsInto960Ticks() throws Exception {
        Sequence sequence = new Sequence(Sequence.PPQ, 480);
        var track = sequence.createTrack();
        ShortMessage on = new ShortMessage();
        on.setMessage(ShortMessage.NOTE_ON, 0, 64, 90);
        ShortMessage off = new ShortMessage();
        off.setMessage(ShortMessage.NOTE_OFF, 0, 64, 0);
        track.add(new javax.sound.midi.MidiEvent(on, 240));
        track.add(new javax.sound.midi.MidiEvent(off, 480));
        Path file = tempDir.resolve("external.mid");
        assertTrue(MidiSystem.write(sequence, 1, file.toFile()) > 0);

        var imported = MidiFileIO.read(file).pattern();
        assertEquals(480, imported.notes().getFirst().startTick());
        assertEquals(480, imported.notes().getFirst().durationTicks());
    }

    @Test void convertsVelocityZeroNoteOnIntoNoteOff() throws Exception {
        Sequence sequence = new Sequence(Sequence.PPQ, 960);
        var track = sequence.createTrack();
        ShortMessage on = new ShortMessage();
        on.setMessage(ShortMessage.NOTE_ON, 1, 50, 80);
        ShortMessage off = new ShortMessage();
        off.setMessage(ShortMessage.NOTE_ON, 1, 50, 0);
        track.add(new javax.sound.midi.MidiEvent(on, 0));
        track.add(new javax.sound.midi.MidiEvent(off, 120));
        Path file = tempDir.resolve("zero-velocity.mid");
        assertTrue(MidiSystem.write(sequence, 1, file.toFile()) > 0);

        var note = MidiFileIO.read(file).pattern().notes().getFirst();
        assertEquals(120, note.durationTicks());
        assertEquals(80, note.velocity());
    }

    @Test void rejectsInvalidTempoOnExport() {
        var pattern = new MidiPattern(UUID.randomUUID(), "Empty", 960, List.of());
        assertThrows(IllegalArgumentException.class,
                () -> MidiFileIO.write(tempDir.resolve("bad.mid"), pattern, 500));
    }

    @Test void importsUnclosedNotesToEndOfSequence() throws Exception {
        Sequence sequence = new Sequence(Sequence.PPQ, 960);
        var track = sequence.createTrack();
        ShortMessage on = new ShortMessage();
        on.setMessage(ShortMessage.NOTE_ON, 0, 60, 70);
        track.add(new javax.sound.midi.MidiEvent(on, 0));
        Path file = tempDir.resolve("open-note.mid");
        assertTrue(MidiSystem.write(sequence, 1, file.toFile()) > 0);

        var imported = MidiFileIO.read(file).pattern();
        assertEquals(1, imported.notes().size());
        assertTrue(imported.notes().getFirst().durationTicks() > 0);
    }
}
