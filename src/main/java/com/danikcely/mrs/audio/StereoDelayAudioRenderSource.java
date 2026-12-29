package com.danikcely.mrs.audio;

import com.danikcely.mrs.audio.api.AudioRenderSource;
import java.util.Objects;

/**
 * Allocation-free stereo delay with fractional delay interpolation and optional ping-pong feedback.
 * The delay line is allocated once; render() performs no allocations.
 */
public final class StereoDelayAudioRenderSource implements AudioRenderSource {
    private final AudioRenderSource source;
    private final int sampleRate;
    private final float[] leftDelay;
    private final float[] rightDelay;
    private volatile float delayMs;
    private volatile float feedback;
    private volatile float wet = 0.35f;
    private volatile float dry = 1.0f;
    private volatile boolean pingPong;
    private int writeIndex;

    public StereoDelayAudioRenderSource(AudioRenderSource source, int sampleRate, float maxDelayMs) {
        this.source = Objects.requireNonNull(source, "source");
        if (sampleRate < 8000 || sampleRate > 192000) {
            throw new IllegalArgumentException("Sample rate must be between 8 and 192 kHz.");
        }
        if (!Float.isFinite(maxDelayMs) || maxDelayMs < 1.0f || maxDelayMs > 5000.0f) {
            throw new IllegalArgumentException("Maximum delay must be between 1 and 5000 ms.");
        }
        this.sampleRate = sampleRate;
        int capacity = (int) Math.ceil(sampleRate * maxDelayMs / 1000.0) + 2;
        this.leftDelay = new float[capacity];
        this.rightDelay = new float[capacity];
        this.delayMs = Math.min(250.0f, maxDelayMs);
    }

    public void setDelayMs(float value) {
        if (!Float.isFinite(value) || value < 1.0f || value > maximumDelayMs()) {
            throw new IllegalArgumentException("Delay must be between 1 ms and the configured maximum.");
        }
        delayMs = value;
    }

    public void setFeedback(float value) {
        if (!Float.isFinite(value) || value < 0.0f || value > 0.95f) {
            throw new IllegalArgumentException("Feedback must be between 0 and 0.95.");
        }
        feedback = value;
    }

    public void setWet(float value) {
        if (!Float.isFinite(value) || value < 0.0f || value > 1.0f) {
            throw new IllegalArgumentException("Wet level must be between 0 and 1.");
        }
        wet = value;
    }

    public void setDry(float value) {
        if (!Float.isFinite(value) || value < 0.0f || value > 1.0f) {
            throw new IllegalArgumentException("Dry level must be between 0 and 1.");
        }
        dry = value;
    }

    public void setPingPong(boolean value) { pingPong = value; }
    public float delayMs() { return delayMs; }
    public float feedback() { return feedback; }
    public float wet() { return wet; }
    public float dry() { return dry; }
    public boolean pingPong() { return pingPong; }
    public float maximumDelayMs() { return (leftDelay.length - 2) * 1000.0f / sampleRate; }

    @Override
    public synchronized void render(float[] output, int frameCount) {
        Objects.requireNonNull(output, "output");
        if (frameCount < 0 || (long) frameCount * 2 > output.length) {
            throw new IllegalArgumentException("Output buffer is too small for stereo frames.");
        }
        source.render(output, frameCount);

        float delayFrames = delayMs * sampleRate / 1000.0f;
        int wholeFrames = (int) delayFrames;
        float fraction = delayFrames - wholeFrames;
        float currentFeedback = feedback;
        float currentWet = wet;
        float currentDry = dry;
        boolean crossFeedback = pingPong;
        int capacity = leftDelay.length;

        for (int frame = 0; frame < frameCount; frame++) {
            int inputIndex = frame * 2;
            float inputLeft = finiteOrZero(output[inputIndex]);
            float inputRight = finiteOrZero(output[inputIndex + 1]);

            int readA = writeIndex - wholeFrames;
            if (readA < 0) readA += capacity;
            int readB = readA - 1;
            if (readB < 0) readB += capacity;
            float delayedLeft = leftDelay[readA] * (1.0f - fraction) + leftDelay[readB] * fraction;
            float delayedRight = rightDelay[readA] * (1.0f - fraction) + rightDelay[readB] * fraction;

            float feedbackLeft = crossFeedback ? delayedRight : delayedLeft;
            float feedbackRight = crossFeedback ? delayedLeft : delayedRight;
            leftDelay[writeIndex] = finiteOrZero(inputLeft + feedbackLeft * currentFeedback);
            rightDelay[writeIndex] = finiteOrZero(inputRight + feedbackRight * currentFeedback);

            output[inputIndex] = finiteOrZero(inputLeft * currentDry + delayedLeft * currentWet);
            output[inputIndex + 1] = finiteOrZero(inputRight * currentDry + delayedRight * currentWet);

            if (++writeIndex == capacity) writeIndex = 0;
        }
    }

    @Override
    public synchronized boolean isFinished() {
        if (!source.isFinished()) return false;
        for (int i = 0; i < leftDelay.length; i++) {
            if (Math.abs(leftDelay[i]) > 1.0e-6f || Math.abs(rightDelay[i]) > 1.0e-6f) return false;
        }
        return true;
    }

    private static float finiteOrZero(float value) {
        return Float.isFinite(value) ? value : 0.0f;
    }
}
