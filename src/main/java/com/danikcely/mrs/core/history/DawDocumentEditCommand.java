package com.danikcely.mrs.core.history;

import com.danikcely.mrs.core.automation.AutomationLane;
import com.danikcely.mrs.core.midi.MidiPattern;
import com.danikcely.mrs.core.mixer.MixerState;
import com.danikcely.mrs.core.sampler.SampleLibrary;
import com.danikcely.mrs.core.playlist.Playlist;
import com.danikcely.mrs.core.playlist.VocalComping;
import com.danikcely.mrs.core.project.DawDocument;
import com.danikcely.mrs.core.sequencer.StepPattern;
import java.util.Objects;
import java.util.UUID;
import java.util.function.UnaryOperator;

/** Reversible atomic replacement of an immutable DAW document snapshot. */
public final class DawDocumentEditCommand implements UndoableCommand {
    private final String description;
    private final DawDocumentState state;
    private final DawDocument before;
    private final DawDocument after;

    public DawDocumentEditCommand(String description, DawDocumentState state,
                                  DawDocument before, DawDocument after) {
        this.description = Objects.requireNonNull(description, "description");
        this.state = Objects.requireNonNull(state, "state");
        this.before = Objects.requireNonNull(before, "before");
        this.after = Objects.requireNonNull(after, "after");
        if (description.isBlank()) throw new IllegalArgumentException("Description cannot be blank.");
        if (before.equals(after)) throw new IllegalArgumentException("A document edit must change the document.");
    }

    @Override public String description() { return description; }
    @Override public void execute() { state.replace(before, after); }
    @Override public void undo() { state.replace(after, before); }

    public static DawDocumentEditCommand addMidiClip(DawDocumentState state,
            UUID playlistId, UUID patternId, long startTick, long sourceOffsetTicks, long lengthTicks) {
        Objects.requireNonNull(state, "state");
        DawDocument before = state.get();
        return new DawDocumentEditCommand("Add MIDI clip", state, before,
                before.addMidiClip(playlistId, patternId, startTick, sourceOffsetTicks, lengthTicks));
    }

    public static DawDocumentEditCommand replaceMidiPattern(DawDocumentState state, MidiPattern replacement) {
        Objects.requireNonNull(state, "state");
        DawDocument before = state.get();
        return new DawDocumentEditCommand("Edit MIDI pattern", state, before,
                before.replaceMidiPattern(replacement));
    }

    public static DawDocumentEditCommand addAutomationLane(DawDocumentState state, AutomationLane lane) {
        Objects.requireNonNull(state, "state");
        DawDocument before = state.get();
        return new DawDocumentEditCommand("Add automation lane", state, before,
                before.addAutomationLane(lane));
    }

    public static DawDocumentEditCommand replaceAutomationLane(DawDocumentState state, AutomationLane lane) {
        Objects.requireNonNull(state, "state");
        DawDocument before = state.get();
        return new DawDocumentEditCommand("Edit automation lane", state, before,
                before.replaceAutomationLane(lane));
    }

    public static DawDocumentEditCommand removeAutomationLane(DawDocumentState state, UUID laneId) {
        Objects.requireNonNull(state, "state");
        DawDocument before = state.get();
        return new DawDocumentEditCommand("Remove automation lane", state, before,
                before.removeAutomationLane(laneId));
    }

    public static DawDocumentEditCommand replaceMixerState(DawDocumentState state, MixerState replacement) {
        Objects.requireNonNull(state, "state");
        DawDocument before = state.get();
        return new DawDocumentEditCommand("Edit mixer", state, before, before.withMixerState(replacement));
    }

    public static DawDocumentEditCommand replaceSampleLibrary(DawDocumentState state, SampleLibrary replacement) {
        Objects.requireNonNull(state, "state");
        DawDocument before = state.get();
        return new DawDocumentEditCommand("Edit sampler library", state, before,
                before.withSampleLibrary(replacement));
    }

    public static DawDocumentEditCommand replaceStepPattern(DawDocumentState state, StepPattern replacement) {
        Objects.requireNonNull(state, "state");
        DawDocument before = state.get();
        return new DawDocumentEditCommand("Edit step pattern", state, before,
                before.replaceStepPattern(replacement));
    }

