package com.danikcely.mrs.audio;

import com.danikcely.mrs.audio.api.AudioRenderSource;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class StereoPeakLimiterAudioRenderSourceTest {
    @Test void limitsBothChannelsToConfiguredSamplePeakCeiling() {
        var limiter = new StereoPeakLimiterAudioRenderSource(constant(1.0f, 0.75f), 48000);
        limiter.setCeilingDb(-6.0f);
        float[] output = new float[2048];
        limiter.render(output, 1024);
        float ceiling = (float) Math.pow(10.0, -6.0 / 20.0);
        assertTrue(Math.abs(output[2046]) <= ceiling + 0.00001f);
        assertTrue(Math.abs(output[2047]) <= ceiling + 0.00001f);
        assertEquals(output[2046] / output[2047], 1.0f / 0.75f, 0.0001f);
    }

    @Test void preservesQuietAudioBelowCeiling() {
        var limiter = new StereoPeakLimiterAudioRenderSource(constant(0.1f, -0.2f), 44100);
        float[] output = new float[128];
        limiter.render(output, 64);
        assertEquals(0.1f, output[126], 0.000001f);
        assertEquals(-0.2f, output[127], 0.000001f);
    }

    @Test void releasesGainAfterPeakFalls() {
        AudioRenderSource burst = new AudioRenderSource() {
            private int cursor;
            @Override public void render(float[] output, int frames) {
                for (int i = 0; i < frames; i++) {
                    float sample = cursor++ == 0 ? 1.0f : 0.1f;
                    output[i * 2] = sample;
                    output[i * 2 + 1] = sample;
                }
            }
        };
        var limiter = new StereoPeakLimiterAudioRenderSource(burst, 48000);
        limiter.setCeilingDb(-6.0f);
        limiter.setReleaseMs(10.0f);
        float[] output = new float[400];
        limiter.render(output, 200);
        assertTrue(output[0] < 0.51f);
        assertTrue(output[398] > output[0]);
        assertTrue(output[398] < 0.1f);
    }

    @Test void sanitizesNonFiniteSamples() {
        AudioRenderSource invalid = (output, frames) ->
                java.util.Arrays.fill(output, 0, frames * 2, Float.NaN);
        var limiter = new StereoPeakLimiterAudioRenderSource(invalid, 44100);
        float[] output = new float[32];
        limiter.render(output, 16);
        for (float sample : output) assertEquals(0.0f, sample);
    }

    @Test void validatesSettingsAndBuffers() {
        var limiter = new StereoPeakLimiterAudioRenderSource(constant(0.1f, 0.1f), 44100);
        assertThrows(IllegalArgumentException.class, () -> limiter.setCeilingDb(-25.0f));
        assertThrows(IllegalArgumentException.class, () -> limiter.setReleaseMs(0.0f));
        assertThrows(IllegalArgumentException.class, () -> limiter.render(new float[2], 2));
        assertThrows(IllegalArgumentException.class,
                () -> new StereoPeakLimiterAudioRenderSource(constant(0.1f, 0.1f), 7999));
    }

    private static AudioRenderSource constant(float left, float right) {
        return (output, frames) -> {
            for (int i = 0; i < frames; i++) {
                output[i * 2] = left;
                output[i * 2 + 1] = right;
            }
        };
    }
}
