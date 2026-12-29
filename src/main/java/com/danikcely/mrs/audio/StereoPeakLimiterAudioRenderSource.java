package com.danikcely.mrs.audio;

import com.danikcely.mrs.audio.api.AudioRenderSource;
import java.util.Objects;

/**
 * Stereo-linked peak limiter with instantaneous gain reduction and smoothed release.
 * This is a sample-peak safety stage (not an oversampled true-peak limiter).
 */
public final class StereoPeakLimiterAudioRenderSource implements AudioRenderSource {
    private final AudioRenderSource source;
    private final int sampleRate;
    private volatile float ceilingDb = -1.0f;
    private volatile float releaseMs = 80.0f;
    private float gain = 1.0f;

    public StereoPeakLimiterAudioRenderSource(AudioRenderSource source, int sampleRate) {
        this.source = Objects.requireNonNull(source, "source");
        if (sampleRate < 8000 || sampleRate > 192000) {
            throw new IllegalArgumentException("Sample rate must be between 8 and 192 kHz.");
        }
        this.sampleRate = sampleRate;
    }

    public void setCeilingDb(float value) {
        if (!Float.isFinite(value) || value < -24.0f || value > 0.0f) {
            throw new IllegalArgumentException("Ceiling must be between -24 and 0 dB.");
        }
        ceilingDb = value;
    }

    public void setReleaseMs(float value) {
        if (!Float.isFinite(value) || value < 1.0f || value > 1000.0f) {
            throw new IllegalArgumentException("Release must be between 1 and 1000 ms.");
        }
        releaseMs = value;
    }

    public float ceilingDb() { return ceilingDb; }
    public float releaseMs() { return releaseMs; }

    @Override
    public synchronized void render(float[] output, int frameCount) {
        Objects.requireNonNull(output, "output");
        if (frameCount < 0 || (long) frameCount * 2 > output.length) {
            throw new IllegalArgumentException("Output buffer is too small for stereo frames.");
        }
        source.render(output, frameCount);

        float ceiling = (float) Math.pow(10.0, ceilingDb / 20.0);
        float releaseCoefficient = (float) Math.exp(-1.0 / (sampleRate * releaseMs * 0.001));
        for (int frame = 0; frame < frameCount; frame++) {
            int index = frame * 2;
            float left = finiteOrZero(output[index]);
            float right = finiteOrZero(output[index + 1]);
            float peak = Math.max(Math.abs(left), Math.abs(right));
            float targetGain = peak > ceiling ? ceiling / peak : 1.0f;

            // Gain reduction is immediate; recovery follows the configured release.
            if (targetGain < gain) {
                gain = targetGain;
            } else {
                gain = 1.0f - (1.0f - gain) * releaseCoefficient;
            }
            float limitedLeft = left * gain;
            float limitedRight = right * gain;
            float outputPeak = Math.max(Math.abs(limitedLeft), Math.abs(limitedRight));
            if (outputPeak > ceiling) {
                float safetyScale = ceiling / outputPeak;
                gain *= safetyScale;
                limitedLeft *= safetyScale;
                limitedRight *= safetyScale;
            }
            output[index] = limitedLeft;
            output[index + 1] = limitedRight;
        }
    }

    private static float finiteOrZero(float value) {
        return Float.isFinite(value) ? value : 0.0f;
    }

    @Override
    public boolean isFinished() {
        return source.isFinished();
    }
}
