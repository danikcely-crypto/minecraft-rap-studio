package com.danikcely.mrs.core.project;

import com.danikcely.mrs.core.automation.AutomationLane;
import com.danikcely.mrs.core.automation.AutomationPoint;
import com.danikcely.mrs.core.automation.CurveType;
import com.danikcely.mrs.core.history.CommandHistory;
import com.danikcely.mrs.core.history.DawDocumentEditCommand;
import com.danikcely.mrs.core.history.DawDocumentState;
import com.danikcely.mrs.core.midi.MidiNote;
import com.danikcely.mrs.core.midi.MidiPattern;
import com.danikcely.mrs.core.mixer.MixerChannel;
import com.danikcely.mrs.core.playlist.Playlist;
import com.danikcely.mrs.core.playlist.PlaylistClip;
import com.danikcely.mrs.core.playlist.VocalComping;
import com.danikcely.mrs.core.sequencer.StepPattern;
import com.danikcely.mrs.core.mixer.MixerState;
import com.danikcely.mrs.core.sampler.SampleAsset;
import com.danikcely.mrs.core.sampler.SampleFormat;
import com.danikcely.mrs.core.sampler.SampleLibrary;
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

    @Test void supportsStepPatternEditingAndUndoRedo() {
        var pattern = new StepPattern(UUID.randomUUID(), "Drums", 16, List.of());
        var initial = DawDocument.empty("Project").addStepPattern(pattern);
        var state = new DawDocumentState(initial);
        var history = new CommandHistory();

        var edited = pattern.toggleStep(0).setStep(4, 115);
        history.execute(DawDocumentEditCommand.replaceStepPattern(state, edited));
        assertTrue(state.get().stepPattern(pattern.id()).isActive(0));
        assertEquals(115, state.get().stepPattern(pattern.id()).events().get(1).velocity());

        history.undo();
        assertTrue(state.get().stepPattern(pattern.id()).events().isEmpty());
        history.redo();
        assertEquals(2, state.get().stepPattern(pattern.id()).events().size());
    }

    @Test void persistsMixerStateAcrossDocumentEditsAndSupportsUndoRedo() {
        var initial = DawDocument.empty("Project");
        var state = new DawDocumentState(initial);
        var history = new CommandHistory();
        var masterId = initial.mixerState().masterChannelId();
        var insert = new MixerChannel(UUID.randomUUID(), "Beat", 0.8, -0.25,
                false, false, List.of());
        var changed = initial.mixerState().addChannel(insert);
        history.execute(DawDocumentEditCommand.replaceMixerState(state, changed));

        assertEquals(2, state.get().mixerState().channels().size());
        var withPattern = state.get().addStepPattern(new StepPattern(UUID.randomUUID(), "Drums", 16, List.of()));
        assertEquals(2, withPattern.mixerState().channels().size());
        assertEquals(masterId, withPattern.mixerState().masterChannelId());

        history.undo();
        assertEquals(1, state.get().mixerState().channels().size());
        history.redo();
        assertEquals(2, state.get().mixerState().channels().size());
        assertEquals(0.8, state.get().mixerState().channel(insert.id()).volume());
    }

    @Test void addsEditsAndRemovesAutomationLanesWithUndoRedo() {
        var initial = DawDocument.empty("Automation");
        var state = new DawDocumentState(initial);
        var history = new CommandHistory();
        var lane = new AutomationLane(UUID.randomUUID(), "Beat Volume", "mixer:beat:volume",
                CurveType.LINEAR, List.of(new AutomationPoint(0, 0.25), new AutomationPoint(960, 1.0)));

        history.execute(DawDocumentEditCommand.addAutomationLane(state, lane));
        assertEquals(lane, state.get().automationLane(lane.id()));
        var edited = lane.withPoint(new AutomationPoint(480, 0.6));
        history.execute(DawDocumentEditCommand.replaceAutomationLane(state, edited));
        assertEquals(3, state.get().automationLane(lane.id()).points().size());

        history.undo();
        assertEquals(2, state.get().automationLane(lane.id()).points().size());
        history.redo();
        assertEquals(3, state.get().automationLane(lane.id()).points().size());

        history.execute(DawDocumentEditCommand.removeAutomationLane(state, lane.id()));
        assertTrue(state.get().automationLanes().isEmpty());
        history.undo();
        assertEquals(3, state.get().automationLane(lane.id()).points().size());
    }

    @Test void rejectsMultipleAutomationLanesForTheSameTarget() {
        var initial = DawDocument.empty("Automation");
        var first = new AutomationLane(UUID.randomUUID(), "Volume A", "mixer:abc:volume",
                CurveType.LINEAR, List.of());
        var second = new AutomationLane(UUID.randomUUID(), "Volume B", "mixer:abc:volume",
                CurveType.LINEAR, List.of());
        assertThrows(IllegalArgumentException.class, () -> initial.addAutomationLane(first).addAutomationLane(second));
    }

    @Test void sampleLibrarySurvivesDocumentEditsAndSupportsUndoRedo() {
        var initial = DawDocument.empty("Sampler");
        var state = new DawDocumentState(initial);
        var history = new CommandHistory();
        var asset = new SampleAsset(UUID.randomUUID(), "Kick", "samples/kick.wav", SampleFormat.WAV,
                48000, 2, 24000,
                "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef");
        var changed = initial.addSampleAsset(asset);
        history.execute(DawDocumentEditCommand.replaceSampleLibrary(state, changed.sampleLibrary()));

        assertEquals(1, state.get().sampleLibrary().assets().size());
        var withPattern = state.get().addStepPattern(new StepPattern(UUID.randomUUID(), "Beat", 16, List.of()));
        assertEquals(1, withPattern.sampleLibrary().assets().size());

        history.undo();
        assertTrue(state.get().sampleLibrary().assets().isEmpty());
        history.redo();
        assertEquals(asset, state.get().sampleLibrary().asset(asset.id()));
    }


    @Test void createsVocalCompLaneAndSupportsUndoRedo() {
        var takeClipA = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 0, 960, 1.0, false, 120);
        var takeClipB = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 0, 960, 1.0, false, 240);
        var takeA = new Playlist(UUID.randomUUID(), "Vocal Take 1", List.of(takeClipA));
        var takeB = new Playlist(UUID.randomUUID(), "Vocal Take 2", List.of(takeClipB));
        var initial = DawDocument.empty("Vocal").addPlaylist(takeA).addPlaylist(takeB);
        var state = new DawDocumentState(initial);
        var history = new CommandHistory();
        var compId = UUID.randomUUID();
        var regions = List.of(
                new VocalComping.Region(takeA.id(), takeClipA.id(), 0, 480),
                new VocalComping.Region(takeB.id(), takeClipB.id(), 480, 960));

        history.execute(DawDocumentEditCommand.addVocalComp(state, compId, "Lead Comp", regions));
        var comp = state.get().playlist(compId);
        assertEquals(2, comp.clips().size());
        assertEquals(takeClipA.sourceId(), comp.clips().get(0).sourceId());
        assertEquals(720, comp.clips().get(1).sourceOffsetTicks());
        assertEquals(3, state.get().playlists().size());

        history.undo();
        assertEquals(2, state.get().playlists().size());
        history.redo();
        assertEquals("Lead Comp", state.get().playlist(compId).name());
    }


    @Test void vocalCompUndoRedoPreservesNonDestructiveSourceLinksAndFades() {
        var sourceClip = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(),
                0, 960, 0.85, false, 120, 240, 240);
        var take = new Playlist(UUID.randomUUID(), "Vocal Take 1", List.of(sourceClip));
        var initial = DawDocument.empty("Vocal").addPlaylist(take);
        var state = new DawDocumentState(initial);
        var history = new CommandHistory();
        var compId = UUID.randomUUID();
        var region = new VocalComping.Region(take.id(), sourceClip.id(), 120, 840);

        history.execute(DawDocumentEditCommand.addVocalComp(
                state, compId, "Lead Comp", List.of(region)));
        var compClip = state.get().playlist(compId).clips().getFirst();
        assertEquals(sourceClip.sourceId(), compClip.sourceId());
        assertEquals(240, compClip.sourceOffsetTicks());
        assertEquals(120, compClip.fadeInTicks());
        assertEquals(120, compClip.fadeOutTicks());
        assertEquals(sourceClip, state.get().playlist(take.id()).clips().getFirst());

        history.undo();
        assertThrows(IllegalArgumentException.class, () -> state.get().playlist(compId));
        history.redo();
        assertEquals(compClip, state.get().playlist(compId).clips().getFirst());
    }


    @Test void renamesVocalTakeLaneAndSupportsUndoRedoWithoutChangingClips() {
        var clip = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 0, 960, 0.9, false, 120);
        var take = new Playlist(UUID.randomUUID(), "Vocal Take 1", List.of(clip));
        var initial = DawDocument.empty("Vocal").addPlaylist(take);
        var state = new DawDocumentState(initial);
        var history = new CommandHistory();

        history.execute(DawDocumentEditCommand.renamePlaylist(state, take.id(), "Verse - best take"));
        assertEquals("Verse - best take", state.get().playlist(take.id()).name());
        assertEquals(clip, state.get().playlist(take.id()).clips().getFirst());

        history.undo();
        assertEquals("Vocal Take 1", state.get().playlist(take.id()).name());
        history.redo();
        assertEquals("Verse - best take", state.get().playlist(take.id()).name());
    }

    @Test void refusesToOverwriteAnUntrackedDocumentChange() {
        var initial = DawDocument.empty("Original");
        var state = new DawDocumentState(initial);
        var after = initial.addMidiPattern(new MidiPattern(UUID.randomUUID(), "P", 960, List.of()));
        var command = new DawDocumentEditCommand("Add pattern", state, initial, after);
        // A second command applies an external snapshot before this stale command executes.
        var external = new DawDocumentEditCommand("External edit", state, initial, DawDocument.empty("External"));
        external.execute();
        assertThrows(IllegalStateException.class, command::execute);
    }
    @Test void reordersAndRemovesPlaylistLanesWithoutLosingSourcesOrOtherDocumentState() {
        var first = new Playlist(UUID.randomUUID(), "First", List.of());
        var second = new Playlist(UUID.randomUUID(), "Second", List.of());
        var third = new Playlist(UUID.randomUUID(), "Third", List.of());
        var initial = DawDocument.empty("Lane order").addPlaylist(first).addPlaylist(second).addPlaylist(third);

        var moved = initial.movePlaylist(first.id(), 2);
        assertEquals(List.of(second.id(), third.id(), first.id()),
                moved.playlists().stream().map(Playlist::id).toList());
        assertEquals(List.of(first.id(), second.id(), third.id()),
                initial.playlists().stream().map(Playlist::id).toList());
        assertSame(initial, initial.movePlaylist(first.id(), -1));
        assertSame(initial, initial.movePlaylist(third.id(), 1));

        var removed = moved.removePlaylist(second.id());
        assertEquals(List.of(third.id(), first.id()),
                removed.playlists().stream().map(Playlist::id).toList());
        assertEquals(3, moved.playlists().size());
        assertThrows(IllegalArgumentException.class, () -> initial.removePlaylist(UUID.randomUUID()));
        assertThrows(IllegalArgumentException.class, () -> initial.movePlaylist(UUID.randomUUID(), 1));
    }


}
