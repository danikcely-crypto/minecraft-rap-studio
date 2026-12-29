package com.danikcely.mrs.audio;

import com.danikcely.mrs.audio.api.AudioRenderSource;
import java.util.Objects;

/**
 * Stereo-linked downward expander/gate with hysteresis and smoothed gain transitions.
 * The detector follows the louder channel so the stereo image is preserved.
 */
public final class StereoGateAudioRenderSource implements AudioRenderSource {
    private final AudioRenderSource source;
    private final int sampleRate;
    private volatile float thresholdDb = -42.0f;
    private volatile float hysteresisDb = 6.0f;
    private volatile float attackMs = 5.0f;
    private volatile float releaseMs = 120.0f;
    private volatile float floorDb = -60.0f;
    private float envelope;
    private float gain;
    private boolean open;

    public StereoGateAudioRenderSource(AudioRenderSource source, int sampleRate) {
        this.source = Objects.requireNonNull(source, "source");
        if (sampleRate < 8000 || sampleRate > 192000) {
            throw new IllegalArgumentException("Sample rate must be between 8 and 192 kHz.");
        }
        this.sampleRate = sampleRate;
        this.gain = dbToLinear(floorDb);
    }

    public void setThresholdDb(float value) {
        if (!Float.isFinite(value) || value < -80.0f || value > 0.0f) {
            throw new IllegalArgumentException("Threshold must be between -80 and 0 dB.");
        }
        thresholdDb = value;
    }

    public void setHysteresisDb(float value) {
        if (!Float.isFinite(value) || value < 0.0f || value > 24.0f) {
            throw new IllegalArgumentException("Hysteresis must be between 0 and 24 dB.");
        }
        hysteresisDb = value;
    }

    public void setAttackMs(float value) {
        if (!Float.isFinite(value) || value < 0.1f || value > 200.0f) {
            throw new IllegalArgumentException("Attack must be between 0.1 and 200 ms.");
        }
        attackMs = value;
    }

    public void setReleaseMs(float value) {
        if (!Float.isFinite(value) || value < 1.0f || value > 2000.0f) {
            throw new IllegalArgumentException("Release must be between 1 and 2000 ms.");
        }
        releaseMs = value;
    }

    public void setFloorDb(float value) {
        if (!Float.isFinite(value) || value < -80.0f || value > 0.0f) {
            throw new IllegalArgumentException("Floor must be between -80 and 0 dB.");
        }
        floorDb = value;
    }

    public float thresholdDb() { return thresholdDb; }
    public float hysteresisDb() { return hysteresisDb; }
    public float attackMs() { return attackMs; }
    public float releaseMs() { return releaseMs; }
    public float floorDb() { return floorDb; }

    @Override
    public synchronized void render(float[] output, int frameCount) {
        Objects.requireNonNull(output, "output");
        if (frameCount < 0 || (long) frameCount * 2 > output.length) {
            throw new IllegalArgumentException("Output buffer is too small for stereo frames.");
        }
        source.render(output, frameCount);

        float threshold = thresholdDb;
        float closeThreshold = threshold - hysteresisDb;
        float floor = dbToLinear(floorDb);
        float attackCoefficient = coefficient(attackMs);
        float releaseCoefficient = coefficient(releaseMs);
        for (int frame = 0; frame < frameCount; frame++) {
            int index = frame * 2;
            float left = finiteOrZero(output[index]);
            float right = finiteOrZero(output[index + 1]);
            float detector = Math.max(Math.abs(left), Math.abs(right));
            float detectorCoefficient = detector > envelope ? attackCoefficient : releaseCoefficient;
            envelope = detectorCoefficient * envelope + (1.0f - detectorCoefficient) * detector;
            float levelDb = envelope <= 1.0e-9f ? -180.0f : (float) (20.0 * Math.log10(envelope));

            if (open) {
                if (levelDb < closeThreshold) open = false;
            } else if (levelDb >= threshold) {
                open = true;
            }

            float targetGain = open ? 1.0f : floor;
            float gainCoefficient = targetGain > gain ? attackCoefficient : releaseCoefficient;
            gain = targetGain + gainCoefficient * (gain - targetGain);
            output[index] = left * gain;
            output[index + 1] = right * gain;
        }
    }

    private float coefficient(float milliseconds) {
        return (float) Math.exp(-1.0 / (sampleRate * milliseconds * 0.001));
    }

    private static float dbToLinear(float db) {
        return (float) Math.pow(10.0, db / 20.0);
    }

    private static float finiteOrZero(float value) {
        return Float.isFinite(value) ? value : 0.0f;
    }

    @Override
    public boolean isFinished() {
        return source.isFinished();
    }
}
