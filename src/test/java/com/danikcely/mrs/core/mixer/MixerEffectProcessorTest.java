package com.danikcely.mrs.core.mixer;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MixerEffectProcessorTest {
    @Test void delayCreatesAnEchoAtConfiguredTime() {
        float[] audio = new float[162 * 2];
        audio[0] = 1.0f;
        MixerEffect delay = MixerEffect.delay(10.0, 0.5, 1.0);
        MixerEffectProcessor.processStereo(audio, List.of(delay), 8000.0);

        assertEquals(0.0f, audio[0], 0.0001f, "100% wet removes the dry impulse");
        assertEquals(1.0f, audio[80 * 2], 0.0001f, "10 ms at 8 kHz is 80 frames");
        assertEquals(0.5f, audio[160 * 2], 0.0001f, "Feedback produces a second echo");
    }

    @Test void disabledEffectLeavesAudioUnchanged() {
        float[] audio = {0.25f, -0.5f, 0.75f, -1.0f};
        float[] expected = audio.clone();
        MixerEffect disabled = MixerEffect.delay(120.0, 0.5, 1.0).withEnabled(false);
        MixerEffectProcessor.processStereo(audio, List.of(disabled), 44100.0);
        assertArrayEquals(expected, audio);
    }

    @Test void reverbProducesAReverberantTail() {
        float[] audio = new float[600 * 2];
        audio[0] = 1.0f;
        MixerEffectProcessor.processStereo(audio, List.of(MixerEffect.reverb(0.5, 1.0)), 8000.0);
        assertTrue(Arrays.stream(toDoubles(audio, 1)).anyMatch(value -> Math.abs(value) > 0.0001),
                "Reverb should create delayed energy after the dry impulse");
    }

    @Test void eqBoostsEnergyNearItsCenterFrequency() {
        int frames = 44100;
        float[] audio = new float[frames * 2];
        for (int frame = 0; frame < frames; frame++) {
            float sample = (float) Math.sin(2.0 * Math.PI * 1000.0 * frame / 44100.0);
            audio[frame * 2] = sample;
            audio[frame * 2 + 1] = sample;
        }
        double before = energy(audio, 1000, frames - 1000);
        MixerEffectProcessor.processStereo(audio, List.of(MixerEffect.eq(1000.0, 6.0, 1.0)), 44100.0);
        double after = energy(audio, 1000, frames - 1000);
        assertTrue(after > before * 1.5, "A +6 dB peaking EQ should boost a centered sine wave");
    }

    @Test void parametricEqQSettingsRoundTripAndValidateTheirOwnRange() {
        MixerEffect legacy = MixerEffect.eq(1200.0, 3.0, 0.8);
        assertEquals(0.7071067811865476, legacy.eqQ(), 0.000001,
                "The original EQ factory keeps its Butterworth-style default Q");

        MixerEffect effect = MixerEffect.eq(2400.0, -4.0, 1.35, 0.7);
        assertEquals(1.35, effect.eqQ(), 0.000001);
        MixerEffect changed = effect.withEqQ(0.5);
        assertEquals(0.5, changed.eqQ(), 0.000001);
        assertEquals(effect.id(), changed.id(), "Editing Q must preserve effect identity");
        assertThrows(IllegalArgumentException.class, () -> MixerEffect.eq(1000.0, 0.0, 0.2, 1.0));
        assertThrows(IllegalArgumentException.class, () -> MixerEffect.eq(1000.0, 0.0, 2.1, 1.0));
        assertThrows(IllegalArgumentException.class, () -> effect.withEqQ(Double.NaN));
    }

    @Test void parametricEqQControlsTheWidthOfTheBoostedBand() {
        int sampleRate = 44100;
        int frames = sampleRate;
        float[] broad = new float[frames * 2];
        float[] narrow = new float[frames * 2];
        for (int frame = 0; frame < frames; frame++) {
            float sample = (float) Math.sin(2.0 * Math.PI * 1800.0 * frame / sampleRate);
            broad[frame * 2] = broad[frame * 2 + 1] = sample;
            narrow[frame * 2] = narrow[frame * 2 + 1] = sample;
        }

        MixerEffectProcessor.processStereo(broad, List.of(MixerEffect.eq(1000.0, 12.0, 0.25, 1.0)), sampleRate);
        MixerEffectProcessor.processStereo(narrow, List.of(MixerEffect.eq(1000.0, 12.0, 2.0, 1.0)), sampleRate);

        double broadEnergy = energy(broad, frames / 4, frames);
        double narrowEnergy = energy(narrow, frames / 4, frames);
        assertTrue(broadEnergy > narrowEnergy * 1.5,
                "A low-Q EQ should affect a wider range around its center frequency");
    }

    @Test void effectParametersAreValidatedAndWetAmountCanBeEdited() {
        assertThrows(IllegalArgumentException.class, () -> MixerEffect.delay(0.0, 0.2, 0.5));
        assertThrows(IllegalArgumentException.class, () -> MixerEffect.reverb(1.2, 0.5));
        assertThrows(IllegalArgumentException.class, () -> MixerEffect.tremolo(0.01, 0.5, 0.5));
        assertThrows(IllegalArgumentException.class, () -> MixerEffect.chorus(21.0, 0.5, 0.5));
        MixerEffect effect = MixerEffect.eq(1200.0, 3.0, 0.25);
        assertEquals(0.75, effect.withWet(0.75).wet());
        assertEquals(effect.id(), effect.withEnabled(false).id());
        assertFalse(effect.withEnabled(false).enabled());
    }

    @Test void effectParametersCanBeChangedWithoutReplacingTheirIdentity() {
        MixerEffect original = MixerEffect.delay(180.0, 0.25, 0.4);
        MixerEffect changed = original.withDelayMs(320.0).withFeedback(0.55).withWet(0.7);
        assertEquals(original.id(), changed.id());
        assertEquals(MixerEffect.Type.DELAY, changed.type());
        assertEquals(320.0, changed.delayMs());
        assertEquals(0.55, changed.feedback());
        assertEquals(0.7, changed.wet());
        assertThrows(IllegalArgumentException.class, () -> original.withFeedback(1.0));
        assertThrows(IllegalArgumentException.class, () -> MixerEffect.tremolo(4.0, 0.5, 0.5)
                .withFrequencyHz(20.1));
    }
    @Test void rejectsInvalidSampleRateAndOddStereoBuffers() {
        assertThrows(IllegalArgumentException.class,
                () -> MixerEffectProcessor.processStereo(new float[]{0.0f}, List.of(), 44100.0));
        assertThrows(IllegalArgumentException.class,
                () -> MixerEffectProcessor.processStereo(new float[2], List.of(), 1000.0));
    }


    @Test void compressorReducesStereoPeaksAndPreservesChannelBalance() {
        float[] audio = new float[44100 * 2];
        Arrays.fill(audio, 0.8f);
        MixerEffectProcessor.processStereo(audio, List.of(MixerEffect.compressor(-12.0, 4.0, 100.0, 1.0)), 44100.0);
        assertTrue(Math.abs(audio[audio.length - 2]) < 0.5f, "A signal above threshold should be compressed");
        assertEquals(audio[audio.length - 2], audio[audio.length - 1], 0.000001f,
                "Stereo-linked compression must preserve a centered image");
        assertThrows(IllegalArgumentException.class, () -> MixerEffect.compressor(-30.0, 4.0, 100.0, 1.0));
        assertThrows(IllegalArgumentException.class, () -> MixerEffect.compressor(-12.0, 25.0, 100.0, 1.0));
        assertThrows(IllegalArgumentException.class, () -> MixerEffect.compressor(-12.0, 4.0, 0.0, 1.0));
    }


    @Test void compressorAttackShapesTransientGainReductionAndPreservesLegacyDefault() {
        MixerEffect legacy = MixerEffect.compressor(-12.0, 4.0, 100.0, 1.0);
        assertEquals(10.0, legacy.compressorAttackMs(), 0.0001,
                "The old compressor factory must retain its 10 ms attack");

        MixerEffect fast = MixerEffect.compressor(-12.0, 4.0, 0.1, 100.0, 1.0);
        MixerEffect slow = MixerEffect.compressor(-12.0, 4.0, 100.0, 100.0, 1.0);
        assertEquals(0.1, fast.compressorAttackMs(), 0.0001);
        assertEquals(100.0, slow.compressorAttackMs(), 0.0001);
        assertEquals(fast.id(), fast.withCompressorAttackMs(25.0).id());
        assertThrows(IllegalArgumentException.class,
                () -> MixerEffect.compressor(-12.0, 4.0, 0.0, 100.0, 1.0));
        assertThrows(IllegalArgumentException.class,
                () -> MixerEffect.compressor(-12.0, 4.0, 1001.0, 100.0, 1.0));

        float[] fastAudio = new float[44100 * 2];
        float[] slowAudio = new float[44100 * 2];
        Arrays.fill(fastAudio, 0.8f);
        Arrays.fill(slowAudio, 0.8f);
        MixerEffectProcessor.processStereo(fastAudio, List.of(fast), 44100.0);
        MixerEffectProcessor.processStereo(slowAudio, List.of(slow), 44100.0);

        int earlyFrame = 441; // 10 ms
        assertTrue(fastAudio[earlyFrame * 2] < slowAudio[earlyFrame * 2] * 0.7f,
                "A fast attack should clamp the transient earlier than a slow attack");
        assertTrue(slowAudio[fastAudio.length - 2] < 0.5f,
                "The slow attack should still converge to steady-state compression");
    }

    @Test void gateUsesStereoLinkedDetectionHysteresisAndSmoothRelease() {
        int frames = 4096;
        float[] audio = new float[frames * 2];
        for (int frame = 0; frame < frames; frame++) {
            audio[frame * 2] = 0.001f;
            audio[frame * 2 + 1] = 0.0005f;
        }
        for (int frame = 1024; frame < 2048; frame++) {
            audio[frame * 2] = 0.5f;
            audio[frame * 2 + 1] = 0.25f;
        }
        MixerEffect gate = MixerEffect.gate(-30.0, 6.0, 0.1, 20.0, 1.0);
        MixerEffectProcessor.processStereo(audio, List.of(gate), 8000.0);
        assertTrue(Math.abs(audio[500 * 2]) < 0.00001f, "Below-threshold noise should be attenuated");
        assertTrue(audio[1500 * 2] > 0.49f, "A loud signal should open the gate");
        assertEquals(audio[1500 * 2] / audio[1500 * 2 + 1], 2.0f, 0.0001f,
                "The linked detector must preserve left/right balance");
        assertTrue(Math.abs(audio[3500 * 2]) < 0.00001f, "The gate should return to its floor after release");
    }

    @Test void gateSettingsRoundTripAndValidateTheirOwnRanges() {
        MixerEffect gate = MixerEffect.gate(-38.0, 9.0, 12.0, 240.0, 0.8);
        assertEquals(-38.0, gate.gateThresholdDb(), 0.0001);
        assertEquals(9.0, gate.gateHysteresisDb(), 0.0001);
        assertEquals(12.0, gate.gateAttackMs(), 0.0001);
        assertEquals(240.0, gate.gateReleaseMs(), 0.0001);
        assertEquals(-20.0, gate.withGateThresholdDb(-20.0).gateThresholdDb(), 0.0001);
        assertThrows(IllegalArgumentException.class, () -> MixerEffect.gate(-81.0, 6.0, 5.0, 120.0, 1.0));
        assertThrows(IllegalArgumentException.class, () -> MixerEffect.gate(-42.0, 25.0, 5.0, 120.0, 1.0));
        assertThrows(IllegalArgumentException.class, () -> MixerEffect.gate(-42.0, 6.0, 0.0, 120.0, 1.0));
        assertThrows(IllegalArgumentException.class, () -> MixerEffect.gate(-42.0, 6.0, 5.0, 2001.0, 1.0));
    }


    @Test void saturationSoftClipsAndCanKeepAZeroDrivePathTransparent() {
        float[] audio = {0.1f, -0.1f};
        MixerEffectProcessor.processStereo(audio, List.of(MixerEffect.saturation(24.0, 0.0, 0.0, 1.0)), 44100.0);
        assertTrue(audio[0] > 0.8f && audio[0] < 1.0f);
        assertEquals(-audio[0], audio[1], 0.00001f);
        float[] transparent = {0.25f, -0.5f};
        MixerEffectProcessor.processStereo(transparent, List.of(MixerEffect.saturation(0.0, 0.0, 0.0, 1.0)), 44100.0);
        assertArrayEquals(new float[]{0.25f, -0.5f}, transparent, 0.00001f);
    }

    @Test void saturationBiasIsDcCompensatedAndOutputTrimIsApplied() {
        float[] audio = {0.0f, 0.0f};
        MixerEffectProcessor.processStereo(audio, List.of(MixerEffect.saturation(12.0, 0.3, 0.0, 1.0)), 44100.0);
        assertArrayEquals(new float[]{0.0f, 0.0f}, audio, 0.00001f);
        float[] trimmed = {0.2f, -0.2f};
        MixerEffectProcessor.processStereo(trimmed, List.of(MixerEffect.saturation(0.0, 0.0, 6.0, 1.0)), 44100.0);
        assertEquals(0.2f * (float) Math.pow(10.0, 6.0 / 20.0), trimmed[0], 0.00001f);
    }

    @Test void bitCrusherQuantizesAndHoldsSamplesAtTheConfiguredFactor() {
        float[] audio = new float[8 * 2];
        audio[0] = 0.12345f;
        audio[2] = -0.8f;
        audio[4] = 0.6f;
        audio[6] = 0.9f;
        audio[8] = -0.12345f;
        MixerEffectProcessor.processStereo(audio, List.of(MixerEffect.bitCrusher(4, 4, 0.0, 1.0)), 44100.0);
        float firstQuantized = (float) (Math.rint(0.12345 * 7.0) / 7.0);
        float nextQuantized = (float) (Math.rint(-0.12345 * 7.0) / 7.0);
        assertEquals(firstQuantized, audio[0], 0.00001f);
        assertEquals(firstQuantized, audio[2], 0.00001f);
        assertEquals(firstQuantized, audio[6], 0.00001f);
        assertEquals(nextQuantized, audio[8], 0.00001f);
    }

    @Test void bitCrusherParametersRoundTripAndRejectInvalidValues() {
        MixerEffect crusher = MixerEffect.bitCrusher(16, 8, -3.0, 0.75);
        assertEquals(16, crusher.bitCrusherBitDepth());
        assertEquals(8, crusher.bitCrusherDownsampleFactor());
        assertEquals(24, crusher.withBitCrusherBitDepth(24).bitCrusherBitDepth());
        assertEquals(64, crusher.withBitCrusherDownsampleFactor(64).bitCrusherDownsampleFactor());
        assertThrows(IllegalArgumentException.class, () -> MixerEffect.bitCrusher(3, 8, 0.0, 1.0));
        assertThrows(IllegalArgumentException.class, () -> MixerEffect.bitCrusher(16, 65, 0.0, 1.0));
        assertThrows(IllegalArgumentException.class, () -> MixerEffect.saturation(25.0, 0.0, 0.0, 1.0));
        assertThrows(IllegalArgumentException.class, () -> MixerEffect.saturation(6.0, 0.6, 0.0, 1.0));
    }

    @Test void deEsserReducesSibilantBandButLeavesLowVocalBodyAlone() {
        int sampleRate = 44100;
        int frames = sampleRate;
        float[] sibilance = new float[frames * 2];
        float[] lowBody = new float[frames * 2];
        for (int frame = 0; frame < frames; frame++) {
            double high = 0.5 * Math.sin(2.0 * Math.PI * 8000.0 * frame / sampleRate);
            double low = 0.5 * Math.sin(2.0 * Math.PI * 200.0 * frame / sampleRate);
            sibilance[frame * 2] = sibilance[frame * 2 + 1] = (float) high;
            lowBody[frame * 2] = lowBody[frame * 2 + 1] = (float) low;
        }
        float[] originalHigh = sibilance.clone();
        float[] originalLow = lowBody.clone();
        MixerEffect deEsser = MixerEffect.deEsser(6500.0, -24.0, 18.0, 80.0, 1.0);
        MixerEffectProcessor.processStereo(sibilance, List.of(deEsser), sampleRate);
        MixerEffectProcessor.processStereo(lowBody, List.of(deEsser), sampleRate);

        double beforeHigh = energy(originalHigh, frames / 2, frames);
        double afterHigh = energy(sibilance, frames / 2, frames);
        double beforeLow = energy(originalLow, frames / 2, frames);
        double afterLow = energy(lowBody, frames / 2, frames);
        assertTrue(afterHigh < beforeHigh * 0.7,
                "Sibilant energy should be dynamically reduced above the threshold");
        assertTrue(afterLow > beforeLow * 0.98,
                "Low vocal fundamentals should remain effectively unchanged");
        assertEquals(sibilance[frames * 2 - 2], sibilance[frames * 2 - 1], 0.000001f);
    }

    @Test void deEsserUsesStereoLinkedGainAndHonorsWetDry() {
        int frames = 22050;
        float[] stereo = new float[frames * 2];
        float[] original = new float[frames * 2];
        for (int frame = 0; frame < frames; frame++) {
            float sample = (float) (0.5 * Math.sin(2.0 * Math.PI * 7500.0 * frame / 44100.0));
            stereo[frame * 2] = original[frame * 2] = sample;
            stereo[frame * 2 + 1] = original[frame * 2 + 1] = sample * 0.5f;
        }
        MixerEffectProcessor.processStereo(stereo,
                List.of(MixerEffect.deEsser(6000.0, -30.0, 18.0, 80.0, 1.0)), 44100.0);
        assertEquals(stereo[frames * 2 - 2] / stereo[frames * 2 - 1], 2.0f, 0.0001f,
                "The shared detector must not shift the stereo image");

        float[] untouched = original.clone();
        MixerEffectProcessor.processStereo(untouched,
                List.of(MixerEffect.deEsser(6000.0, -30.0, 18.0, 80.0, 0.0)), 44100.0);
        assertArrayEquals(original, untouched, 0.000001f);
    }

    @Test void deEsserSettingsRoundTripAndRejectUnsafeRanges() {
        MixerEffect effect = MixerEffect.deEsser(7200.0, -32.0, 9.0, 140.0, 0.8);
        assertEquals(7200.0, effect.frequencyHz(), 0.0001);
        assertEquals(-32.0, effect.deEsserThresholdDb(), 0.0001);
        assertEquals(9.0, effect.deEsserReductionDb(), 0.0001);
        assertEquals(140.0, effect.deEsserReleaseMs(), 0.0001);
        assertEquals(8200.0, effect.withDeEsserFrequencyHz(8200.0).frequencyHz(), 0.0001);
        assertThrows(IllegalArgumentException.class, () -> MixerEffect.deEsser(2000.0, -30.0, 12.0, 80.0, 1.0));
        assertThrows(IllegalArgumentException.class, () -> MixerEffect.deEsser(6500.0, -50.0, 12.0, 80.0, 1.0));
        assertThrows(IllegalArgumentException.class, () -> MixerEffect.deEsser(6500.0, -30.0, 25.0, 80.0, 1.0));
        assertThrows(IllegalArgumentException.class, () -> MixerEffect.deEsser(6500.0, -30.0, 12.0, 501.0, 1.0));
    }

    private static double energy(float[] samples, int firstFrame, int endFrame) {
        double sum = 0.0;
        for (int frame = firstFrame; frame < endFrame; frame++)
            sum += samples[frame * 2] * samples[frame * 2];
        return sum;
    }

    private static double[] toDoubles(float[] samples, int channel) {
        double[] result = new double[samples.length / 2];
        for (int frame = 0; frame < result.length; frame++) result[frame] = samples[frame * 2 + channel];
        return result;
    }

    @Test void highPassRemovesSubsonicRumbleAndPreservesVocalBody() {
        int sampleRate = 44100;
        int frames = sampleRate;
        float[] lowRumble = new float[frames * 2];
        float[] vocalBody = new float[frames * 2];
        float[] stereoProbe = new float[frames * 2];
        for (int frame = 0; frame < frames; frame++) {
            float low = (float) (0.6 * Math.sin(2.0 * Math.PI * 30.0 * frame / sampleRate));
            float high = (float) (0.4 * Math.sin(2.0 * Math.PI * 1000.0 * frame / sampleRate));
            lowRumble[frame * 2] = lowRumble[frame * 2 + 1] = low;
            vocalBody[frame * 2] = vocalBody[frame * 2 + 1] = high;
            stereoProbe[frame * 2] = high;
            stereoProbe[frame * 2 + 1] = high * 0.5f;
        }
        float[] originalLow = lowRumble.clone();
        float[] originalHigh = vocalBody.clone();
        MixerEffect highPass = MixerEffect.highPass(80.0, 1.0);
        MixerEffectProcessor.processStereo(lowRumble, List.of(highPass), sampleRate);
        MixerEffectProcessor.processStereo(vocalBody, List.of(highPass), sampleRate);
        MixerEffectProcessor.processStereo(stereoProbe, List.of(highPass), sampleRate);

        double beforeLow = energy(originalLow, frames / 2, frames);
        double afterLow = energy(lowRumble, frames / 2, frames);
        double beforeHigh = energy(originalHigh, frames / 2, frames);
        double afterHigh = energy(vocalBody, frames / 2, frames);
        assertTrue(afterLow < beforeLow * 0.05, "A vocal high-pass should remove subsonic rumble");
        assertTrue(afterHigh > beforeHigh * 0.95, "A moderate cutoff should preserve the vocal body");
        int probe = frames - 16;
        assertEquals(stereoProbe[probe * 2] / stereoProbe[probe * 2 + 1], 2.0f, 0.0001f,
                "The filter must preserve the stereo image");
    }

    @Test void lowAndHighShelvesBoostTheirRespectiveFrequencyRanges() {
        int sampleRate = 44100;
        int frames = sampleRate;
        float[] low = new float[frames * 2];
        float[] high = new float[frames * 2];
        for (int frame = 0; frame < frames; frame++) {
            float lowSample = (float) Math.sin(2.0 * Math.PI * 60.0 * frame / sampleRate);
            float highSample = (float) Math.sin(2.0 * Math.PI * 12000.0 * frame / sampleRate);
            low[frame * 2] = low[frame * 2 + 1] = lowSample;
            high[frame * 2] = high[frame * 2 + 1] = highSample;
        }
        double lowBefore = energy(low, frames / 4, frames);
        double highBefore = energy(high, frames / 4, frames);
        MixerEffectProcessor.processStereo(low, List.of(MixerEffect.lowShelf(200.0, 6.0, 1.0, 1.0)), sampleRate);
        MixerEffectProcessor.processStereo(high, List.of(MixerEffect.highShelf(8000.0, 6.0, 1.0, 1.0)), sampleRate);
        assertTrue(energy(low, frames / 4, frames) > lowBefore * 1.5,
                "A low shelf should boost frequencies beneath its corner");
        assertTrue(energy(high, frames / 4, frames) > highBefore * 1.5,
                "A high shelf should boost frequencies above its corner");
    }

    @Test void shelfParametersRoundTripAndRejectUnsafeValues() {
        MixerEffect low = MixerEffect.lowShelf(160.0, -4.0, 0.65, 0.75);
        MixerEffect high = MixerEffect.highShelf(9000.0, 3.0, 1.0, 0.8);
        assertEquals(0.65, low.shelfSlope(), 0.000001);
        assertEquals(1.0, high.shelfSlope(), 0.000001);
        assertEquals(0.9, low.withShelfSlope(0.9).shelfSlope(), 0.000001);
        assertThrows(IllegalArgumentException.class, () -> MixerEffect.lowShelf(160.0, 0.0, 0.2, 1.0));
        assertThrows(IllegalArgumentException.class, () -> MixerEffect.highShelf(9000.0, 0.0, 1.1, 1.0));
    }

    @Test void highPassHonorsWetDryAndValidatesCutoff() {
        float[] audio = {0.25f, -0.5f, 0.75f, -1.0f};
        float[] original = audio.clone();
        MixerEffectProcessor.processStereo(audio, List.of(MixerEffect.highPass(120.0, 0.0)), 44100.0);
        assertArrayEquals(original, audio, 0.000001f);
        assertThrows(IllegalArgumentException.class, () -> MixerEffect.highPass(Double.NaN, 1.0));
        assertThrows(IllegalArgumentException.class, () -> MixerEffect.highPass(10.0, 1.0));
        assertThrows(IllegalArgumentException.class, () -> MixerEffect.highPass(21000.0, 1.0));
    }

    @Test void zeroWetAmountIsTransparentForEveryEffectType() {
        float[] original = {0.2f, -0.3f, 0.4f, -0.5f, 0.6f, -0.7f};
        for (MixerEffect effect : List.of(
                MixerEffect.eq(1000, 12, 0), MixerEffect.lowShelf(160, 3, 0.7, 0), MixerEffect.highShelf(9000, 3, 0.7, 0), MixerEffect.highPass(85.0, 0), MixerEffect.delay(30, 0.5, 0),
                MixerEffect.reverb(0.7, 0), MixerEffect.chorus(0.8, 0.6, 0),
                MixerEffect.tremolo(4.0, 0.8, 0), MixerEffect.stereoWidth(0.9, 0), MixerEffect.autoPan(0.8, 0.7, 0), MixerEffect.limiter(-1.0, 80.0, 0), MixerEffect.dcBlocker(20.0, 0), MixerEffect.compressor(-12.0, 4.0, 120.0, 0), MixerEffect.gate(-42.0, 6.0, 5.0, 120.0, 0), MixerEffect.saturation(12.0, 0.0, 0.0, 0), MixerEffect.bitCrusher(8, 4, 0.0, 0), MixerEffect.deEsser(6500.0, -30.0, 12.0, 80.0, 0))) {
            float[] audio = original.clone();
            MixerEffectProcessor.processStereo(audio, List.of(effect), 44100);
            assertArrayEquals(original, audio, 0.000001f);
        }
    }

    @Test void dcBlockerRemovesSteadyDcOffsetWithoutBreakingStereoFrames() {
        float[] audio = new float[44100 * 2];
        java.util.Arrays.fill(audio, 0.4f);
        MixerEffectProcessor.processStereo(audio, List.of(MixerEffect.dcBlocker(20.0, 1.0)), 44100.0);
        assertTrue(Math.abs(audio[0]) > 0.39f, "The blocker starts from a zero-state transient");
        assertTrue(Math.abs(audio[audio.length - 2]) < 0.0001f, "A constant DC offset should decay toward zero");
        assertEquals(audio[audio.length - 2], audio[audio.length - 1], 0.000001f);
    }

    @Test void limiterKeepsStereoPeakBelowConfiguredCeiling() {
        float[] audio = {1.5f, -1.0f, 0.75f, -0.5f, 1.2f, -1.4f, 0.2f, -0.3f};
        MixerEffectProcessor.processStereo(audio, List.of(MixerEffect.limiter(-6.0, 80.0, 1.0)), 44100.0);
        double ceiling = Math.pow(10.0, -6.0 / 20.0);
        for (float sample : audio) assertTrue(Math.abs(sample) <= ceiling + 0.00001);
        assertTrue(oversampledPeak(audio) <= ceiling + 0.00001,
                "The limiter must protect reconstructed inter-sample peaks as well as stored samples");
        assertThrows(IllegalArgumentException.class, () -> MixerEffect.limiter(1.0, 80.0, 1.0));
        assertThrows(IllegalArgumentException.class, () -> MixerEffect.limiter(-1.0, 0.0, 1.0));
    }

    @Test void limiterLookAheadIsAdjustableAndAnticipatesUpcomingPeaks() {
        MixerEffect defaultLimiter = MixerEffect.limiter(-6.0, 80.0, 1.0);
        assertEquals(1.0, defaultLimiter.limiterLookAheadMs(), 0.000001);
        MixerEffect longLookAhead = MixerEffect.limiter(-6.0, 80.0, 10.0, 1.0);
        assertEquals(10.0, longLookAhead.limiterLookAheadMs(), 0.000001);
        assertEquals(3.0, longLookAhead.withLimiterLookAheadMs(3.0).limiterLookAheadMs(), 0.000001);
        assertThrows(IllegalArgumentException.class, () -> MixerEffect.limiter(-6.0, 80.0, 0.09, 1.0));
        assertThrows(IllegalArgumentException.class, () -> MixerEffect.limiter(-6.0, 80.0, 10.1, 1.0));

        float[] shortBuffer = new float[2000 * 2];
        float[] longBuffer = new float[2000 * 2];
        for (int frame = 0; frame < 2000; frame++) {
            float sample = frame == 1000 ? 1.5f : 0.2f;
            shortBuffer[frame * 2] = shortBuffer[frame * 2 + 1] = sample;
            longBuffer[frame * 2] = longBuffer[frame * 2 + 1] = sample;
        }
        MixerEffectProcessor.processStereo(shortBuffer,
                List.of(MixerEffect.limiter(-6.0, 80.0, 0.1, 1.0)), 44100.0);
        MixerEffectProcessor.processStereo(longBuffer, List.of(longLookAhead), 44100.0);
        assertTrue(longBuffer[800 * 2] < shortBuffer[800 * 2] * 0.5f,
                "A longer look-ahead should begin gain reduction before the transient arrives");
    }

    @Test void limiterCatchesAnInterSamplePeakEvenWhenEveryStoredSampleIsBelowCeiling() {
        double scale = 0.49 / 0.8282906469662148;
        float[] left = {(float) (-0.5 * scale), (float) (0.8 * scale),
                (float) (0.8 * scale), (float) (-0.3 * scale)};
        float[] audio = new float[64 * 2];
        for (int frame = 0; frame < left.length; frame++) {
            audio[frame * 2] = left[frame];
            audio[frame * 2 + 1] = -left[frame] * 0.5f;
        }

        double ceiling = Math.pow(10.0, -6.0 / 20.0);
        double storedPeak = Arrays.stream(toDoubles(audio, 0)).map(Math::abs).max().orElse(0.0);
        assertTrue(storedPeak < ceiling, "Stored samples are intentionally below the ceiling");
        assertTrue(oversampledPeak(audio) > ceiling,
                "The interpolated waveform has an inter-sample peak above the ceiling");

        MixerEffectProcessor.processStereo(audio, List.of(MixerEffect.limiter(-6.0, 80.0, 1.0)), 44100.0);

        assertTrue(oversampledPeak(audio) <= ceiling + 0.00001,
                "Look-ahead limiting must contain the reconstructed peak");
        for (int frame = 0; frame < audio.length / 2; frame++)
            assertEquals(audio[frame * 2] * -0.5f, audio[frame * 2 + 1], 0.00001f,
                    "Stereo-linked gain must preserve the channel relationship");
    }

    @Test void emptyEffectChainDoesNotChangeStereoAudio() {
        float[] audio = {0.1f, -0.2f, 0.3f, -0.4f};
        float[] expected = audio.clone();
        MixerEffectProcessor.processStereo(audio, List.of(), 44100);
        assertArrayEquals(expected, audio);
    }

    @Test void delayKeepsLeftAndRightEchoesInTheirOwnChannels() {
        float[] audio = new float[82 * 2];
        audio[0] = 0.75f;
        audio[1] = -0.25f;
        MixerEffectProcessor.processStereo(audio, List.of(MixerEffect.delay(10, 0, 1)), 8000);
        assertEquals(0.75f, audio[80 * 2], 0.0001f);
        assertEquals(-0.25f, audio[80 * 2 + 1], 0.0001f);
    }

    @Test void processorKeepsOutputFiniteForLargeButValidEffectInput() {
        float[] audio = new float[4096];
        Arrays.fill(audio, 7.5f);
        MixerEffectProcessor.processStereo(audio, List.of(
                MixerEffect.eq(18000, 24, 1),
                MixerEffect.delay(1, 0.95, 1),
                MixerEffect.reverb(1, 1)), 192000);
        for (float sample : audio) assertTrue(Float.isFinite(sample));
    }

    @Test void wetDryMixRetainsExpectedDryContribution() {
        float[] audio = new float[162 * 2];
        audio[0] = 1.0f;
        MixerEffectProcessor.processStereo(audio, List.of(MixerEffect.delay(10, 0, 0.25)), 8000);
        assertEquals(0.75f, audio[0], 0.0001f);
        assertEquals(0.25f, audio[80 * 2], 0.0001f);
    }


    @Test void tremoloModulatesStereoSignalWithQuarterCycleOffset() {
        int frames = 8000;
        float[] audio = new float[frames * 2];
        Arrays.fill(audio, 1.0f);
        MixerEffectProcessor.processStereo(audio, List.of(MixerEffect.tremolo(1.0, 1.0, 1.0)), 8000.0);
        assertTrue(audio[0] > 0.45f);
        assertTrue(audio[1] > 0.99f);
        assertTrue(audio[6000 * 2] < 0.01f);
        assertTrue(audio[6000 * 2 + 1] > 0.45f);
    }

    @Test void stereoWidthCanCollapseSignalToMonoAndExpandSide() {
        float[] mono = {1.0f, -1.0f, 0.5f, 0.5f};
        MixerEffectProcessor.processStereo(mono, List.of(MixerEffect.stereoWidth(0.0, 1.0)), 44100.0);
        assertArrayEquals(new float[]{0.0f, 0.0f, 0.5f, 0.5f}, mono, 0.0001f);
        float[] wide = {1.0f, -1.0f};
        MixerEffectProcessor.processStereo(wide, List.of(MixerEffect.stereoWidth(1.0, 1.0)), 44100.0);
        assertArrayEquals(new float[]{2.0f, -2.0f}, wide, 0.0001f);
    }

    @Test void chorusCreatesAModulatedWetSignal() {
        float[] audio = new float[4096 * 2];
        Arrays.fill(audio, 0.25f);
        MixerEffectProcessor.processStereo(audio, List.of(MixerEffect.chorus(0.8, 0.8, 0.8)), 8000.0);
        assertTrue(Arrays.stream(toDoubles(audio, 0)).anyMatch(value -> value > 0.05));
        assertTrue(Arrays.stream(toDoubles(audio, 0)).anyMatch(value -> value < 0.25));
        assertTrue(Arrays.stream(toDoubles(audio, 1)).anyMatch(value -> value > 0.05));
    }

    @Test void autoPanAlternatesStereoEnergyAcrossTheField() {
        float[] audio = new float[8000 * 2];
        Arrays.fill(audio, 1.0f);
        MixerEffectProcessor.processStereo(audio, List.of(MixerEffect.autoPan(1.0, 1.0, 1.0)), 8000.0);
        assertEquals(1.0f, audio[0], 0.0001f);
        assertEquals(1.0f, audio[1], 0.0001f);
        assertTrue(audio[2000 * 2] < 0.01f);
        assertTrue(audio[2000 * 2 + 1] > 0.99f);
        assertTrue(audio[6000 * 2] > 0.99f);
        assertTrue(audio[6000 * 2 + 1] < 0.01f);
    }


    private static double oversampledPeak(float[] stereo) {
        int frames = stereo.length / 2;
        double peak = 0.0;
        for (int channel = 0; channel < 2; channel++) {
            for (int frame = 0; frame < frames; frame++) {
                double p0 = testSample(stereo, frame - 1, channel, frames);
                double p1 = testSample(stereo, frame, channel, frames);
                double p2 = testSample(stereo, frame + 1, channel, frames);
                double p3 = testSample(stereo, frame + 2, channel, frames);
                peak = Math.max(peak, Math.max(Math.abs(p1), Math.abs(p2)));
                for (int phase = 1; phase < 4; phase++) {
                    double t = phase * 0.25, t2 = t * t, t3 = t2 * t;
                    double value = 0.5 * (2.0 * p1 + (-p0 + p2) * t
                            + (2.0 * p0 - 5.0 * p1 + 4.0 * p2 - p3) * t2
                            + (-p0 + 3.0 * p1 - 3.0 * p2 + p3) * t3);
                    peak = Math.max(peak, Math.abs(value));
                }
            }
        }
        return peak;
    }

    private static double testSample(float[] stereo, int frame, int channel, int frameCount) {
        int safeFrame = Math.max(0, Math.min(frameCount - 1, frame));
        return stereo[safeFrame * 2 + channel];
    }
}
