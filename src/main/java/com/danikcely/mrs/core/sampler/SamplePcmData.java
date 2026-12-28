package com.danikcely.mrs.core.sampler;

import java.util.Arrays;

/** Immutable interleaved floating-point sample data normalized to -1..1. */
public record SamplePcmData(float sampleRate, int channels, float[] samples) {
    public SamplePcmData {
        if (!Float.isFinite(sampleRate) || sampleRate < 8000 || sampleRate > 384000)
            throw new IllegalArgumentException("Sample rate must be between 8 and 384 kHz.");
        if (channels < 1 || channels > 2) throw new IllegalArgumentException("PCM data must be mono or stereo.");
        if (samples == null || samples.length == 0 || samples.length % channels != 0)
            throw new IllegalArgumentException("PCM data must contain complete frames.");
        samples = Arrays.copyOf(samples, samples.length);
        for (float value : samples)
            if (!Float.isFinite(value) || value < -1.0f || value > 1.0f)
                throw new IllegalArgumentException("PCM samples must be finite and normalized.");
    }
    @Override public float[] samples() { return Arrays.copyOf(samples, samples.length); }
    float sampleAt(int frame, int channel) { return samples[frame * channels + Math.min(channel, channels - 1)]; }
    public int frameCount() { return samples.length / channels; }
}
