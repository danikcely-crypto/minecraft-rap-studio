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
import java.util.Set;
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
        return render(playlist, patterns, instrument, samples, Set.of(), tempoMap, sampleRate, maxVoices);
    }

    /** Renders MIDI clips and audio-asset clips in the same arrangement lane. */
    public static float[] render(Playlist playlist, Map<UUID, MidiPattern> patterns,
                                 SamplerInstrument instrument, Map<UUID, SamplePcmData> samples,
                                 Set<UUID> audioAssetIds, TempoMap tempoMap, double sampleRate, int maxVoices) {
        Objects.requireNonNull(playlist, "playlist");
        Objects.requireNonNull(patterns, "patterns");
        Objects.requireNonNull(samples, "samples");
        Objects.requireNonNull(audioAssetIds, "audioAssetIds");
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
            if (source == null) {
                if (!audioAssetIds.contains(clip.sourceId()))
                    throw new IllegalArgumentException("Playlist clip references missing MIDI pattern or audio asset: " + clip.sourceId());
                SamplePcmData audio = samples.get(clip.sourceId());
                if (audio == null)
                    throw new IllegalArgumentException("Audio clip source was not decoded: " + clip.sourceId());
                renderAudioClip(output, totalFrames, clip, audio, tempoMap, sampleRate);
                continue;
            }
            long sourceEnd = Math.addExact(clip.sourceOffsetTicks(), clip.lengthTicks());
            if (sourceEnd > source.lengthTicks())
                throw new IllegalArgumentException("Playlist clip extends beyond its source MIDI pattern.");

            if (instrument == null)
                throw new IllegalArgumentException("MIDI clips require a sampler instrument.");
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
            long clipFrames = framesAt(clip.endTick(), tempoMap, sampleRate) - destinationFrame;
            long fadeInFrames = clip.fadeInTicks() == 0 ? 0
                    : framesAt(clip.startTick() + clip.fadeInTicks(), tempoMap, sampleRate) - destinationFrame;
            long fadeOutFrames = clip.fadeOutTicks() == 0 ? 0
                    : framesAt(clip.endTick(), tempoMap, sampleRate)
                        - framesAt(clip.endTick() - clip.fadeOutTicks(), tempoMap, sampleRate);
            int availableFrames = Math.toIntExact(Math.min(rendered.length / 2L, totalFrames - destinationFrame));
            for (int frame = 0; frame < availableFrames; frame++) {
                int sourceIndex = frame * 2;
                int destinationIndex = Math.toIntExact((destinationFrame + frame) * 2);
                float envelope = fadeGain(frame, clipFrames, fadeInFrames, fadeOutFrames);
                float gain = (float) clip.gain() * envelope;
                output[destinationIndex] += rendered[sourceIndex] * gain;
                output[destinationIndex + 1] += rendered[sourceIndex + 1] * gain;
            }
        }
        return output;
    }

    private static void renderAudioClip(float[] output, long totalFrames, PlaylistClip clip,
                                         SamplePcmData audio, TempoMap tempoMap, double outputRate) {
        long destinationFrame = framesAt(clip.startTick(), tempoMap, outputRate);
        long clipFrames = Math.round(tempoMap.secondsBetween(clip.startTick(), clip.endTick()) * outputRate);
        long fadeInFrames = clip.fadeInTicks() == 0 ? 0
                : framesAt(clip.startTick() + clip.fadeInTicks(), tempoMap, outputRate) - destinationFrame;
        long fadeOutFrames = clip.fadeOutTicks() == 0 ? 0
                : framesAt(clip.endTick(), tempoMap, outputRate)
                    - framesAt(clip.endTick() - clip.fadeOutTicks(), tempoMap, outputRate);
        long sourceOffsetFrame = Math.round(tempoMap.secondsBetween(0, clip.sourceOffsetTicks()) * audio.sampleRate());
        long availableFrames = Math.min(clipFrames, Math.max(0, audio.frameCount() - sourceOffsetFrame));
        availableFrames = Math.min(availableFrames, totalFrames - destinationFrame);
        if (availableFrames <= 0) return;
        float[] source = audio.samples();
        int sourceChannels = audio.channels();
        double sourceStep = audio.sampleRate() / outputRate;
        for (long frame = 0; frame < availableFrames; frame++) {
            double position = sourceOffsetFrame + frame * sourceStep;
            int first = (int) position;
            int second = Math.min(audio.frameCount() - 1, first + 1);
            float fraction = (float) (position - first);
            float left = interpolate(source[first * sourceChannels], source[second * sourceChannels], fraction);
            float right = sourceChannels == 1 ? left
                    : interpolate(source[first * sourceChannels + 1], source[second * sourceChannels + 1], fraction);
            int destination = Math.toIntExact((destinationFrame + frame) * 2);
            float envelope = fadeGain(frame, clipFrames, fadeInFrames, fadeOutFrames);
            float gain = (float) clip.gain() * envelope;
            output[destination] += left * gain;
            output[destination + 1] += right * gain;
        }
    }

    private static float fadeGain(long frame, long clipFrames, long fadeInFrames, long fadeOutFrames) {
        float gain = 1.0f;
        if (fadeInFrames > 0 && frame < fadeInFrames)
            gain = Math.min(gain, frame / (float) fadeInFrames);
        long fadeOutStart = clipFrames - fadeOutFrames;
        if (fadeOutFrames > 0 && frame >= fadeOutStart)
            gain = Math.min(gain, Math.max(0.0f, (clipFrames - frame) / (float) fadeOutFrames));
        return gain;
    }

    private static float interpolate(float first, float second, float fraction) {
        return first + (second - first) * fraction;
    }

    private static long framesAt(long tick, TempoMap tempoMap, double sampleRate) {
        double frames = tempoMap.secondsBetween(0, tick) * sampleRate;
        if (!Double.isFinite(frames) || frames < 0 || frames > Integer.MAX_VALUE / 2.0)
            throw new IllegalArgumentException("Playlist render is too large.");
        return Math.round(frames);
    }
}
