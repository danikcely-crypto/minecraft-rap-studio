package com.danikcely.mrs.audio;

import com.danikcely.mrs.audio.api.AudioRenderSource;
import java.util.Objects;

/** Stereo soft-clip saturation with adjustable drive, wet/dry blend and output trim. */
public final class StereoSaturationAudioRenderSource implements AudioRenderSource {
    private final AudioRenderSource source;
    private volatile float driveDb;
    private volatile float mix = 1.0f;
    private volatile float outputDb;
    private volatile float bias;

    public StereoSaturationAudioRenderSource(AudioRenderSource source) {
        this.source = Objects.requireNonNull(source, "source");
    }

    public void setDriveDb(float value) {
        if (!Float.isFinite(value) || value < 0.0f || value > 36.0f) {
            throw new IllegalArgumentException("Drive must be between 0 and 36 dB.");
        }
        driveDb = value;
    }

    public void setMix(float value) {
        if (!Float.isFinite(value) || value < 0.0f || value > 1.0f) {
            throw new IllegalArgumentException("Mix must be between 0 and 1.");
        }
        mix = value;
    }

    public void setOutputDb(float value) {
        if (!Float.isFinite(value) || value < -24.0f || value > 24.0f) {
            throw new IllegalArgumentException("Output trim must be between -24 and 24 dB.");
        }
        outputDb = value;
    }

    /** Adds a small pre-shaper offset, useful for asymmetric harmonic colour. */
    public void setBias(float value) {
        if (!Float.isFinite(value) || value < -0.5f || value > 0.5f) {
            throw new IllegalArgumentException("Bias must be between -0.5 and 0.5.");
        }
        bias = value;
    }

    public float driveDb() { return driveDb; }
    public float mix() { return mix; }
    public float outputDb() { return outputDb; }
    public float bias() { return bias; }

    @Override
    public void render(float[] output, int frameCount) {
        Objects.requireNonNull(output, "output");
        if (frameCount < 0 || (long) frameCount * 2 > output.length) {
            throw new IllegalArgumentException("Output buffer is too small for stereo frames.");
        }
        source.render(output, frameCount);
        float drive = (float) Math.pow(10.0, driveDb / 20.0);
        float trim = (float) Math.pow(10.0, outputDb / 20.0);
        float wet = mix;
        float dry = 1.0f - wet;
        float offset = bias;
        float normalization = (float) Math.tanh(drive);
        if (normalization < 1.0e-6f) normalization = 1.0f;

        for (int i = 0; i < frameCount * 2; i++) {
            float input = finiteOrZero(output[i]);
            float shaped = (float) Math.tanh(input * drive + offset) / normalization;
            // Remove the bias-only DC component while retaining asymmetric harmonics.
            float biasDc = (float) Math.tanh(offset) / normalization;
            float saturated = shaped - biasDc;
            output[i] = finiteOrZero((input * dry + saturated * wet) * trim);
        }
    }

    private static float finiteOrZero(float value) {
        return Float.isFinite(value) ? value : 0.0f;
    }

    @Override public boolean isFinished() { return source.isFinished(); }
}
