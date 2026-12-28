package com.danikcely.mrs.core.history;

import com.danikcely.mrs.core.project.DawDocument;
import java.util.Objects;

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
            java.util.UUID playlistId, java.util.UUID patternId,
            long startTick, long sourceOffsetTicks, long lengthTicks) {
        Objects.requireNonNull(state, "state");
        DawDocument before = state.get();
        DawDocument after = before.addMidiClip(playlistId, patternId, startTick, sourceOffsetTicks, lengthTicks);
        return new DawDocumentEditCommand("Add MIDI clip", state, before, after);
    }

    public static DawDocumentEditCommand replaceMidiPattern(DawDocumentState state,
            com.danikcely.mrs.core.midi.MidiPattern replacement) {
        Objects.requireNonNull(state, "state");
        DawDocument before = state.get();
        DawDocument after = before.replaceMidiPattern(replacement);
        return new DawDocumentEditCommand("Edit MIDI pattern", state, before, after);
    }
}
