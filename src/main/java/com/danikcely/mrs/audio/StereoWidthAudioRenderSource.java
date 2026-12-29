package com.danikcely.mrs.audio;

import com.danikcely.mrs.audio.api.AudioRenderSource;
import java.util.Objects;

/** Mid/side stereo width processor. Width 0 collapses to mono, 1 is transparent, 2 doubles side. */
public final class StereoWidthAudioRenderSource implements AudioRenderSource {
    private final AudioRenderSource source;
    private volatile float width = 1.0f;
    private volatile float outputGain = 1.0f;

    public StereoWidthAudioRenderSource(AudioRenderSource source) {
        this.source = Objects.requireNonNull(source, "source");
    }

    public void setWidth(float value) {
        if (!Float.isFinite(value) || value < 0.0f || value > 2.0f)
            throw new IllegalArgumentException("Width must be between 0 and 2.");
        width = value;
    }

    public void setOutputGain(float value) {
        if (!Float.isFinite(value) || value < 0.0f || value > 4.0f)
            throw new IllegalArgumentException("Output gain must be between 0 and 4.");
        outputGain = value;
    }

    public float width() { return width; }
    public float outputGain() { return outputGain; }

    @Override
    public void render(float[] output, int frameCount) {
        Objects.requireNonNull(output, "output");
        if (frameCount < 0 || (long) frameCount * 2 > output.length)
            throw new IllegalArgumentException("Output buffer is too small for stereo frames.");
        source.render(output, frameCount);
        float sideGain = width;
        float gain = outputGain;
        for (int i = 0; i < frameCount; i++) {
            int index = i * 2;
            float left = finiteOrZero(output[index]);
            float right = finiteOrZero(output[index + 1]);
            float mid = (left + right) * 0.5f;
            float side = (left - right) * 0.5f * sideGain;
            output[index] = finiteOrZero((mid + side) * gain);
            output[index + 1] = finiteOrZero((mid - side) * gain);
        }
    }

    private static float finiteOrZero(float value) {
        return Float.isFinite(value) ? value : 0.0f;
    }

    @Override public boolean isFinished() { return source.isFinished(); }
}
