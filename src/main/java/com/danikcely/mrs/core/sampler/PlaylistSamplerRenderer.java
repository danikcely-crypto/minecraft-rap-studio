package com.danikcely.mrs.core.sampler;

import com.danikcely.mrs.core.midi.MidiNote;
import com.danikcely.mrs.core.midi.MidiPattern;
import com.danikcely.mrs.core.playlist.Playlist;
import com.danikcely.mrs.core.playlist.PlaylistClip;
import com.danikcely.mrs.core.time.TempoMap;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Offline arrangement renderer for a Playlist containing MIDI-pattern clips.
 * Each clip receives an independent sampler voice pool so overlapping instances
 * of the same source pattern do not share note identities or release state.
 */
public final class PlaylistSamplerRenderer {
    private static final double MAX_RENDER_SECONDS = 300.0;

    private PlaylistSamplerRenderer() {}

    public static float[] render(Playlist playlist, Map<UUID, MidiPattern> patterns,
                                 SamplerInstrument instrument, Map<UUID, SamplePcmData> samples,
                                 TempoMap tempoMap, double sampleRate, int maxVoices) {
        Objects.requireNonNull(playlist, "playlist");
        Objects.requireNonNull(patterns, "patterns");
        Objects.requireNonNull(instrument, "instrument");
        Objects.requireNonNull(samples, "samples");
        Objects.requireNonNull(tempoMap, "tempoMap");
        if (!Double.isFinite(sampleRate) || sampleRate < 8000 || sampleRate > 384000)
            throw new IllegalArgumentException("Render sample rate must be between 8 and 384 kHz.");

        long endTick = playlist.clips().stream().filter(clip -> !clip.muted())
                .mapToLong(PlaylistClip::endTick).max().orElse(0);
        if (endTick == 0) return new float[0];
        long totalFrames = framesAt(endTick, tempoMap, sampleRate);
        if (totalFrames < 1 || totalFrames > MAX_RENDER_SECONDS * sampleRate
                || totalFrames > Integer.MAX_VALUE / 2L)
            throw new IllegalArgumentException("Playlist render exceeds the five-minute or buffer-size limit.");

        float[] output = new float[Math.toIntExact(totalFrames * 2)];
        for (PlaylistClip clip : playlist.clips()) {
            if (clip.muted()) continue;
            MidiPattern source = patterns.get(clip.sourceId());
            if (source == null)
                throw new IllegalArgumentException("Playlist clip references missing MIDI pattern: " + clip.sourceId());
            long sourceEnd = Math.addExact(clip.sourceOffsetTicks(), clip.lengthTicks());
            if (sourceEnd > source.lengthTicks())
                throw new IllegalArgumentException("Playlist clip extends beyond its source MIDI pattern.");

            List<MidiNote> notes = new ArrayList<>();
            for (MidiNote note : source.notes()) {
                long clippedStart = Math.max(note.startTick(), clip.sourceOffsetTicks());
                long clippedEnd = Math.min(note.endTick(), sourceEnd);
                if (clippedEnd <= clippedStart || note.velocity() == 0) continue;
                notes.add(new MidiNote(UUID.randomUUID(), note.pitch(), note.velocity(), note.channel(),
                        clippedStart - clip.sourceOffsetTicks(), clippedEnd - clippedStart));
            }
            if (notes.isEmpty()) continue;

            MidiPattern section = new MidiPattern(UUID.randomUUID(), source.name() + " [clip]",
                    clip.lengthTicks(), notes);
            PolyphonicSampler sampler = new PolyphonicSampler(instrument, samples, sampleRate, maxVoices);
            float[] rendered = MidiSamplerRenderer.render(section, tempoMap, sampler, sampleRate);
            long destinationFrame = framesAt(clip.startTick(), tempoMap, sampleRate);
            int availableFrames = Math.toIntExact(Math.min(rendered.length / 2L, totalFrames - destinationFrame));
            for (int frame = 0; frame < availableFrames; frame++) {
                int sourceIndex = frame * 2;
                int destinationIndex = Math.toIntExact((destinationFrame + frame) * 2);
                output[destinationIndex] += rendered[sourceIndex] * (float) clip.gain();
                output[destinationIndex + 1] += rendered[sourceIndex + 1] * (float) clip.gain();
            }
        }
        return output;
    }

    private static long framesAt(long tick, TempoMap tempoMap, double sampleRate) {
        double frames = tempoMap.secondsBetween(0, tick) * sampleRate;
        if (!Double.isFinite(frames) || frames < 0 || frames > Integer.MAX_VALUE / 2.0)
            throw new IllegalArgumentException("Playlist render is too large.");
        return Math.round(frames);
    }
}
