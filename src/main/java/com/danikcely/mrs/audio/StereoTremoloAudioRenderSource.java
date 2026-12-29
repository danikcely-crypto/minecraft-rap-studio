package com.danikcely.mrs.audio;

import com.danikcely.mrs.audio.api.AudioRenderSource;
import java.util.Objects;

/** Stereo tremolo with phase-offset LFOs and smoothed modulation depth. */
public final class StereoTremoloAudioRenderSource implements AudioRenderSource {
    private final AudioRenderSource source;
    private final int sampleRate;
    private volatile float rateHz = 4.0f;
    private volatile float depth = 0.5f;
    private volatile float width = 0.0f;
    private volatile float baseGain = 1.0f;
    private double phase;

    public StereoTremoloAudioRenderSource(AudioRenderSource source, int sampleRate) {
        this.source = Objects.requireNonNull(source, "source");
        if (sampleRate < 8000 || sampleRate > 192000) {
            throw new IllegalArgumentException("Sample rate must be between 8 and 192 kHz.");
        }
        this.sampleRate = sampleRate;
    }

    public void setRateHz(float value) {
        if (!Float.isFinite(value) || value < 0.01f || value > 20.0f)
            throw new IllegalArgumentException("Tremolo rate must be between 0.01 and 20 Hz.");
        rateHz = value;
    }

    public void setDepth(float value) {
        if (!Float.isFinite(value) || value < 0.0f || value > 1.0f)
            throw new IllegalArgumentException("Tremolo depth must be between 0 and 1.");
        depth = value;
    }

    /** 0 is mono modulation; 1 offsets the right LFO by half a cycle. */
    public void setWidth(float value) {
        if (!Float.isFinite(value) || value < 0.0f || value > 1.0f)
            throw new IllegalArgumentException("Tremolo width must be between 0 and 1.");
        width = value;
    }

    public void setBaseGain(float value) {
        if (!Float.isFinite(value) || value < 0.0f || value > 2.0f)
            throw new IllegalArgumentException("Base gain must be between 0 and 2.");
        baseGain = value;
    }

    public float rateHz() { return rateHz; }
    public float depth() { return depth; }
    public float width() { return width; }
    public float baseGain() { return baseGain; }

    @Override
    public void render(float[] output, int frameCount) {
        Objects.requireNonNull(output, "output");
        if (frameCount < 0 || frameCount > output.length / 2)
            throw new IllegalArgumentException("Frame count exceeds stereo output buffer.");
        source.render(output, frameCount);
        double increment = 2.0 * Math.PI * rateHz / sampleRate;
        double stereoOffset = Math.PI * width;
        float currentDepth = depth;
        float currentBase = baseGain;
        for (int frame = 0; frame < frameCount; frame++) {
            double leftLfo = 0.5 + 0.5 * Math.sin(phase);
            double rightLfo = 0.5 + 0.5 * Math.sin(phase + stereoOffset);
            float leftGain = currentBase * (1.0f - currentDepth * (float) leftLfo);
            float rightGain = currentBase * (1.0f - currentDepth * (float) rightLfo);
            int index = frame * 2;
            float left = output[index];
            float right = output[index + 1];
            output[index] = Float.isFinite(left) ? left * leftGain : 0.0f;
            output[index + 1] = Float.isFinite(right) ? right * rightGain : 0.0f;
            phase += increment;
            if (phase >= 2.0 * Math.PI) phase -= 2.0 * Math.PI;
        }
    }

    @Override
    public boolean isFinished() {
        return source.isFinished();
    }
}
