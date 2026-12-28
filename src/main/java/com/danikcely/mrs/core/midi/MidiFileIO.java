package com.danikcely.mrs.core.midi;

import javax.sound.midi.InvalidMidiDataException;
import javax.sound.midi.MetaMessage;
import javax.sound.midi.MidiEvent;
import javax.sound.midi.MidiMessage;
import javax.sound.midi.MidiSystem;
import javax.sound.midi.MidiUnavailableException;
import javax.sound.midi.Sequence;
import javax.sound.midi.ShortMessage;
import javax.sound.midi.Track;
import com.danikcely.mrs.core.playlist.Playlist;
import com.danikcely.mrs.core.playlist.PlaylistClip;
import com.danikcely.mrs.core.time.TempoMap;
import java.io.IOException;
import java.math.BigInteger;
import java.nio.file.Path;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** Standard MIDI File (SMF) import/export using the DAW's 960-PPQ tick domain. */
public final class MidiFileIO {
    private static final int PPQ = 960;
    private static final int DEFAULT_BPM = 120;

    private MidiFileIO() {}

    public record ImportResult(MidiPattern pattern, int bpm) {
        public ImportResult {
            Objects.requireNonNull(pattern, "pattern");
            if (bpm < 20 || bpm > 300) throw new IllegalArgumentException("Imported BPM must be 20..300.");
        }
    }

    private record NoteKey(int channel, int pitch) {}
    private record ActiveNote(long startTick, int velocity) {}

    /** Imports a PPQ MIDI file. SMPTE-timed MIDI files are rejected because they lack musical ticks. */
    public static ImportResult read(Path file) throws IOException, InvalidMidiDataException {
        Objects.requireNonNull(file, "file");
        Sequence sequence = MidiSystem.getSequence(file.toFile());
        if (sequence.getDivisionType() != Sequence.PPQ)
            throw new InvalidMidiDataException("SMPTE-timed MIDI files are not supported; a PPQ file is required.");
        int resolution = sequence.getResolution();
        if (resolution <= 0) throw new InvalidMidiDataException("Invalid MIDI PPQ resolution.");

        int bpm = readInitialTempo(sequence);
        Map<NoteKey, ArrayDeque<ActiveNote>> active = new HashMap<>();
        List<MidiNote> notes = new ArrayList<>();
        long sequenceEnd = scaleTick(sequence.getTickLength(), resolution);
        long maxEnd = 1;

        for (Track track : sequence.getTracks()) {
            for (int i = 0; i < track.size(); i++) {
                MidiEvent event = track.get(i);
                MidiMessage message = event.getMessage();
                if (!(message instanceof ShortMessage shortMessage)) continue;
                int command = shortMessage.getCommand();
                int channel = shortMessage.getChannel();
                int pitch = shortMessage.getData1();
                long tick = scaleTick(event.getTick(), resolution);
                NoteKey key = new NoteKey(channel, pitch);

                if (command == ShortMessage.NOTE_ON && shortMessage.getData2() > 0) {
                    active.computeIfAbsent(key, ignored -> new ArrayDeque<>())
                            .addLast(new ActiveNote(tick, shortMessage.getData2()));
                } else if (command == ShortMessage.NOTE_OFF
                        || (command == ShortMessage.NOTE_ON && shortMessage.getData2() == 0)) {
                    ArrayDeque<ActiveNote> starts = active.get(key);
                    if (starts == null || starts.isEmpty()) continue;
                    ActiveNote activeNote = starts.removeFirst();
                    long start = activeNote.startTick();
                    long end = Math.max(Math.addExact(start, 1), tick);
                    MidiNote note = new MidiNote(UUID.randomUUID(), pitch, activeNote.velocity(), channel,
                            start, end - start);
                    notes.add(note);
                    maxEnd = Math.max(maxEnd, end);
                }
            }
        }

        for (Map.Entry<NoteKey, ArrayDeque<ActiveNote>> entry : active.entrySet()) {
            while (!entry.getValue().isEmpty()) {
                ActiveNote activeNote = entry.getValue().removeFirst();
                long start = activeNote.startTick();
                long end = Math.max(Math.addExact(start, 1), sequenceEnd);
                notes.add(new MidiNote(UUID.randomUUID(), entry.getKey().pitch(), activeNote.velocity(),
                        entry.getKey().channel(), start, end - start));
                maxEnd = Math.max(maxEnd, end);
            }
        }

        long patternLength = Math.max(Math.max(sequenceEnd, maxEnd), 1);
        String filename = file.getFileName() == null ? "Imported MIDI" : file.getFileName().toString();
        String name = filename.replaceFirst("(?i)\\.(mid|midi)$", "");
        if (name.isBlank()) name = "Imported MIDI";
        return new ImportResult(new MidiPattern(UUID.randomUUID(), name, patternLength, notes), bpm);
    }

