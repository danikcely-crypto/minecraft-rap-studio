package com.danikcely.mrs.audio;

import com.danikcely.mrs.audio.api.AudioRenderSource;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class StereoGateAudioRenderSourceTest {
    @Test void attenuatesSignalBelowThreshold() {
        var gate = new StereoGateAudioRenderSource(constant(0.001f, 0.0005f), 48000);
        gate.setThresholdDb(-30.0f);
        gate.setFloorDb(-60.0f);
        float[] output = new float[4096];
        gate.render(output, 2048);
        assertTrue(Math.abs(output[4094]) < 0.00001f);
        assertEquals(output[4094] / output[4095], 2.0f, 0.0001f);
    }

    @Test void opensForSignalAboveThreshold() {
        var gate = new StereoGateAudioRenderSource(constant(0.5f, 0.25f), 48000);
        gate.setThresholdDb(-30.0f);
        float[] output = new float[4096];
        gate.render(output, 2048);
        assertTrue(output[4094] > 0.49f);
        assertEquals(output[4094] / output[4095], 2.0f, 0.0001f);
    }

    @Test void hysteresisPreventsRapidStateChatter() {
        final float[] levels = {0.2f, 0.08f, 0.12f, 0.08f, 0.2f};
        AudioRenderSource varying = new AudioRenderSource() {
            private int cursor;
            @Override public void render(float[] output, int frames) {
                for (int i = 0; i < frames; i++) {
                    float sample = levels[Math.min(cursor++, levels.length - 1)];
                    output[i * 2] = sample;
                    output[i * 2 + 1] = sample;
                }
            }
        };
        var gate = new StereoGateAudioRenderSource(varying, 8000);
        gate.setThresholdDb(-18.0f);
        gate.setHysteresisDb(12.0f);
        gate.setAttackMs(0.1f);
        gate.setReleaseMs(1.0f);
        gate.setFloorDb(-60.0f);
        float[] output = new float[10];
        gate.render(output, 5);
        // Once opened, levels between the open and close thresholds keep it open.
        assertTrue(output[4] > 0.07f);
        assertTrue(output[6] > 0.07f);
        assertTrue(output[8] > 0.07f);
    }

    @Test void sanitizesNonFiniteSamples() {
        AudioRenderSource invalid = (output, frames) ->
                java.util.Arrays.fill(output, 0, frames * 2, Float.NaN);
        var gate = new StereoGateAudioRenderSource(invalid, 44100);
        float[] output = new float[32];
        gate.render(output, 16);
        for (float sample : output) assertEquals(0.0f, sample);
    }

    @Test void validatesSettingsAndBuffers() {
        var gate = new StereoGateAudioRenderSource(constant(0.1f, 0.1f), 44100);
        assertThrows(IllegalArgumentException.class, () -> gate.setThresholdDb(-81.0f));
        assertThrows(IllegalArgumentException.class, () -> gate.setHysteresisDb(25.0f));
        assertThrows(IllegalArgumentException.class, () -> gate.setAttackMs(0.0f));
        assertThrows(IllegalArgumentException.class, () -> gate.setReleaseMs(2001.0f));
        assertThrows(IllegalArgumentException.class, () -> gate.setFloorDb(-81.0f));
        assertThrows(IllegalArgumentException.class, () -> gate.render(new float[2], 2));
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
