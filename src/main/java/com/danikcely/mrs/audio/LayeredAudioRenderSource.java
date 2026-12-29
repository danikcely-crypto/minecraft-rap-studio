package com.danikcely.mrs.audio;

import com.danikcely.mrs.audio.api.AudioRenderSource;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * Mixes multiple stereo render sources into one output without allocating on each render call.
 * Each child is rendered once per block; the summed signal is hard-limited to [-1, 1].
 */
public final class LayeredAudioRenderSource implements AudioRenderSource {
    private final List<AudioRenderSource> sources;
    private final float[] scratch;

    public LayeredAudioRenderSource(List<? extends AudioRenderSource> sources, int maxBlockFrames) {
        Objects.requireNonNull(sources, "sources");
        if (maxBlockFrames < 1 || maxBlockFrames > 1_048_576)
            throw new IllegalArgumentException("Maximum block size must be between 1 and 1048576 frames.");
        this.sources = List.copyOf(sources);
        if (this.sources.stream().anyMatch(Objects::isNull))
            throw new IllegalArgumentException("Audio source list cannot contain null entries.");
        this.scratch = new float[Math.multiplyExact(maxBlockFrames, 2)];
    }

    @Override
    public synchronized void render(float[] output, int frameCount) {
        Objects.requireNonNull(output, "output");
        if (frameCount < 0 || (long) frameCount * 2 > output.length)
            throw new IllegalArgumentException("Output buffer is too small for stereo frames.");
        if ((long) frameCount * 2 > scratch.length)
            throw new IllegalArgumentException("Requested block exceeds configured maximum frame count.");

        int samples = frameCount * 2;
        Arrays.fill(output, 0, samples, 0.0f);
        for (AudioRenderSource source : sources) {
            if (source.isFinished()) continue;
            Arrays.fill(scratch, 0, samples, 0.0f);
            source.render(scratch, frameCount);
            for (int i = 0; i < samples; i++) output[i] += scratch[i];
        }
        for (int i = 0; i < samples; i++) {
            float sample = output[i];
            if (!Float.isFinite(sample)) sample = 0.0f;
            output[i] = Math.max(-1.0f, Math.min(1.0f, sample));
        }
    }

    @Override
    public synchronized boolean isFinished() {
        for (AudioRenderSource source : sources)
            if (!source.isFinished()) return false;
        return true;
    }

    public int sourceCount() {
        return sources.size();
    }
}
