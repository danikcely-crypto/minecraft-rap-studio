package com.danikcely.mrs.audio;

import com.danikcely.mrs.audio.api.AudioRenderSource;
import java.util.Objects;

/**
 * Stereo chorus with independent phase-offset LFOs and fractional-delay interpolation.
 * The delay buffers are allocated once; render() does not allocate.
 */
public final class StereoChorusAudioRenderSource implements AudioRenderSource {
    private static final float MAX_DELAY_MS = 60.0f;
    private final AudioRenderSource source;
    private final int sampleRate;
    private final float[] leftBuffer;
    private final float[] rightBuffer;
    private volatile float rateHz = 0.8f;
    private volatile float depthMs = 6.0f;
    private volatile float baseDelayMs = 18.0f;
    private volatile float wet = 0.35f;
    private volatile float dry = 1.0f;
    private volatile float width = 0.5f;
    private double phase;
    private int writeIndex;

    public StereoChorusAudioRenderSource(AudioRenderSource source, int sampleRate) {
        this.source = Objects.requireNonNull(source, "source");
        if (sampleRate < 8000 || sampleRate > 192000) {
            throw new IllegalArgumentException("Sample rate must be between 8 and 192 kHz.");
        }
        this.sampleRate = sampleRate;
        int capacity = (int) Math.ceil(sampleRate * MAX_DELAY_MS / 1000.0) + 2;
        leftBuffer = new float[capacity];
        rightBuffer = new float[capacity];
    }

    public void setRateHz(float value) {
        if (!Float.isFinite(value) || value < 0.05f || value > 8.0f)
            throw new IllegalArgumentException("Rate must be between 0.05 and 8 Hz.");
        rateHz = value;
    }

    public void setDepthMs(float value) {
        if (!Float.isFinite(value) || value < 0.0f || value > 18.0f)
            throw new IllegalArgumentException("Depth must be between 0 and 18 ms.");
        depthMs = value;
    }

    public void setBaseDelayMs(float value) {
        if (!Float.isFinite(value) || value < 1.0f || value > 40.0f)
            throw new IllegalArgumentException("Base delay must be between 1 and 40 ms.");
        baseDelayMs = value;
    }

    public void setWet(float value) {
        if (!Float.isFinite(value) || value < 0.0f || value > 1.0f)
            throw new IllegalArgumentException("Wet level must be between 0 and 1.");
        wet = value;
    }

    public void setDry(float value) {
        if (!Float.isFinite(value) || value < 0.0f || value > 1.0f)
            throw new IllegalArgumentException("Dry level must be between 0 and 1.");
        dry = value;
    }

    public void setWidth(float value) {
        if (!Float.isFinite(value) || value < 0.0f || value > 1.0f)
            throw new IllegalArgumentException("Width must be between 0 and 1.");
        width = value;
    }

    public float rateHz() { return rateHz; }
    public float depthMs() { return depthMs; }
    public float baseDelayMs() { return baseDelayMs; }
    public float wet() { return wet; }
    public float dry() { return dry; }
    public float width() { return width; }

    @Override
    public synchronized void render(float[] output, int frameCount) {
        Objects.requireNonNull(output, "output");
        if (frameCount < 0 || (long) frameCount * 2 > output.length)
            throw new IllegalArgumentException("Output buffer is too small for stereo frames.");
        source.render(output, frameCount);

        float rate = rateHz;
        float depthFrames = depthMs * sampleRate / 1000.0f;
        float baseFrames = baseDelayMs * sampleRate / 1000.0f;
        float wetLevel = wet;
        float dryLevel = dry;
        float stereoWidth = width;
        double phaseStep = 2.0 * Math.PI * rate / sampleRate;
        int capacity = leftBuffer.length;

        for (int frame = 0; frame < frameCount; frame++) {
            int index = frame * 2;
            float inputLeft = finiteOrZero(output[index]);
            float inputRight = finiteOrZero(output[index + 1]);

            double leftLfo = Math.sin(phase);
            double rightLfo = Math.sin(phase + Math.PI * stereoWidth);
            float leftDelay = baseFrames + depthFrames * (float) ((leftLfo + 1.0) * 0.5);
            float rightDelay = baseFrames + depthFrames * (float) ((rightLfo + 1.0) * 0.5);
            float delayedLeft = read(leftBuffer, writeIndex, leftDelay, capacity);
            float delayedRight = read(rightBuffer, writeIndex, rightDelay, capacity);

            leftBuffer[writeIndex] = inputLeft;
            rightBuffer[writeIndex] = inputRight;
            output[index] = finiteOrZero(inputLeft * dryLevel + delayedLeft * wetLevel);
            output[index + 1] = finiteOrZero(inputRight * dryLevel + delayedRight * wetLevel);

            if (++writeIndex == capacity) writeIndex = 0;
            phase += phaseStep;
            if (phase >= 2.0 * Math.PI) phase -= 2.0 * Math.PI;
        }
    }

    private static float read(float[] buffer, int write, float delay, int capacity) {
        float bounded = Math.max(1.0f, Math.min(capacity - 2.0f, delay));
        int whole = (int) bounded;
        float fraction = bounded - whole;
        int a = write - whole;
        if (a < 0) a += capacity;
        int b = a - 1;
        if (b < 0) b += capacity;
        return buffer[a] * (1.0f - fraction) + buffer[b] * fraction;
    }

    private static float finiteOrZero(float value) {
        return Float.isFinite(value) ? value : 0.0f;
    }

    @Override public boolean isFinished() { return source.isFinished(); }
}
