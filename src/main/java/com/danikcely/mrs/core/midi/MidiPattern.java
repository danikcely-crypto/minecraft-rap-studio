package com.danikcely.mrs.core.midi;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** A reusable MIDI phrase with a fixed musical length and immutable edit operations. */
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
        if (notes.stream().map(MidiNote::id).distinct().count() != notes.size())
            throw new IllegalArgumentException("MIDI note IDs must be unique within a pattern.");
    }

    public MidiPattern withNotes(List<MidiNote> value) {
        return new MidiPattern(id, name, lengthTicks, value);
    }

    public MidiPattern addNote(MidiNote note) {
        Objects.requireNonNull(note, "note");
        var updated = new java.util.ArrayList<>(notes);
        updated.add(note);
        return withNotes(updated);
    }

    public MidiPattern removeNote(UUID noteId) {
        Objects.requireNonNull(noteId, "noteId");
        var updated = notes.stream().filter(note -> !note.id().equals(noteId)).toList();
        if (updated.size() == notes.size()) throw new IllegalArgumentException("MIDI note not found: " + noteId);
        return withNotes(updated);
    }

    public MidiPattern moveNote(UUID noteId, long newStartTick) {
        Objects.requireNonNull(noteId, "noteId");
        boolean found = notes.stream().anyMatch(note -> note.id().equals(noteId));
        if (!found) throw new IllegalArgumentException("MIDI note not found: " + noteId);
        return withNotes(notes.stream().map(note -> note.id().equals(noteId)
                ? note.moveTo(newStartTick) : note).toList());
    }

    /** Quantizes note starts to the nearest grid division while preserving note lengths. */
    public MidiPattern quantizeStarts(long gridTicks) {
        if (gridTicks <= 0) throw new IllegalArgumentException("Grid size must be positive.");
        var updated = notes.stream().map(note -> {
            long snapped = Math.round((double) note.startTick() / gridTicks) * gridTicks;
            long maxStart = lengthTicks - note.durationTicks();
            return note.moveTo(Math.max(0, Math.min(snapped, maxStart)));
        }).toList();
        return withNotes(updated);
    }
}
