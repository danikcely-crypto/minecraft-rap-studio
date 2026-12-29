package com.danikcely.mrs.audio;

import com.danikcely.mrs.audio.api.AudioRenderSource;
import java.util.Objects;

/** Stereo RBJ biquad EQ stage using transposed direct-form II state. */
public final class StereoBiquadAudioRenderSource implements AudioRenderSource {
    public enum Type { LOW_PASS, HIGH_PASS, PEAKING, NOTCH }

    private final AudioRenderSource source;
    private final int sampleRate;
    private volatile Type type = Type.LOW_PASS;
    private volatile float frequencyHz;
    private volatile float q = 0.7071f;
    private volatile float gainDb;
    private volatile Coefficients coefficients;
    private float leftZ1, leftZ2, rightZ1, rightZ2;

    public StereoBiquadAudioRenderSource(AudioRenderSource source, int sampleRate) {
        this.source = Objects.requireNonNull(source, "source");
        if (sampleRate < 8000 || sampleRate > 192000) {
            throw new IllegalArgumentException("Sample rate must be between 8 and 192 kHz.");
        }
        this.sampleRate = sampleRate;
        this.frequencyHz = Math.min(1000.0f, sampleRate * 0.45f);
        this.coefficients = calculate(type, frequencyHz, q, gainDb);
    }

    public synchronized void setType(Type value) {
        if (value == null) throw new IllegalArgumentException("Filter type cannot be null.");
        type = value;
        recalculate();
    }

    public synchronized void setFrequencyHz(float value) {
        if (!Float.isFinite(value) || value < 20.0f || value > sampleRate * 0.49f) {
            throw new IllegalArgumentException("Frequency must be between 20 Hz and 49% of sample rate.");
        }
        frequencyHz = value;
        recalculate();
    }

    public synchronized void setQ(float value) {
        if (!Float.isFinite(value) || value < 0.1f || value > 18.0f) {
            throw new IllegalArgumentException("Q must be between 0.1 and 18.");
        }
        q = value;
        recalculate();
    }

    public synchronized void setGainDb(float value) {
        if (!Float.isFinite(value) || value < -24.0f || value > 24.0f) {
            throw new IllegalArgumentException("Gain must be between -24 and 24 dB.");
        }
        gainDb = value;
        recalculate();
    }

    public Type type() { return type; }
    public float frequencyHz() { return frequencyHz; }
    public float q() { return q; }
    public float gainDb() { return gainDb; }

    @Override
    public void render(float[] output, int frameCount) {
        Objects.requireNonNull(output, "output");
        if (frameCount < 0 || (long) frameCount * 2 > output.length) {
            throw new IllegalArgumentException("Output buffer is too small for stereo frames.");
        }
        source.render(output, frameCount);
        Coefficients c = coefficients;
        float z1L = leftZ1, z2L = leftZ2, z1R = rightZ1, z2R = rightZ2;
        for (int frame = 0; frame < frameCount; frame++) {
            int index = frame * 2;
            float inL = finiteOrZero(output[index]);
            float inR = finiteOrZero(output[index + 1]);

            float outL = c.b0 * inL + z1L;
            z1L = c.b1 * inL - c.a1 * outL + z2L;
            z2L = c.b2 * inL - c.a2 * outL;

            float outR = c.b0 * inR + z1R;
            z1R = c.b1 * inR - c.a1 * outR + z2R;
            z2R = c.b2 * inR - c.a2 * outR;

            output[index] = finiteOrZero(outL);
            output[index + 1] = finiteOrZero(outR);
        }
        leftZ1 = z1L; leftZ2 = z2L;
        rightZ1 = z1R; rightZ2 = z2R;
    }

    private synchronized void recalculate() {
        coefficients = calculate(type, frequencyHz, q, gainDb);
    }

    private Coefficients calculate(Type filterType, float frequency, float resonance, float gain) {
        double omega = 2.0 * Math.PI * frequency / sampleRate;
        double cosine = Math.cos(omega);
        double sine = Math.sin(omega);
        double alpha = sine / (2.0 * resonance);
        double b0, b1, b2, a0, a1, a2;
        switch (filterType) {
            case LOW_PASS -> {
                b0 = (1.0 - cosine) * 0.5; b1 = 1.0 - cosine; b2 = b0;
                a0 = 1.0 + alpha; a1 = -2.0 * cosine; a2 = 1.0 - alpha;
            }
            case HIGH_PASS -> {
                b0 = (1.0 + cosine) * 0.5; b1 = -(1.0 + cosine); b2 = b0;
                a0 = 1.0 + alpha; a1 = -2.0 * cosine; a2 = 1.0 - alpha;
            }
            case NOTCH -> {
                b0 = 1.0; b1 = -2.0 * cosine; b2 = 1.0;
                a0 = 1.0 + alpha; a1 = -2.0 * cosine; a2 = 1.0 - alpha;
            }
            case PEAKING -> {
                double amplitude = Math.pow(10.0, gain / 40.0);
                b0 = 1.0 + alpha * amplitude; b1 = -2.0 * cosine;
                b2 = 1.0 - alpha * amplitude;
                a0 = 1.0 + alpha / amplitude; a1 = -2.0 * cosine;
                a2 = 1.0 - alpha / amplitude;
            }
            default -> throw new IllegalStateException("Unsupported filter type.");
        }
        return new Coefficients((float) (b0 / a0), (float) (b1 / a0),
                (float) (b2 / a0), (float) (a1 / a0), (float) (a2 / a0));
    }

    private static float finiteOrZero(float value) {
        return Float.isFinite(value) ? value : 0.0f;
    }

    @Override public boolean isFinished() { return source.isFinished(); }

    private record Coefficients(float b0, float b1, float b2, float a1, float a2) {}
}
