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
                case LOW_SHELF -> processShelf(stereo, effect, sampleRate, false);
                case HIGH_SHELF -> processShelf(stereo, effect, sampleRate, true);
                case HIGH_PASS -> processHighPass(stereo, effect, sampleRate);
                case DELAY -> processDelay(stereo, effect, sampleRate);
                case REVERB -> processReverb(stereo, effect, sampleRate);
                case CHORUS -> processChorus(stereo, effect, sampleRate);
                case TREMOLO -> processTremolo(stereo, effect, sampleRate);
                case STEREO_WIDTH -> processStereoWidth(stereo, effect);
                case AUTO_PAN -> processAutoPan(stereo, effect, sampleRate);
                case LIMITER -> processLimiter(stereo, effect, sampleRate);
                case DC_BLOCKER -> processDcBlocker(stereo, effect, sampleRate);
                case COMPRESSOR -> processCompressor(stereo, effect, sampleRate);
                case GATE -> processGate(stereo, effect, sampleRate);
                case SATURATION -> processSaturation(stereo, effect);
                case BIT_CRUSHER -> processBitCrusher(stereo, effect);
                case DE_ESSER -> processDeEsser(stereo, effect, sampleRate);
            }
        }
    }

    /** Two-pole Butterworth high-pass with wet/dry blend and independent channel state. */
    private static void processHighPass(float[] samples, MixerEffect effect, double sampleRate) {
        double cutoff = Math.min(effect.frequencyHz(), sampleRate * 0.45);
        double omega = 2.0 * Math.PI * cutoff / sampleRate;
        double cosine = Math.cos(omega);
        double sine = Math.sin(omega);
        double alpha = sine / (2.0 * (1.0 / Math.sqrt(2.0)));
        double b0 = (1.0 + cosine) * 0.5;
        double b1 = -(1.0 + cosine);
        double b2 = b0;
        double a0 = 1.0 + alpha;
        double a1 = -2.0 * cosine;
        double a2 = 1.0 - alpha;
        b0 /= a0; b1 /= a0; b2 /= a0; a1 /= a0; a2 /= a0;

        double[] x1 = new double[2], x2 = new double[2], y1 = new double[2], y2 = new double[2];
        double wet = effect.wet();
        for (int i = 0; i < samples.length; i += 2) {
            for (int channel = 0; channel < 2; channel++) {
                double input = Double.isFinite(samples[i + channel]) ? samples[i + channel] : 0.0;
                double filtered = b0 * input + b1 * x1[channel] + b2 * x2[channel]
                        - a1 * y1[channel] - a2 * y2[channel];
                x2[channel] = x1[channel]; x1[channel] = input;
                y2[channel] = y1[channel]; y1[channel] = finite(filtered);
                samples[i + channel] = finite(input * (1.0 - wet) + filtered * wet);
            }
        }
    }

    /**
     * RBJ low/high shelf biquad. Slope is constrained to 0.25..1.0 so the
     * coefficient square-root remains real for the complete +/-24 dB range.
     */
    private static void processShelf(float[] samples, MixerEffect effect, double sampleRate, boolean highShelf) {
        double a = Math.pow(10.0, effect.gainDb() / 40.0);
        double cutoff = Math.min(effect.frequencyHz(), sampleRate * 0.49);
        double omega = 2.0 * Math.PI * cutoff / sampleRate;
        double sin = Math.sin(omega);
        double cos = Math.cos(omega);
        double slope = effect.shelfSlope();
        double alpha = sin * 0.5 * Math.sqrt((a + 1.0 / a) * (1.0 / slope - 1.0) + 2.0);
        double beta = 2.0 * Math.sqrt(a) * alpha;

        double b0, b1, b2, a0, a1, a2;
        if (highShelf) {
            b0 = a * ((a + 1.0) + (a - 1.0) * cos + beta);
            b1 = -2.0 * a * ((a - 1.0) + (a + 1.0) * cos);
            b2 = a * ((a + 1.0) + (a - 1.0) * cos - beta);
            a0 = (a + 1.0) - (a - 1.0) * cos + beta;
            a1 = 2.0 * ((a - 1.0) - (a + 1.0) * cos);
            a2 = (a + 1.0) - (a - 1.0) * cos - beta;
        } else {
            b0 = a * ((a + 1.0) - (a - 1.0) * cos + beta);
            b1 = 2.0 * a * ((a - 1.0) - (a + 1.0) * cos);
            b2 = a * ((a + 1.0) - (a - 1.0) * cos - beta);
            a0 = (a + 1.0) + (a - 1.0) * cos + beta;
            a1 = -2.0 * ((a - 1.0) + (a + 1.0) * cos);
            a2 = (a + 1.0) + (a - 1.0) * cos - beta;
        }
        b0 /= a0; b1 /= a0; b2 /= a0; a1 /= a0; a2 /= a0;

        double[] x1 = new double[2], x2 = new double[2], y1 = new double[2], y2 = new double[2];
        double wet = effect.wet(), dry = 1.0 - wet;
        for (int i = 0; i < samples.length; i += 2) {
            for (int channel = 0; channel < 2; channel++) {
                double input = Double.isFinite(samples[i + channel]) ? samples[i + channel] : 0.0;
                double filtered = b0 * input + b1 * x1[channel] + b2 * x2[channel]
                        - a1 * y1[channel] - a2 * y2[channel];
                x2[channel] = x1[channel]; x1[channel] = input;
                y2[channel] = y1[channel]; y1[channel] = finite(filtered);
                samples[i + channel] = finite(input * dry + filtered * wet);
            }
        }
    }

    private static void processEq(float[] samples, MixerEffect effect, double sampleRate) {
        double a = Math.pow(10.0, effect.gainDb() / 40.0);
        double safeFrequency = Math.min(effect.frequencyHz(), sampleRate * 0.49);
        double omega = 2.0 * Math.PI * safeFrequency / sampleRate;
        double sin = Math.sin(omega);
        double cos = Math.cos(omega);
        double alpha = sin / (2.0 * effect.eqQ());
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

    private static void processTremolo(float[] samples, MixerEffect effect, double sampleRate) {
        double rate = effect.frequencyHz(), depth = effect.roomSize(), wet = effect.wet();
        for (int frame = 0; frame < samples.length / 2; frame++) {
            double phase = 2.0 * Math.PI * rate * frame / sampleRate;
            double leftGain = 1.0 - depth * 0.5 * (1.0 - Math.sin(phase));
            double rightGain = 1.0 - depth * 0.5 * (1.0 - Math.sin(phase + Math.PI * 0.5));
            int offset = frame * 2;
            samples[offset] = finite(samples[offset] * (1.0 - wet + wet * leftGain));
            samples[offset + 1] = finite(samples[offset + 1] * (1.0 - wet + wet * rightGain));
        }
    }

    private static void processAutoPan(float[] samples, MixerEffect effect, double sampleRate) {
        double rate = effect.frequencyHz(), depth = effect.roomSize(), wet = effect.wet();
        for (int frame = 0; frame < samples.length / 2; frame++) {
            double pan = Math.sin(2.0 * Math.PI * rate * frame / sampleRate) * depth;
            double angle = (pan + 1.0) * Math.PI * 0.25;
            double processedLeft = Math.cos(angle) * Math.sqrt(2.0);
            double processedRight = Math.sin(angle) * Math.sqrt(2.0);
            int offset = frame * 2;
            samples[offset] = finite(samples[offset] * (1.0 - wet + wet * processedLeft));
            samples[offset + 1] = finite(samples[offset + 1] * (1.0 - wet + wet * processedRight));
        }
    }

    /** Soft-clipping saturator with optional asymmetric harmonics and output trim. */
    private static void processSaturation(float[] samples, MixerEffect effect) {
        double driveSetting = effect.saturationDriveDb();
        double drive = Math.pow(10.0, driveSetting / 20.0);
        double trim = Math.pow(10.0, effect.saturationOutputDb() / 20.0);
        double wet = effect.wet(), dry = 1.0 - wet;
        double bias = effect.saturationBias();
        double normalization = Math.tanh(drive);
        if (normalization < 1.0e-6) normalization = 1.0;
        boolean transparentShaper = driveSetting == 0.0 && bias == 0.0;
        double biasDc = Math.tanh(bias) / normalization;
        for (int i = 0; i < samples.length; i++) {
            double input = Double.isFinite(samples[i]) ? samples[i] : 0.0;
            double saturated = transparentShaper ? input
                    : Math.tanh(input * drive + bias) / normalization - biasDc;
            samples[i] = finite((input * dry + saturated * wet) * trim);
        }
    }

    /** Quantized, stereo sample-and-hold bit crushing; frame phase is deterministic per rendered buffer. */
    private static void processBitCrusher(float[] samples, MixerEffect effect) {
        int depth = effect.bitCrusherBitDepth();
        int factor = effect.bitCrusherDownsampleFactor();
        double levels = Math.pow(2.0, depth - 1) - 1.0;
        double gain = Math.pow(10.0, effect.gainDb() / 20.0);
        double wet = effect.wet(), dry = 1.0 - wet;
        double heldLeft = 0.0, heldRight = 0.0;
        for (int frame = 0; frame < samples.length / 2; frame++) {
            int offset = frame * 2;
            double left = Double.isFinite(samples[offset]) ? samples[offset] : 0.0;
            double right = Double.isFinite(samples[offset + 1]) ? samples[offset + 1] : 0.0;
            if (frame % factor == 0) {
                heldLeft = quantize(left, levels);
                heldRight = quantize(right, levels);
            }
            samples[offset] = finite((left * dry + heldLeft * wet) * gain);
            samples[offset + 1] = finite((right * dry + heldRight * wet) * gain);
        }
    }

    private static double quantize(double sample, double levels) {
        double clamped = Math.max(-1.0, Math.min(1.0, sample));
        return Math.rint(clamped * levels) / levels;
    }

    /** Stereo-linked expander/gate with hysteresis and smoothed gain transitions. */
    private static void processGate(float[] samples, MixerEffect effect, double sampleRate) {
        double threshold = Math.pow(10.0, effect.gateThresholdDb() / 20.0);
        double closeThreshold = threshold * Math.pow(10.0, -effect.gateHysteresisDb() / 20.0);
        double floor = Math.pow(10.0, -60.0 / 20.0);
        double attack = Math.exp(-1.0 / (sampleRate * effect.gateAttackMs() * 0.001));
        double release = Math.exp(-1.0 / (sampleRate * effect.gateReleaseMs() * 0.001));
        double envelope = 0.0, gain = floor;
        boolean open = false;
        double wet = effect.wet();
        for (int i = 0; i < samples.length; i += 2) {
            double left = Double.isFinite(samples[i]) ? samples[i] : 0.0;
            double right = Double.isFinite(samples[i + 1]) ? samples[i + 1] : 0.0;
            double detector = Math.max(Math.abs(left), Math.abs(right));
            double detectorCoefficient = detector > envelope ? attack : release;
            envelope = detectorCoefficient * envelope + (1.0 - detectorCoefficient) * detector;
            if (open) {
                if (envelope < closeThreshold) open = false;
            } else if (envelope >= threshold) {
                open = true;
            }
            double targetGain = open ? 1.0 : floor;
            double gainCoefficient = targetGain > gain ? attack : release;
            gain = targetGain + gainCoefficient * (gain - targetGain);
            samples[i] = finite(left * (1.0 - wet) + left * gain * wet);
            samples[i + 1] = finite(right * (1.0 - wet) + right * gain * wet);
        }
    }

    /** Stereo-linked feed-forward compressor; attack is immediate and release is smoothed. */
    private static void processCompressor(float[] samples, MixerEffect effect, double sampleRate) {
        double threshold = Math.pow(10.0, effect.gainDb() / 20.0);
        double ratio = 1.0 + effect.feedback() * 19.0;
        double attack = Math.exp(-1.0 / (sampleRate * effect.compressorAttackMs() * 0.001));
        double release = Math.exp(-1.0 / (sampleRate * effect.delayMs() * 0.001));
        double envelope = 0.0, gain = 1.0, wet = effect.wet();
        for (int i = 0; i < samples.length; i += 2) {
            double left = Double.isFinite(samples[i]) ? samples[i] : 0.0;
            double right = Double.isFinite(samples[i + 1]) ? samples[i + 1] : 0.0;
            double peak = Math.max(Math.abs(left), Math.abs(right));
            double envelopeCoefficient = peak >= envelope ? attack : release;
            envelope = envelopeCoefficient * envelope + (1.0 - envelopeCoefficient) * peak;
            double target = envelope > threshold
                    ? Math.pow(threshold / Math.max(envelope, 1.0e-12), 1.0 - 1.0 / ratio) : 1.0;
            double gainCoefficient = target < gain ? attack : release;
            gain = target + (gain - target) * gainCoefficient;
            samples[i] = finite(left * (1.0 - wet + wet * gain));
            samples[i + 1] = finite(right * (1.0 - wet + wet * gain));
        }
    }

    /** One-pole DC blocker with independent channel state. */
    private static void processDcBlocker(float[] samples, MixerEffect effect, double sampleRate) {
        double cutoff = Math.min(effect.frequencyHz(), sampleRate * 0.45);
        double pole = Math.exp(-2.0 * Math.PI * cutoff / sampleRate);
        double wet = effect.wet();
        double previousInputLeft = 0.0, previousInputRight = 0.0;
        double previousOutputLeft = 0.0, previousOutputRight = 0.0;
        for (int i = 0; i < samples.length; i += 2) {
            double inputLeft = Double.isFinite(samples[i]) ? samples[i] : 0.0;
            double inputRight = Double.isFinite(samples[i + 1]) ? samples[i + 1] : 0.0;
            double filteredLeft = inputLeft - previousInputLeft + pole * previousOutputLeft;
            double filteredRight = inputRight - previousInputRight + pole * previousOutputRight;
            previousInputLeft = inputLeft; previousInputRight = inputRight;
            previousOutputLeft = finite(filteredLeft); previousOutputRight = finite(filteredRight);
            samples[i] = finite(inputLeft * (1.0 - wet) + filteredLeft * wet);
            samples[i + 1] = finite(inputRight * (1.0 - wet) + filteredRight * wet);
        }
    }

    /** Stereo-linked sample-peak limiter with immediate attack and smoothed release. */
    /**
     * Stereo-linked 4x-interpolated true-peak limiter. The offline renderer can
     * inspect a short future window, so gain reduction starts before a reconstructed
     * inter-sample peak reaches the output.
     */
    private static void processLimiter(float[] samples, MixerEffect effect, double sampleRate) {
        int frames = samples.length / 2;
        if (frames == 0) return;

        double ceiling = Math.pow(10.0, effect.gainDb() / 20.0);
        double release = Math.exp(-1.0 / (sampleRate * effect.delayMs() * 0.001));
        double wet = effect.wet();
        double[] truePeaks = new double[frames];
        for (int frame = 0; frame < frames; frame++)
            truePeaks[frame] = interpolatedStereoPeak(samples, frame);

        int lookaheadFrames = Math.max(1, (int) Math.ceil(sampleRate * effect.limiterLookAheadMs() * 0.001));
        int[] peakDeque = new int[frames];
        int dequeHead = 0, dequeTail = 0, nextFrameToAdd = 0;
        double gain = 1.0;

        for (int frame = 0; frame < frames; frame++) {
            int windowEnd = Math.min(frames - 1, frame + lookaheadFrames);
            while (nextFrameToAdd <= windowEnd) {
                while (dequeTail > dequeHead
                        && truePeaks[peakDeque[dequeTail - 1]] <= truePeaks[nextFrameToAdd]) {
                    dequeTail--;
                }
                peakDeque[dequeTail++] = nextFrameToAdd++;
            }
            while (dequeHead < dequeTail && peakDeque[dequeHead] < frame) dequeHead++;

            double peak = truePeaks[peakDeque[dequeHead]];
            double target = peak > ceiling ? ceiling / peak : 1.0;
            gain = target < gain ? target : 1.0 - (1.0 - gain) * release;

            int offset = frame * 2;
            double left = Double.isFinite(samples[offset]) ? samples[offset] : 0.0;
            double right = Double.isFinite(samples[offset + 1]) ? samples[offset + 1] : 0.0;
            samples[offset] = finite(left * (1.0 - wet) + left * gain * wet);
            samples[offset + 1] = finite(right * (1.0 - wet) + right * gain * wet);
        }

        // Compensate for small interpolation errors introduced by the moving gain envelope.
        // This is normally a tiny correction; it guarantees the fully processed buffer stays
        // beneath the requested ceiling when measured with the same 4x reconstruction model.
        double renderedPeak = renderedTruePeak(samples);
        if (renderedPeak > ceiling) {
            double safety = ceiling / renderedPeak;
            for (int i = 0; i < samples.length; i++) samples[i] = finite(samples[i] * safety);
        }
    }

    /** Catmull-Rom reconstruction sampled at 4x (three interior phases per frame interval). */
    private static double interpolatedStereoPeak(float[] samples, int frame) {
        int frames = samples.length / 2;
        double peak = 0.0;
        for (int channel = 0; channel < 2; channel++) {
            double p0 = sampleAt(samples, frame - 1, channel, frames);
            double p1 = sampleAt(samples, frame, channel, frames);
            double p2 = sampleAt(samples, frame + 1, channel, frames);
            double p3 = sampleAt(samples, frame + 2, channel, frames);
            peak = Math.max(peak, Math.max(Math.abs(p1), Math.abs(p2)));
            for (int phase = 1; phase < 4; phase++) {
                double t = phase * 0.25;
                double t2 = t * t, t3 = t2 * t;
                double value = 0.5 * (2.0 * p1 + (-p0 + p2) * t
                        + (2.0 * p0 - 5.0 * p1 + 4.0 * p2 - p3) * t2
                        + (-p0 + 3.0 * p1 - 3.0 * p2 + p3) * t3);
                peak = Math.max(peak, Math.abs(value));
            }
        }
        return peak;
    }

    private static double sampleAt(float[] samples, int frame, int channel, int frameCount) {
        int safeFrame = Math.max(0, Math.min(frameCount - 1, frame));
        float value = samples[safeFrame * 2 + channel];
        return Float.isFinite(value) ? value : 0.0;
    }

    private static double renderedTruePeak(float[] samples) {
        double peak = 0.0;
        for (int frame = 0; frame < samples.length / 2; frame++)
            peak = Math.max(peak, interpolatedStereoPeak(samples, frame));
        return peak;
    }

    private static void processStereoWidth(float[] samples, MixerEffect effect) {
        double width = effect.roomSize() * 2.0, wet = effect.wet();
        for (int i = 0; i < samples.length; i += 2) {
            double left = samples[i], right = samples[i + 1];
            double mid = (left + right) * 0.5;
            double side = (left - right) * 0.5 * width;
            samples[i] = finite(left * (1.0 - wet) + (mid + side) * wet);
            samples[i + 1] = finite(right * (1.0 - wet) + (mid - side) * wet);
        }
    }

    private static void processChorus(float[] samples, MixerEffect effect, double sampleRate) {
        int frames = samples.length / 2;
        if (frames == 0) return;
        int capacity = Math.max(2, (int) Math.ceil(sampleRate * 0.032));
        float[] leftDelay = new float[capacity], rightDelay = new float[capacity];
        double rate = effect.frequencyHz(), depth = effect.roomSize(), wet = effect.wet();
        int cursor = 0;
        for (int frame = 0; frame < frames; frame++) {
            int offset = frame * 2;
            float inputLeft = samples[offset], inputRight = samples[offset + 1];
            double phase = 2.0 * Math.PI * rate * frame / sampleRate;
            double leftFrames = Math.max(1.0, (12.0 + 8.0 * depth * Math.sin(phase)) * sampleRate / 1000.0);
            double rightFrames = Math.max(1.0, (12.0 + 8.0 * depth * Math.sin(phase + Math.PI * 0.5)) * sampleRate / 1000.0);
            float delayedLeft = interpolate(leftDelay, cursor, leftFrames);
            float delayedRight = interpolate(rightDelay, cursor, rightFrames);
            leftDelay[cursor] = inputLeft;
            rightDelay[cursor] = inputRight;
            samples[offset] = finite(inputLeft * (1.0 - wet) + delayedLeft * wet);
            samples[offset + 1] = finite(inputRight * (1.0 - wet) + delayedRight * wet);
            if (++cursor == capacity) cursor = 0;
        }
    }

    private static float interpolate(float[] delay, int writeIndex, double delayFrames) {
        double read = writeIndex - delayFrames;
        while (read < 0.0) read += delay.length;
        int first = (int) read, second = first + 1 == delay.length ? 0 : first + 1;
        double fraction = read - first;
        return (float) (delay[first] * (1.0 - fraction) + delay[second] * fraction);
    }

    /**
     * Stereo-linked split-band de-esser. Two cascaded low-pass poles isolate the sibilant band;
     * only that band is attenuated, leaving the vocal body and stereo balance intact.
     */
    private static void processDeEsser(float[] samples, MixerEffect effect, double sampleRate) {
        double cutoff = Math.min(effect.frequencyHz(), sampleRate * 0.4);
        double lowPassAlpha = 1.0 - Math.exp(-2.0 * Math.PI * cutoff / sampleRate);
        double threshold = Math.pow(10.0, effect.deEsserThresholdDb() / 20.0);
        double release = Math.exp(-1.0 / (sampleRate * effect.deEsserReleaseMs() * 0.001));
        double envelopeAttack = Math.exp(-1.0 / (sampleRate * 0.0005));
        double gainAttack = Math.exp(-1.0 / (sampleRate * 0.001));
        double maximumReduction = effect.deEsserReductionDb();
        double wet = effect.wet(), dry = 1.0 - wet;
        double low1Left = 0.0, low2Left = 0.0;
        double low1Right = 0.0, low2Right = 0.0;
        double envelope = 0.0, gain = 1.0;

        for (int i = 0; i < samples.length; i += 2) {
            double left = Double.isFinite(samples[i]) ? samples[i] : 0.0;
            double right = Double.isFinite(samples[i + 1]) ? samples[i + 1] : 0.0;

            low1Left += lowPassAlpha * (left - low1Left);
            low2Left += lowPassAlpha * (low1Left - low2Left);
            low1Right += lowPassAlpha * (right - low1Right);
            low2Right += lowPassAlpha * (low1Right - low2Right);
            double highLeft = left - low2Left;
            double highRight = right - low2Right;

            double detector = Math.max(Math.abs(highLeft), Math.abs(highRight));
            double envelopeCoefficient = detector > envelope ? envelopeAttack : release;
            envelope = envelopeCoefficient * envelope + (1.0 - envelopeCoefficient) * detector;
            double levelDb = envelope <= 1.0e-9 ? -180.0 : 20.0 * Math.log10(envelope);
            double aboveThreshold = levelDb - effect.deEsserThresholdDb();
            double reductionDb = maximumReduction * Math.max(0.0, Math.min(1.0, aboveThreshold / 12.0));
            double targetGain = Math.pow(10.0, -reductionDb / 20.0);
            double gainCoefficient = targetGain < gain ? gainAttack : release;
            gain = targetGain + gainCoefficient * (gain - targetGain);

            double processedLeft = low2Left + highLeft * gain;
            double processedRight = low2Right + highRight * gain;
            samples[i] = finite(left * dry + processedLeft * wet);
            samples[i + 1] = finite(right * dry + processedRight * wet);
        }
    }

    private static float finite(double value) {
        return Double.isFinite(value) ? (float) Math.max(-8.0, Math.min(8.0, value)) : 0.0f;
    }
}