    /** Exports one MIDI pattern as a type-1 Standard MIDI File with an initial tempo event. */
    public static void write(Path file, MidiPattern pattern, int bpm)
            throws IOException, InvalidMidiDataException {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(pattern, "pattern");
        if (bpm < 20 || bpm > 300) throw new IllegalArgumentException("BPM must be 20..300.");
        Sequence sequence = new Sequence(Sequence.PPQ, PPQ);
        Track track = sequence.createTrack();

        int microsPerQuarter = (int) Math.round(60_000_000.0 / bpm);
        MetaMessage tempo = new MetaMessage();
        tempo.setMessage(0x51, new byte[] {
                (byte) (microsPerQuarter >>> 16),
                (byte) (microsPerQuarter >>> 8),
                (byte) microsPerQuarter
        }, 3);
        track.add(new MidiEvent(tempo, 0));

        for (MidiNote note : pattern.notes()) {
            ShortMessage off = new ShortMessage();
            off.setMessage(ShortMessage.NOTE_OFF, note.channel(), note.pitch(), 0);
            track.add(new MidiEvent(off, note.endTick()));
        }
        for (MidiNote note : pattern.notes()) {
            ShortMessage on = new ShortMessage();
            on.setMessage(ShortMessage.NOTE_ON, note.channel(), note.pitch(), note.velocity());
            track.add(new MidiEvent(on, note.startTick()));
        }

        if (MidiSystem.write(sequence, 1, file.toFile()) <= 0)
            throw new IOException("No MIDI file writer is available for Standard MIDI File type 1.");
    }

    /**
     * Exports a complete arrangement lane as a type-1 MIDI file. Clip trims and offsets
     * are applied, muted clips are skipped, and all tempo-map changes are preserved.
     */
    public static void writePlaylist(Path file, Playlist playlist, Map<UUID, MidiPattern> patterns,
                                     TempoMap tempoMap, int timeSignatureNumerator,
                                     int timeSignatureDenominator)
            throws IOException, InvalidMidiDataException {
        writePlaylists(file, List.of(Objects.requireNonNull(playlist, "playlist")), patterns,
                tempoMap, timeSignatureNumerator, timeSignatureDenominator);
    }

