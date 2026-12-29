package com.danikcely.mrs.audio;

import com.danikcely.mrs.audio.api.AudioRenderSource;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class StereoCompressorAudioRenderSourceTest {
    @Test void reducesStereoSignalAboveThreshold() {
        var compressor = new StereoCompressorAudioRenderSource(constant(0.9f), 48000);
        compressor.setThresholdDb(-18.0f);
        compressor.setRatio(8.0f);
        compressor.setKneeDb(0.0f);
        float[] output = new float[4096];
        compressor.render(output, 2048);
        assertTrue(Math.abs(output[4094]) < 0.9f);
        assertEquals(output[4094], output[4095], 0.000001f);
    }

    @Test void makeupGainRaisesQuietSignal() {
        var compressor = new StereoCompressorAudioRenderSource(constant(0.01f), 44100);
        compressor.setMakeupDb(12.0f);
        float[] output = new float[2048];
        compressor.render(output, 1024);
        assertTrue(output[2046] > 0.03f);
    }

    @Test void keepsStereoImageLinked() {
        AudioRenderSource asymmetric = (output, frames) -> {
            for (int i = 0; i < frames; i++) {
                output[i * 2] = 0.9f;
                output[i * 2 + 1] = 0.45f;
            }
        };
        var compressor = new StereoCompressorAudioRenderSource(asymmetric, 44100);
        compressor.setThresholdDb(-12.0f);
        compressor.setRatio(6.0f);
        compressor.setKneeDb(0.0f);
        float[] output = new float[2048];
        compressor.render(output, 1024);
        assertEquals(2.0f, output[2046] / output[2047], 0.0001f);
    }

    @Test void sanitizesNonFiniteSamples() {
        AudioRenderSource invalid = (output, frames) -> {
            java.util.Arrays.fill(output, 0, frames * 2, Float.NaN);
        };
        var compressor = new StereoCompressorAudioRenderSource(invalid, 44100);
        float[] output = new float[32];
        compressor.render(output, 16);
        for (float sample : output) assertEquals(0.0f, sample);
    }

    @Test void validatesSettingsAndBuffers() {
        var compressor = new StereoCompressorAudioRenderSource(constant(0.1f), 44100);
        assertThrows(IllegalArgumentException.class, () -> compressor.setThresholdDb(-61.0f));
        assertThrows(IllegalArgumentException.class, () -> compressor.setRatio(0.5f));
        assertThrows(IllegalArgumentException.class, () -> compressor.setAttackMs(0.0f));
        assertThrows(IllegalArgumentException.class, () -> compressor.setReleaseMs(2001.0f));
        assertThrows(IllegalArgumentException.class, () -> compressor.setMakeupDb(25.0f));
        assertThrows(IllegalArgumentException.class, () -> compressor.setKneeDb(-1.0f));
        assertThrows(IllegalArgumentException.class, () -> compressor.render(new float[2], 2));
    }

    private static AudioRenderSource constant(float value) {
        return (output, frames) -> java.util.Arrays.fill(output, 0, frames * 2, value);
    }
}
