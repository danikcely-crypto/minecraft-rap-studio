package com.danikcely.mrs.core.mixer;

import java.util.List;
import java.util.Objects;

/** Deterministic offline stereo DSP for mixer insert and Master effect chains. */
public final class MixerEffectProcessor {
    private MixerEffectProcessor() {}

    public static void processStereo(float[] stereo, List<MixerEffect> effects, double sampleRate) {
        Objects.requireNonNull(stereo, "stereo");
        Objects.requireNonNull(effects, "effects");
        if ((stereo.length & 1) != 0)
            throw new IllegalArgumentException("Stereo buffers must contain complete frames.");
        if (!Double.isFinite(sampleRate) || sampleRate < 8000.0 || sampleRate > 192000.0)
            throw new IllegalArgumentException("Sample rate must be between 8000 and 192000 Hz.");
        for (MixerEffect effect : effects) {
            Objects.requireNonNull(effect, "effect");
            if (!effect.enabled() || effect.wet() == 0.0) continue;
            switch (effect.type()) {
                case EQ -> processEq(stereo, effect, sampleRate);
                case DELAY -> processDelay(stereo, effect, sampleRate);
                case REVERB -> processReverb(stereo, effect, sampleRate);
            }
        }
    }

    private static void processEq(float[] samples, MixerEffect effect, double sampleRate) {
        double a = Math.pow(10.0, effect.gainDb() / 40.0);
        double safeFrequency = Math.min(effect.frequencyHz(), sampleRate * 0.49);
        double omega = 2.0 * Math.PI * safeFrequency / sampleRate;
        double sin = Math.sin(omega);
        double cos = Math.cos(omega);
        double alpha = sin / (2.0 * 0.7071067811865476);
        double b0 = 1.0 + alpha * a;
        double b1 = -2.0 * cos;
        double b2 = 1.0 - alpha * a;
        double a0 = 1.0 + alpha / a;
        double a1 = -2.0 * cos;
        double a2 = 1.0 - alpha / a;
        b0 /= a0; b1 /= a0; b2 /= a0; a1 /= a0; a2 /= a0;

        double[] x1 = new double[2], x2 = new double[2], y1 = new double[2], y2 = new double[2];
        double wet = effect.wet();
        for (int i = 0; i < samples.length; i += 2) {
            for (int channel = 0; channel < 2; channel++) {
                double input = samples[i + channel];
                double filtered = b0 * input + b1 * x1[channel] + b2 * x2[channel]
                        - a1 * y1[channel] - a2 * y2[channel];
                x2[channel] = x1[channel]; x1[channel] = input;
                y2[channel] = y1[channel]; y1[channel] = finite(filtered);
                samples[i + channel] = finite(input * (1.0 - wet) + filtered * wet);
            }
        }
    }

    private static void processDelay(float[] samples, MixerEffect effect, double sampleRate) {
        int delayFrames = Math.max(1, (int) Math.round(effect.delayMs() * sampleRate / 1000.0));
        float[] ring = new float[Math.multiplyExact(delayFrames, 2)];
        int cursor = 0;
        double wet = effect.wet();
        double feedback = effect.feedback();
        for (int i = 0; i < samples.length; i += 2) {
            float left = samples[i], right = samples[i + 1];
            float delayedLeft = ring[cursor], delayedRight = ring[cursor + 1];
            ring[cursor] = finite(left + delayedLeft * feedback);
            ring[cursor + 1] = finite(right + delayedRight * feedback);
            samples[i] = finite(left * (1.0 - wet) + delayedLeft * wet);
            samples[i + 1] = finite(right * (1.0 - wet) + delayedRight * wet);
            cursor += 2;
            if (cursor == ring.length) cursor = 0;
        }
    }

    private static void processReverb(float[] samples, MixerEffect effect, double sampleRate) {
        int[] delayFrames = {
                Math.max(1, (int) (sampleRate * (0.0297 + effect.roomSize() * 0.011))),
                Math.max(1, (int) (sampleRate * (0.0371 + effect.roomSize() * 0.013))),
                Math.max(1, (int) (sampleRate * (0.0411 + effect.roomSize() * 0.017))),
                Math.max(1, (int) (sampleRate * (0.0437 + effect.roomSize() * 0.019)))
        };
        float[][] comb = new float[4][];
        int[] cursors = new int[4];
        for (int i = 0; i < comb.length; i++) comb[i] = new float[Math.multiplyExact(delayFrames[i], 2)];
        double feedback = 0.55 + effect.roomSize() * 0.38;
        double wet = effect.wet();
        for (int frame = 0; frame < samples.length / 2; frame++) {
            int offset = frame * 2;
            float left = samples[offset], right = samples[offset + 1];
            double wetLeft = 0.0, wetRight = 0.0;
            for (int tap = 0; tap < comb.length; tap++) {
                float[] line = comb[tap];
                int cursor = cursors[tap];
                float delayedLeft = line[cursor], delayedRight = line[cursor + 1];
                double cross = (tap % 2 == 0) ? 0.08 : -0.08;
                line[cursor] = finite((tap % 2 == 0 ? left : right) + delayedLeft * feedback);
                line[cursor + 1] = finite((tap % 2 == 0 ? right : left) + delayedRight * feedback);
                wetLeft += delayedLeft + delayedRight * cross;
                wetRight += delayedRight + delayedLeft * cross;
                cursors[tap] = cursor + 2 == line.length ? 0 : cursor + 2;
            }
            wetLeft *= 0.25;
            wetRight *= 0.25;
            samples[offset] = finite(left * (1.0 - wet) + wetLeft * wet);
            samples[offset + 1] = finite(right * (1.0 - wet) + wetRight * wet);
        }
    }

    private static float finite(double value) {
        return Double.isFinite(value) ? (float) Math.max(-8.0, Math.min(8.0, value)) : 0.0f;
    }
}