    /**
     * Exports every arrangement lane as a separate MIDI track with a shared conductor track.
     * Clip trims and offsets are applied, muted clips are skipped, and tempo/signature maps
     * are preserved once in the conductor track.
     */
    public static void writePlaylists(Path file, List<Playlist> playlists,
                                      Map<UUID, MidiPattern> patterns, TempoMap tempoMap,
                                      int timeSignatureNumerator, int timeSignatureDenominator)
            throws IOException, InvalidMidiDataException {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(playlists, "playlists");
        Objects.requireNonNull(patterns, "patterns");
        Objects.requireNonNull(tempoMap, "tempoMap");
        if (timeSignatureNumerator < 1 || timeSignatureNumerator > 32
                || timeSignatureDenominator < 1 || timeSignatureDenominator > 32
                || (timeSignatureDenominator & (timeSignatureDenominator - 1)) != 0)
            throw new IllegalArgumentException("Invalid time signature.");

        Sequence sequence = new Sequence(Sequence.PPQ, PPQ);
        Track conductor = sequence.createTrack();
        byte[] conductorName = "MRS Conductor".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        MetaMessage conductorTrackName = new MetaMessage();
        conductorTrackName.setMessage(0x03, conductorName, conductorName.length);
        conductor.add(new MidiEvent(conductorTrackName, 0));

        for (var change : tempoMap.changes()) {
            int microsPerQuarter = (int) Math.round(60_000_000.0 / change.bpm());
            MetaMessage tempo = new MetaMessage();
            tempo.setMessage(0x51, new byte[] {
                    (byte) (microsPerQuarter >>> 16),
                    (byte) (microsPerQuarter >>> 8),
                    (byte) microsPerQuarter
            }, 3);
            conductor.add(new MidiEvent(tempo, change.tick()));
        }
        int denominatorPower = Integer.numberOfTrailingZeros(timeSignatureDenominator);
        MetaMessage signature = new MetaMessage();
        signature.setMessage(0x58, new byte[] {
                (byte) timeSignatureNumerator, (byte) denominatorPower, 24, 8
        }, 4);
        conductor.add(new MidiEvent(signature, 0));

        record NoteEvent(long tick, int priority, MidiNote note, boolean noteOn) {}
        for (Playlist playlist : playlists) {
            Objects.requireNonNull(playlist, "playlist entry");
            Track arrangement = sequence.createTrack();
            byte[] nameBytes = playlist.name().getBytes(java.nio.charset.StandardCharsets.UTF_8);
            MetaMessage arrangementName = new MetaMessage();
            arrangementName.setMessage(0x03, nameBytes, nameBytes.length);
            arrangement.add(new MidiEvent(arrangementName, 0));

            List<NoteEvent> events = new ArrayList<>();
            for (PlaylistClip clip : playlist.clips()) {
                if (clip.muted()) continue;
                MidiPattern pattern = patterns.get(clip.sourceId());
                if (pattern == null)
                    throw new IOException("Playlist clip references missing MIDI pattern: " + clip.sourceId());
                long sourceStart = clip.sourceOffsetTicks();
                long sourceEnd;
                try {
                    sourceEnd = Math.addExact(sourceStart, clip.lengthTicks());
                } catch (ArithmeticException exception) {
                    throw new IOException("Playlist clip source range exceeds supported MIDI tick range.", exception);
                }
                for (MidiNote note : pattern.notes()) {
                    long clippedStart = Math.max(note.startTick(), sourceStart);
                    long clippedEnd = Math.min(note.endTick(), sourceEnd);
                    if (clippedEnd <= clippedStart || note.velocity() == 0) continue;
                    long outputStart;
                    long outputEnd;
                    try {
                        outputStart = Math.addExact(clip.startTick(), clippedStart - sourceStart);
                        outputEnd = Math.addExact(clip.startTick(), clippedEnd - sourceStart);
                    } catch (ArithmeticException exception) {
                        throw new IOException("Playlist note position exceeds supported MIDI tick range.", exception);
                    }
                    MidiNote clipped = new MidiNote(note.id(), note.pitch(), note.velocity(), note.channel(),
                            outputStart, outputEnd - outputStart);
                    events.add(new NoteEvent(outputEnd, 0, clipped, false));
                    events.add(new NoteEvent(outputStart, 1, clipped, true));
                }
            }

            events.sort(java.util.Comparator.comparingLong(NoteEvent::tick)
                    .thenComparingInt(NoteEvent::priority)
                    .thenComparingInt(event -> event.note().channel())
                    .thenComparingInt(event -> event.note().pitch()));
            for (NoteEvent event : events) {
                ShortMessage message = new ShortMessage();
                MidiNote note = event.note();
                message.setMessage(event.noteOn() ? ShortMessage.NOTE_ON : ShortMessage.NOTE_OFF,
                        note.channel(), note.pitch(), event.noteOn() ? note.velocity() : 0);
                arrangement.add(new MidiEvent(message, event.tick()));
            }
        }

        Path output = file.toAbsolutePath().normalize();
        Path parent = output.getParent();
        if (parent != null) Files.createDirectories(parent);
        if (MidiSystem.write(sequence, 1, output.toFile()) <= 0)
            throw new IOException("No MIDI file writer is available for Standard MIDI File type 1.");
    }

    private static int readInitialTempo(Sequence sequence) {
        long tempoTick = Long.MAX_VALUE;
        int microsPerQuarter = 500_000;
        for (Track track : sequence.getTracks()) {
            for (int i = 0; i < track.size(); i++) {
                MidiEvent event = track.get(i);
                if (event.getTick() > tempoTick || !(event.getMessage() instanceof MetaMessage meta)
                        || meta.getType() != 0x51 || meta.getData().length != 3) continue;
                byte[] data = meta.getData();
                int micros = ((data[0] & 0xff) << 16) | ((data[1] & 0xff) << 8) | (data[2] & 0xff);
                if (micros > 0) {
                    tempoTick = event.getTick();
                    microsPerQuarter = micros;
                }
            }
        }
        return Math.max(20, Math.min(300, (int) Math.round(60_000_000.0 / microsPerQuarter)));
    }

    private static long scaleTick(long tick, int sourcePpq) throws InvalidMidiDataException {
        try {
            return new BigInteger(Long.toString(tick)).multiply(BigInteger.valueOf(PPQ))
                    .add(BigInteger.valueOf(sourcePpq / 2L))
                    .divide(BigInteger.valueOf(sourcePpq)).longValueExact();
        } catch (ArithmeticException ex) {
            throw new InvalidMidiDataException("MIDI tick position exceeds supported range.");
        }
    }
}
