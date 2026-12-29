package com.danikcely.mrs.audio;

import com.danikcely.mrs.audio.api.AudioRenderSource;
import java.util.Objects;

/**
 * Real-time stereo gain, pan and mute stage with sample-ramped parameter changes.
 * Parameter setters are safe from UI/control threads; render performs no allocation.
 */
public final class StereoGainAudioRenderSource implements AudioRenderSource {
    private static final float RAMP_SAMPLES = 128.0f;
    private final AudioRenderSource source;
    private volatile float targetGain = 1.0f;
    private volatile float targetPan;
    private volatile boolean muted;
    private float currentLeft = 1.0f;
    private float currentRight = 1.0f;

    public StereoGainAudioRenderSource(AudioRenderSource source) {
        this.source = Objects.requireNonNull(source, "source");
    }

    /** Sets linear gain in [0, 4]. */
    public void setGain(float gain) {
        if (!Float.isFinite(gain) || gain < 0.0f || gain > 4.0f)
            throw new IllegalArgumentException("Gain must be finite and between 0 and 4.");
        targetGain = gain;
    }

    /** Sets balance/pan in [-1, 1], where -1 is left and +1 is right. */
    public void setPan(float pan) {
        if (!Float.isFinite(pan) || pan < -1.0f || pan > 1.0f)
            throw new IllegalArgumentException("Pan must be finite and between -1 and 1.");
        targetPan = pan;
    }

    public void setMuted(boolean muted) {
        this.muted = muted;
    }

    public float gain() { return targetGain; }
    public float pan() { return targetPan; }
    public boolean isMuted() { return muted; }

    @Override
    public synchronized void render(float[] output, int frameCount) {
        Objects.requireNonNull(output, "output");
        if (frameCount < 0 || (long) frameCount * 2 > output.length)
            throw new IllegalArgumentException("Output buffer is too small for stereo frames.");
        source.render(output, frameCount);

        float gain = muted ? 0.0f : targetGain;
        float pan = targetPan;
        // Constant-power balance: center keeps each channel at unity.
        float leftTarget = gain * (float) Math.sqrt(pan > 0 ? 1.0 - pan : 1.0);
        float rightTarget = gain * (float) Math.sqrt(pan < 0 ? 1.0 + pan : 1.0);
        if (frameCount == 0) return;
        float leftStep = (leftTarget - currentLeft) / Math.min(RAMP_SAMPLES, frameCount);
        float rightStep = (rightTarget - currentRight) / Math.min(RAMP_SAMPLES, frameCount);
        int rampFrames = Math.min((int) RAMP_SAMPLES, frameCount);
        for (int frame = 0; frame < rampFrames; frame++) {
            currentLeft += leftStep;
            currentRight += rightStep;
            int index = frame * 2;
            output[index] *= currentLeft;
            output[index + 1] *= currentRight;
        }
        for (int frame = rampFrames; frame < frameCount; frame++) {
            int index = frame * 2;
            output[index] *= leftTarget;
            output[index + 1] *= rightTarget;
        }
        currentLeft = leftTarget;
        currentRight = rightTarget;
    }

    @Override
    public boolean isFinished() {
        return source.isFinished();
    }
}
