package com.danikcely.mrs.audio;

import com.danikcely.mrs.audio.api.AudioRenderSource;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class StereoAutoPanAudioRenderSourceTest {
    @Test void zeroDepthAndCenterKeepUnityGain() {
        var pan = new StereoAutoPanAudioRenderSource(constant(0.25f, -0.5f), 48000);
        pan.setDepth(0.0f);
        pan.setCenter(0.0f);
        float[] output = new float[128];
        pan.render(output, 64);
        assertEquals(0.25f, output[0], 0.00001f);
        assertEquals(-0.5f, output[1], 0.00001f);
    }

    @Test void centerPanMovesSignalAcrossStereoField() {
        var pan = new StereoAutoPanAudioRenderSource(constant(1.0f, 1.0f), 8000);
        pan.setRateHz(1.0f);
        pan.setDepth(1.0f);
        float[] output = new float[8000 * 2];
        pan.render(output, 8000);
        assertTrue(output[2000 * 2 + 1] > output[2000 * 2]);
        assertTrue(output[6000 * 2] > output[6000 * 2 + 1]);
        assertEquals(1.0f, (float) Math.sqrt((output[0] * output[0] + output[1] * output[1]) / 2.0), 0.0001f);
    }

    @Test void sanitizesNonFiniteInputAndPreservesUnusedTail() {
        AudioRenderSource invalid = (output, frames) ->
                java.util.Arrays.fill(output, 0, frames * 2, Float.NaN);
        var pan = new StereoAutoPanAudioRenderSource(invalid, 44100);
        float[] output = new float[10];
        java.util.Arrays.fill(output, 4.0f);
        pan.render(output, 3);
        for (int i = 0; i < 6; i++) assertEquals(0.0f, output[i]);
        for (int i = 6; i < 10; i++) assertEquals(4.0f, output[i]);
    }

    @Test void validatesSettingsAndBuffer() {
        var pan = new StereoAutoPanAudioRenderSource((output, frames) -> {}, 48000);
        assertThrows(IllegalArgumentException.class, () -> pan.setRateHz(0.0f));
        assertThrows(IllegalArgumentException.class, () -> pan.setDepth(1.1f));
        assertThrows(IllegalArgumentException.class, () -> pan.setCenter(-1.1f));
        assertThrows(IllegalArgumentException.class, () -> pan.render(new float[2], 2));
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