    public static DawDocumentEditCommand removeMidiPattern(DawDocumentState state, UUID patternId) {
        Objects.requireNonNull(state, "state");
        DawDocument before = state.get();
        return new DawDocumentEditCommand("Remove MIDI pattern", state, before,
                before.removeMidiPattern(patternId));
    }


    public static DawDocumentEditCommand renamePlaylist(DawDocumentState state,
            UUID playlistId, String replacementName) {
        return editPlaylist("Rename playlist lane", state, playlistId,
                playlist -> playlist.rename(replacementName));
    }

    public static DawDocumentEditCommand removePlaylistClip(DawDocumentState state,
            UUID playlistId, UUID clipId) {
        return editPlaylist("Remove playlist clip", state, playlistId, playlist -> playlist.remove(clipId));
    }

    public static DawDocumentEditCommand movePlaylistClip(DawDocumentState state,
            UUID playlistId, UUID clipId, long newStartTick) {
        return editPlaylist("Move playlist clip", state, playlistId,
                playlist -> playlist.move(clipId, newStartTick));
    }

    public static DawDocumentEditCommand resizePlaylistClip(DawDocumentState state,
            UUID playlistId, UUID clipId, long newLengthTicks) {
        return editPlaylist("Resize playlist clip", state, playlistId,
                playlist -> playlist.resize(clipId, newLengthTicks));
    }

    public static DawDocumentEditCommand trimPlaylistClipLeft(DawDocumentState state,
            UUID playlistId, UUID clipId, long ticks) {
        return editPlaylist("Trim playlist clip left", state, playlistId,
                playlist -> playlist.trimLeft(clipId, ticks));
    }

    public static DawDocumentEditCommand trimPlaylistClipRight(DawDocumentState state,
            UUID playlistId, UUID clipId, long ticks) {
        return editPlaylist("Trim playlist clip right", state, playlistId,
                playlist -> playlist.trimRight(clipId, ticks));
    }

    public static DawDocumentEditCommand setPlaylistClipGain(DawDocumentState state,
            UUID playlistId, UUID clipId, double gain) {
        return editPlaylist("Set playlist clip gain", state, playlistId,
                playlist -> playlist.setGain(clipId, gain));
    }

    public static DawDocumentEditCommand setPlaylistClipFadeIn(DawDocumentState state,
            UUID playlistId, UUID clipId, long ticks) {
        return editPlaylist("Set playlist clip fade-in", state, playlistId,
                playlist -> playlist.setFadeIn(clipId, ticks));
    }

    public static DawDocumentEditCommand setPlaylistClipFadeOut(DawDocumentState state,
            UUID playlistId, UUID clipId, long ticks) {
        return editPlaylist("Set playlist clip fade-out", state, playlistId,
                playlist -> playlist.setFadeOut(clipId, ticks));
    }

    public static DawDocumentEditCommand setPlaylistClipMuted(DawDocumentState state,
            UUID playlistId, UUID clipId, boolean muted) {
        return editPlaylist("Set playlist clip mute", state, playlistId,
                playlist -> playlist.setMuted(clipId, muted));
    }

    public static DawDocumentEditCommand splitPlaylistClip(DawDocumentState state,
            UUID playlistId, UUID clipId, long timelineTick) {
        return editPlaylist("Split playlist clip", state, playlistId,
                playlist -> playlist.splitAt(clipId, timelineTick));
    }

    public static DawDocumentEditCommand duplicatePlaylistClip(DawDocumentState state,
            UUID playlistId, UUID clipId, long newStartTick) {
        return editPlaylist("Duplicate playlist clip", state, playlistId,
                playlist -> playlist.duplicate(clipId, newStartTick));
    }

    public static DawDocumentEditCommand addVocalComp(DawDocumentState state, UUID compId,
            String name, java.util.List<VocalComping.Region> regions) {
        Objects.requireNonNull(state, "state");
        DawDocument before = state.get();
        return new DawDocumentEditCommand("Assemble vocal comp", state, before,
                before.addVocalComp(compId, name, regions));
    }

    private static DawDocumentEditCommand editPlaylist(String description, DawDocumentState state,
            UUID playlistId, UnaryOperator<Playlist> edit) {
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(playlistId, "playlistId");
        Objects.requireNonNull(edit, "edit");
        DawDocument before = state.get();
        Playlist current = before.playlist(playlistId);
        DawDocument after = before.replacePlaylist(edit.apply(current));
        return new DawDocumentEditCommand(description, state, before, after);
    }
}
