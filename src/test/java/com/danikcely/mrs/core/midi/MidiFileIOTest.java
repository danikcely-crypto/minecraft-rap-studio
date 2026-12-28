package com.danikcely.mrs.core.midi;

import org.junit.jupiter.api.Test;
import com.danikcely.mrs.core.playlist.Playlist;
import com.danikcely.mrs.core.playlist.PlaylistClip;
import com.danikcely.mrs.core.time.TempoChange;
import com.danikcely.mrs.core.time.TempoMap;
import javax.sound.midi.MetaMessage;
import java.util.Map;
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

    @Test void exportsPlaylistClipsWithTrimsMutedClipsAndTempoChanges() throws Exception {
        UUID patternId = UUID.randomUUID();
        var pattern = new MidiPattern(patternId, "Phrase", 1920, List.of(
                new MidiNote(UUID.randomUUID(), 60, 100, 0, 0, 480),
                new MidiNote(UUID.randomUUID(), 64, 90, 1, 480, 480)));
        UUID mutedPatternId = UUID.randomUUID();
        var mutedPattern = new MidiPattern(mutedPatternId, "Muted", 960, List.of(
                new MidiNote(UUID.randomUUID(), 72, 110, 0, 0, 960)));
        var playlist = new Playlist(UUID.randomUUID(), "Arrangement", List.of(
                new PlaylistClip(UUID.randomUUID(), patternId, 960, 480, 1.0, false, 240),
                new PlaylistClip(UUID.randomUUID(), mutedPatternId, 0, 960, 1.0, true)));
        var tempo = new TempoMap(List.of(new TempoChange(0, 120), new TempoChange(1920, 90)));
        Path file = tempDir.resolve("nested").resolve("arrangement.mid");

        MidiFileIO.writePlaylist(file, playlist, Map.of(patternId, pattern, mutedPatternId, mutedPattern),
                tempo, 3, 4);

        Sequence exported = MidiSystem.getSequence(file.toFile());
        assertEquals(Sequence.PPQ, exported.getDivisionType());
        assertEquals(960, exported.getResolution());
        assertEquals(2, exported.getTracks().length);
        int noteOns = 0;
        int noteOffs = 0;
        List<Long> noteStarts = new java.util.ArrayList<>();
        for (int i = 0; i < exported.getTracks()[1].size(); i++) {
            var event = exported.getTracks()[1].get(i);
            if (event.getMessage() instanceof ShortMessage message) {
                if (message.getCommand() == ShortMessage.NOTE_ON && message.getData2() > 0) {
                    noteOns++;
                    noteStarts.add(event.getTick());
                }
                if (message.getCommand() == ShortMessage.NOTE_OFF) noteOffs++;
            }
        }
        assertEquals(2, noteOns);
        assertEquals(2, noteOffs);
        assertEquals(List.of(960L, 1200L), noteStarts);

        int tempoEvents = 0;
        boolean hasThreeFour = false;
        for (int i = 0; i < exported.getTracks()[0].size(); i++) {
            var message = exported.getTracks()[0].get(i).getMessage();
            if (message instanceof MetaMessage meta) {
                if (meta.getType() == 0x51) tempoEvents++;
                if (meta.getType() == 0x58) {
                    byte[] data = meta.getData();
                    hasThreeFour = (data[0] & 0xff) == 3 && data[1] == 2;
                }
            }
        }
        assertEquals(2, tempoEvents);
        assertTrue(hasThreeFour);
    }

    @Test void exportsMultiplePlaylistLanesAsSeparateMidiTracks() throws Exception {
        UUID firstPatternId = UUID.randomUUID();
        UUID secondPatternId = UUID.randomUUID();
        var firstPattern = new MidiPattern(firstPatternId, "Lead", 960, List.of(
                new MidiNote(UUID.randomUUID(), 60, 100, 0, 0, 480)));
        var secondPattern = new MidiPattern(secondPatternId, "Bass", 960, List.of(
                new MidiNote(UUID.randomUUID(), 36, 90, 1, 240, 480)));
        var lead = new Playlist(UUID.randomUUID(), "Lead lane", List.of(
                new PlaylistClip(UUID.randomUUID(), firstPatternId, 0, 960, 1.0, false)));
        var bass = new Playlist(UUID.randomUUID(), "Bass lane", List.of(
                new PlaylistClip(UUID.randomUUID(), secondPatternId, 960, 960, 1.0, false)));
        Path file = tempDir.resolve("multi-track").resolve("full-session.mid");

        MidiFileIO.writePlaylists(file, List.of(lead, bass),
                Map.of(firstPatternId, firstPattern, secondPatternId, secondPattern),
                TempoMap.constant(128), 4, 4);

        Sequence exported = MidiSystem.getSequence(file.toFile());
        assertEquals(3, exported.getTracks().length);
        assertEquals(1, countNoteOns(exported.getTracks()[1]));
        assertEquals(1, countNoteOns(exported.getTracks()[2]));
        assertEquals(1200L, firstNoteStart(exported.getTracks()[2]));
    }

    private static int countNoteOns(javax.sound.midi.Track track) {
        int count = 0;
        for (int i = 0; i < track.size(); i++) {
            if (track.get(i).getMessage() instanceof ShortMessage message
                    && message.getCommand() == ShortMessage.NOTE_ON && message.getData2() > 0) count++;
        }
        return count;
    }

    private static long firstNoteStart(javax.sound.midi.Track track) {
        for (int i = 0; i < track.size(); i++) {
            var event = track.get(i);
            if (event.getMessage() instanceof ShortMessage message
                    && message.getCommand() == ShortMessage.NOTE_ON && message.getData2() > 0)
                return event.getTick();
        }
        return -1;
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
