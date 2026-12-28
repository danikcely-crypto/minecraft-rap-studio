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

    /** Changes a note's velocity within the standard MIDI range. */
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

    /** Creates a copy of one note at a new position with a fresh identity. */
    public MidiPattern duplicateNote(UUID noteId, long newStartTick) {
        Objects.requireNonNull(noteId, "noteId");
        if (newStartTick < 0) throw new IllegalArgumentException("Start tick cannot be negative.");
        MidiNote source = notes.stream().filter(note -> note.id().equals(noteId)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("MIDI note not found: " + noteId));
        return addNote(new MidiNote(UUID.randomUUID(), source.pitch(), source.velocity(), source.channel(),
                newStartTick, source.durationTicks()));
    }

    /** Mirrors pitches around a MIDI pivot note (e.g. 60 mirrors around middle C). */
    public MidiPattern invert(int pivotPitch) {
        if (pivotPitch < 0 || pivotPitch > 127)
            throw new IllegalArgumentException("Pivot pitch must be 0..127.");
        var updated = notes.stream().map(note -> note.withPitch(2 * pivotPitch - note.pitch())).toList();
        return withNotes(updated);
    }

    /**
     * Applies deterministic timing and velocity variation. Supplying the same seed
     * always produces the same result, which keeps project edits reproducible.
     */
    public MidiPattern humanize(long maxTimingOffsetTicks, int maxVelocityOffset, long seed) {
        if (maxTimingOffsetTicks < 0 || maxTimingOffsetTicks > Math.min(lengthTicks, Long.MAX_VALUE - 1))
            throw new IllegalArgumentException("Timing variation must be between 0 and pattern length.");
        if (maxVelocityOffset < 0 || maxVelocityOffset > 127)
            throw new IllegalArgumentException("Velocity variation must be 0..127.");
        var random = new java.util.SplittableRandom(seed);
        var updated = notes.stream().map(note -> {
            long offset = maxTimingOffsetTicks == 0 ? 0
                    : random.nextLong(-maxTimingOffsetTicks, maxTimingOffsetTicks + 1);
            long maxStart = lengthTicks - note.durationTicks();
            long start = offset > maxStart - note.startTick() ? maxStart\n                    : offset < -note.startTick() ? 0 : note.startTick() + offset;
            int velocityOffset = maxVelocityOffset == 0 ? 0
                    : random.nextInt(-maxVelocityOffset, maxVelocityOffset + 1);
            int velocity = Math.max(0, Math.min(127, note.velocity() + velocityOffset));
            return new MidiNote(note.id(), note.pitch(), velocity, note.channel(), start, note.durationTicks());
        }).toList();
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