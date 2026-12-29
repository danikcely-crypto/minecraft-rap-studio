package com.danikcely.mrs.audio;

import com.danikcely.mrs.audio.api.AudioRenderSource;
import java.util.Objects;

/** Stereo auto-pan stage with a sine LFO and constant-power left/right gains. */
public final class StereoAutoPanAudioRenderSource implements AudioRenderSource {
    private final AudioRenderSource source;
    private final int sampleRate;
    private volatile float rateHz = 0.5f;
    private volatile float depth = 1.0f;
    private volatile float center = 0.0f;
    private double phase;

    public StereoAutoPanAudioRenderSource(AudioRenderSource source, int sampleRate) {
        this.source = Objects.requireNonNull(source, "source");
        if (sampleRate < 8000 || sampleRate > 192000)
            throw new IllegalArgumentException("Sample rate must be between 8 and 192 kHz.");
        this.sampleRate = sampleRate;
    }

    public void setRateHz(float value) {
        if (!Float.isFinite(value) || value < 0.01f || value > 12.0f)
            throw new IllegalArgumentException("Rate must be between 0.01 and 12 Hz.");
        rateHz = value;
    }

    public void setDepth(float value) {
        if (!Float.isFinite(value) || value < 0.0f || value > 1.0f)
            throw new IllegalArgumentException("Depth must be between 0 and 1.");
        depth = value;
    }

    /** Static pan offset, from -1 (left) to +1 (right). */
    public void setCenter(float value) {
        if (!Float.isFinite(value) || value < -1.0f || value > 1.0f)
            throw new IllegalArgumentException("Center pan must be between -1 and 1.");
        center = value;
    }

    public float rateHz() { return rateHz; }
    public float depth() { return depth; }
    public float center() { return center; }

    @Override
    public synchronized void render(float[] output, int frameCount) {
        Objects.requireNonNull(output, "output");
        if (frameCount < 0 || (long) frameCount * 2 > output.length)
            throw new IllegalArgumentException("Output buffer is too small for stereo frames.");
        source.render(output, frameCount);

        double step = 2.0 * Math.PI * rateHz / sampleRate;
        float modulation = depth;
        float offset = center;
        for (int frame = 0; frame < frameCount; frame++) {
            float inputLeft = finiteOrZero(output[frame * 2]);
            float inputRight = finiteOrZero(output[frame * 2 + 1]);
            float pan = clamp(offset + (float) Math.sin(phase) * modulation, -1.0f, 1.0f);
            double angle = (pan + 1.0) * Math.PI * 0.25;
            float leftGain = (float) Math.cos(angle) * 1.41421356f;
            float rightGain = (float) Math.sin(angle) * 1.41421356f;
            output[frame * 2] = finiteOrZero(inputLeft * leftGain);
            output[frame * 2 + 1] = finiteOrZero(inputRight * rightGain);
            phase += step;
            if (phase >= 2.0 * Math.PI) phase -= 2.0 * Math.PI;
        }
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    private static float finiteOrZero(float value) {
        return Float.isFinite(value) ? value : 0.0f;
    }

    @Override public boolean isFinished() { return source.isFinished(); }
}
