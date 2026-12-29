package com.danikcely.mrs.audio;

import com.danikcely.mrs.audio.api.AudioRenderSource;
import java.util.Objects;

/** Stereo bit crusher with quantized bit depth and sample-and-hold downsampling. */
public final class StereoBitCrusherAudioRenderSource implements AudioRenderSource {
    private final AudioRenderSource source;
    private volatile int bitDepth = 12;
    private volatile int downsampleFactor = 2;
    private volatile float mix = 1.0f;
    private volatile float outputGain = 1.0f;
    private int heldFrames;
    private float heldLeft, heldRight;

    public StereoBitCrusherAudioRenderSource(AudioRenderSource source) {
        this.source = Objects.requireNonNull(source, "source");
    }

    public void setBitDepth(int value) {
        if (value < 4 || value > 24)
            throw new IllegalArgumentException("Bit depth must be between 4 and 24.");
        bitDepth = value;
    }

    public void setDownsampleFactor(int value) {
        if (value < 1 || value > 64)
            throw new IllegalArgumentException("Downsample factor must be between 1 and 64.");
        downsampleFactor = value;
    }

    public void setMix(float value) {
        if (!Float.isFinite(value) || value < 0.0f || value > 1.0f)
            throw new IllegalArgumentException("Mix must be between 0 and 1.");
        mix = value;
    }

    public void setOutputGain(float value) {
        if (!Float.isFinite(value) || value < 0.0f || value > 4.0f)
            throw new IllegalArgumentException("Output gain must be between 0 and 4.");
        outputGain = value;
    }

    public int bitDepth() { return bitDepth; }
    public int downsampleFactor() { return downsampleFactor; }
    public float mix() { return mix; }
    public float outputGain() { return outputGain; }

    @Override
    public synchronized void render(float[] output, int frameCount) {
        Objects.requireNonNull(output, "output");
        if (frameCount < 0 || (long) frameCount * 2 > output.length)
            throw new IllegalArgumentException("Output buffer is too small for stereo frames.");
        source.render(output, frameCount);

        int depth = bitDepth;
        int factor = downsampleFactor;
        float wet = mix;
        float dry = 1.0f - wet;
        float gain = outputGain;
        double levels = Math.pow(2.0, depth - 1) - 1.0;

        for (int frame = 0; frame < frameCount; frame++) {
            int index = frame * 2;
            float inputLeft = finiteOrZero(output[index]);
            float inputRight = finiteOrZero(output[index + 1]);
            if (heldFrames == 0) {
                heldLeft = quantize(inputLeft, levels);
                heldRight = quantize(inputRight, levels);
            }
            output[index] = finiteOrZero((inputLeft * dry + heldLeft * wet) * gain);
            output[index + 1] = finiteOrZero((inputRight * dry + heldRight * wet) * gain);
            heldFrames++;
            if (heldFrames >= factor) heldFrames = 0;
        }
    }

    private static float quantize(float sample, double levels) {
        float clamped = Math.max(-1.0f, Math.min(1.0f, sample));
        return (float) (Math.rint(clamped * levels) / levels);
    }

    private static float finiteOrZero(float value) {
        return Float.isFinite(value) ? value : 0.0f;
    }

    @Override public boolean isFinished() { return source.isFinished(); }
}
