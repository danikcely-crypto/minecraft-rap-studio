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

    /** Changes a note's duration without mutating this pattern. */
    public MidiPattern resizeNote(UUID noteId, long durationTicks) {
        Objects.requireNonNull(noteId, "noteId");
        if (durationTicks <= 0) throw new IllegalArgumentException("Duration must be positive.");
        boolean found = notes.stream().anyMatch(note -> note.id().equals(noteId));
        if (!found) throw new IllegalArgumentException("MIDI note not found: " + noteId);
        return withNotes(notes.stream().map(note -> note.id().equals(noteId)
                ? new MidiNote(note.id(), note.pitch(), note.velocity(), note.channel(),
                        note.startTick(), durationTicks)
                : note).toList());
    }

    /** Changes a note's velocity, clamped to the standard MIDI range. */
    public MidiPattern setVelocity(UUID noteId, int velocity) {
        Objects.requireNonNull(noteId, "noteId");
        if (velocity < 0 || velocity > 127) throw new IllegalArgumentException("Velocity must be 0..127.");
        boolean found = notes.stream().anyMatch(note -> note.id().equals(noteId));
        if (!found) throw new IllegalArgumentException("MIDI note not found: " + noteId);
        return withNotes(notes.stream().map(note -> note.id().equals(noteId)
                ? note.withVelocity(velocity) : note).toList());
    }

    /** Transposes every note while rejecting any result outside MIDI pitch range. */
    public MidiPattern transpose(int semitones) {
        if (semitones == 0) return this;
        var updated = notes.stream().map(note -> note.withPitch(Math.addExact(note.pitch(), semitones))).toList();
        return withNotes(updated);
    }

    /** Quantizes note starts using integer arithmetic and preserves each duration. */
    public MidiPattern quantizeStarts(long gridTicks) {
        if (gridTicks <= 0) throw new IllegalArgumentException("Grid size must be positive.");
        var updated = notes.stream().map(note -> {
            long quotient = note.startTick() / gridTicks;
            long remainder = note.startTick() % gridTicks;
            long snappedUnits = remainder < gridTicks - remainder
                    ? quotient : Math.addExact(quotient, 1);
            long snapped = Math.multiplyExact(snappedUnits, gridTicks);
            long maxStart = lengthTicks - note.durationTicks();
            return note.moveTo(Math.max(0, Math.min(snapped, maxStart)));
        }).toList();
        return withNotes(updated);
    }
}\n