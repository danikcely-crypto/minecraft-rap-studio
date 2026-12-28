package com.danikcely.mrs.core.midi;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** A reusable MIDI phrase with a fixed musical length. */
public record MidiPattern(UUID id, String name, long lengthTicks, List<MidiNote> notes) {
    public MidiPattern {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(notes, "notes");
        if (name.isBlank()) throw new IllegalArgumentException("Pattern name cannot be blank.");
        if (lengthTicks <= 0) throw new IllegalArgumentException("Pattern length must be positive.");
        notes = notes.stream().sorted(Comparator.comparingLong(MidiNote::startTick)).toList();
        if (notes.stream().anyMatch(note -> note.endTick() > lengthTicks))
            throw new IllegalArgumentException("Every note must fit inside the pattern.");
    }
    public MidiPattern withNotes(List<MidiNote> value) {
        return new MidiPattern(id, name, lengthTicks, value);
    }
}
