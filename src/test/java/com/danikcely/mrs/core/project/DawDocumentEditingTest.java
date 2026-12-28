package com.danikcely.mrs.core.project;

import com.danikcely.mrs.core.history.CommandHistory;
import com.danikcely.mrs.core.history.DawDocumentEditCommand;
import com.danikcely.mrs.core.history.DawDocumentState;
import com.danikcely.mrs.core.midi.MidiNote;
import com.danikcely.mrs.core.midi.MidiPattern;
import com.danikcely.mrs.core.playlist.Playlist;
import com.danikcely.mrs.core.playlist.PlaylistClip;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class DawDocumentEditingTest {
    @Test void linksMidiPatternToPlaylistClipAndProtectsReferencedPattern() {
        var pattern = new MidiPattern(UUID.randomUUID(), "Hook", 1920,
                List.of(new MidiNote(UUID.randomUUID(), 60, 100, 0, 0, 480)));
        var playlist = new Playlist(UUID.randomUUID(), "Arrangement", List.of());
        var document = DawDocument.empty("Track").addMidiPattern(pattern).addPlaylist(playlist);

        var linked = document.addMidiClip(playlist.id(), pattern.id(), 960, 240, 720);
        var clip = linked.playlist(playlist.id()).clips().getFirst();
        assertEquals(pattern.id(), clip.sourceId());
        assertEquals(960, clip.startTick());
        assertEquals(240, clip.sourceOffsetTicks());
        assertEquals(720, clip.lengthTicks());
        assertThrows(IllegalStateException.class, () -> linked.removeMidiPattern(pattern.id()));
        assertThrows(IllegalArgumentException.class,
                () -> document.addMidiClip(playlist.id(), pattern.id(), 0, 1500, 500));
        assertEquals(0, document.playlist(playlist.id()).clips().size());
    }

    @Test void supportsUndoRedoForPatternEditsAndPlaylistLinking() {
        var pattern = new MidiPattern(UUID.randomUUID(), "Beat", 960,
                List.of(new MidiNote(UUID.randomUUID(), 36, 110, 9, 0, 120)));
        var playlist = new Playlist(UUID.randomUUID(), "Main", List.of());
        var initial = DawDocument.empty("Project").addMidiPattern(pattern).addPlaylist(playlist);
        var state = new DawDocumentState(initial);
        var history = new CommandHistory();

        history.execute(DawDocumentEditCommand.addMidiClip(state, playlist.id(), pattern.id(), 480, 0, 480));
        assertEquals(1, state.get().playlist(playlist.id()).clips().size());
        assertTrue(history.canUndo());

        history.undo();
        assertTrue(state.get().playlist(playlist.id()).clips().isEmpty());
        assertTrue(history.canRedo());

        history.redo();
        assertEquals(1, state.get().playlist(playlist.id()).clips().size());

        var editedPattern = pattern.setVelocity(pattern.notes().getFirst().id(), 72);
        history.execute(DawDocumentEditCommand.replaceMidiPattern(state, editedPattern));
        assertEquals(72, state.get().midiPattern(pattern.id()).notes().getFirst().velocity());
        history.undo();
        assertEquals(110, state.get().midiPattern(pattern.id()).notes().getFirst().velocity());
    }

    @Test void supportsUndoRedoForPlaylistClipEditingOperations() {
        UUID sourceId = UUID.randomUUID();
        UUID clipId = UUID.randomUUID();
        var clip = new PlaylistClip(clipId, sourceId, 120, 960, 1.0, false, 240);
        var playlist = new Playlist(UUID.randomUUID(), "Main", List.of(clip));
        var state = new DawDocumentState(DawDocument.empty("Project").addPlaylist(playlist));
        var history = new CommandHistory();

        history.execute(DawDocumentEditCommand.movePlaylistClip(state, playlist.id(), clipId, 480));
        assertEquals(480, state.get().playlist(playlist.id()).clips().getFirst().startTick());
        history.undo();
        assertEquals(120, state.get().playlist(playlist.id()).clips().getFirst().startTick());
        history.redo();
        assertEquals(480, state.get().playlist(playlist.id()).clips().getFirst().startTick());

        history.execute(DawDocumentEditCommand.trimPlaylistClipLeft(state, playlist.id(), clipId, 120));
        var trimmed = state.get().playlist(playlist.id()).clips().getFirst();
        assertEquals(600, trimmed.startTick());
        assertEquals(840, trimmed.lengthTicks());
        assertEquals(360, trimmed.sourceOffsetTicks());

        history.execute(DawDocumentEditCommand.setPlaylistClipGain(state, playlist.id(), clipId, 0.5));
        history.execute(DawDocumentEditCommand.setPlaylistClipMuted(state, playlist.id(), clipId, true));
        var changed = state.get().playlist(playlist.id()).clips().getFirst();
        assertEquals(0.5, changed.gain());
        assertTrue(changed.muted());

        history.undo();
        assertFalse(state.get().playlist(playlist.id()).clips().getFirst().muted());
        history.undo();
        assertEquals(1.0, state.get().playlist(playlist.id()).clips().getFirst().gain());
        history.undo();
        var restored = state.get().playlist(playlist.id()).clips().getFirst();
        assertEquals(480, restored.startTick());
        assertEquals(960, restored.lengthTicks());
        assertEquals(240, restored.sourceOffsetTicks());

        history.execute(DawDocumentEditCommand.duplicatePlaylistClip(state, playlist.id(), clipId, 2400));
        assertEquals(2, state.get().playlist(playlist.id()).clips().size());
        history.undo();
        assertEquals(1, state.get().playlist(playlist.id()).clips().size());
        history.redo();
        assertEquals(2, state.get().playlist(playlist.id()).clips().size());

        history.execute(DawDocumentEditCommand.removePlaylistClip(state, playlist.id(), clipId));
        assertEquals(1, state.get().playlist(playlist.id()).clips().size());
        history.undo();
        assertEquals(2, state.get().playlist(playlist.id()).clips().size());
    }

    @Test void refusesToOverwriteAnUntrackedDocumentChange() {
        var initial = DawDocument.empty("Original");
        var state = new DawDocumentState(initial);
        var after = initial.addMidiPattern(new MidiPattern(UUID.randomUUID(), "P", 960, List.of()));
        var command = new DawDocumentEditCommand("Add pattern", state, initial, after);
        var external = new DawDocumentEditCommand("External edit", state, initial, DawDocument.empty("External"));
        external.execute();
        assertThrows(IllegalStateException.class, command::execute);
    }
}
