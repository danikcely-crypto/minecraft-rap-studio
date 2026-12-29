package com.danikcely.mrs.audio;

import com.danikcely.mrs.audio.api.AudioRenderSource;
import java.util.Objects;

/**
 * Stereo-linked peak compressor render stage.
 * Attack/release envelope and gain are updated per frame; no buffers are allocated while rendering.
 */
public final class StereoCompressorAudioRenderSource implements AudioRenderSource {
    private final AudioRenderSource source;
    private final int sampleRate;
    private volatile float thresholdDb = -18.0f;
    private volatile float ratio = 4.0f;
    private volatile float attackMs = 10.0f;
    private volatile float releaseMs = 120.0f;
    private volatile float makeupDb;
    private volatile float kneeDb = 6.0f;
    private float envelope;
    private float smoothedGain = 1.0f;

    public StereoCompressorAudioRenderSource(AudioRenderSource source, int sampleRate) {
        this.source = Objects.requireNonNull(source, "source");
        if (sampleRate < 8000 || sampleRate > 192000)
            throw new IllegalArgumentException("Sample rate must be between 8 and 192 kHz.");
        this.sampleRate = sampleRate;
    }

    public void setThresholdDb(float value) {
        if (!Float.isFinite(value) || value < -60.0f || value > 0.0f)
            throw new IllegalArgumentException("Threshold must be between -60 and 0 dB.");
        thresholdDb = value;
    }

    public void setRatio(float value) {
        if (!Float.isFinite(value) || value < 1.0f || value > 20.0f)
            throw new IllegalArgumentException("Ratio must be between 1:1 and 20:1.");
        ratio = value;
    }

    public void setAttackMs(float value) {
        if (!Float.isFinite(value) || value < 0.1f || value > 200.0f)
            throw new IllegalArgumentException("Attack must be between 0.1 and 200 ms.");
        attackMs = value;
    }

    public void setReleaseMs(float value) {
        if (!Float.isFinite(value) || value < 1.0f || value > 2000.0f)
            throw new IllegalArgumentException("Release must be between 1 and 2000 ms.");
        releaseMs = value;
    }

    public void setMakeupDb(float value) {
        if (!Float.isFinite(value) || value < -24.0f || value > 24.0f)
            throw new IllegalArgumentException("Makeup gain must be between -24 and +24 dB.");
        makeupDb = value;
    }

    public void setKneeDb(float value) {
        if (!Float.isFinite(value) || value < 0.0f || value > 24.0f)
            throw new IllegalArgumentException("Knee width must be between 0 and 24 dB.");
        kneeDb = value;
    }

    public float thresholdDb() { return thresholdDb; }
    public float ratio() { return ratio; }
    public float attackMs() { return attackMs; }
    public float releaseMs() { return releaseMs; }
    public float makeupDb() { return makeupDb; }
    public float kneeDb() { return kneeDb; }

    @Override
    public synchronized void render(float[] output, int frameCount) {
        Objects.requireNonNull(output, "output");
        if (frameCount < 0 || (long) frameCount * 2 > output.length)
            throw new IllegalArgumentException("Output buffer is too small for stereo frames.");
        source.render(output, frameCount);

        float threshold = thresholdDb;
        float currentRatio = ratio;
        float knee = kneeDb;
        float makeup = (float) Math.pow(10.0, makeupDb / 20.0);
        float attackCoefficient = coefficient(attackMs);
        float releaseCoefficient = coefficient(releaseMs);
        for (int frame = 0; frame < frameCount; frame++) {
            int index = frame * 2;
            float left = finiteOrZero(output[index]);
            float right = finiteOrZero(output[index + 1]);
            float detector = Math.max(Math.abs(left), Math.abs(right));
            float coefficient = detector > envelope ? attackCoefficient : releaseCoefficient;
            envelope = coefficient * envelope + (1.0f - coefficient) * detector;

            float levelDb = envelope <= 1.0e-9f ? -180.0f : (float) (20.0 * Math.log10(envelope));
            float over = levelDb - threshold;
            float reductionDb = 0.0f;
            if (knee > 0.0f && over > -knee * 0.5f && over < knee * 0.5f) {
                float x = over + knee * 0.5f;
                reductionDb = (1.0f / currentRatio - 1.0f) * x * x / (2.0f * knee);
            } else if (over >= knee * 0.5f || (knee == 0.0f && over > 0.0f)) {
                reductionDb = (1.0f / currentRatio - 1.0f) * over;
            }
            float targetGain = (float) Math.pow(10.0, reductionDb / 20.0) * makeup;
            // Smooth gain changes to reduce zipper noise from envelope movement.
            smoothedGain += (targetGain - smoothedGain) * 0.2f;
            output[index] = left * smoothedGain;
            output[index + 1] = right * smoothedGain;
        }
    }

    private float coefficient(float milliseconds) {
        return (float) Math.exp(-1.0 / (sampleRate * milliseconds * 0.001));
    }

    private static float finiteOrZero(float value) {
        return Float.isFinite(value) ? value : 0.0f;
    }

    @Override
    public boolean isFinished() {
        return source.isFinished();
    }
}
