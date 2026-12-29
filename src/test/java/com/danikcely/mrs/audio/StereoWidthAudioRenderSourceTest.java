package com.danikcely.mrs.audio;

import com.danikcely.mrs.audio.api.AudioRenderSource;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class StereoWidthAudioRenderSourceTest {
    @Test void unityWidthIsTransparent() {
        var width = new StereoWidthAudioRenderSource(constant(0.3f, -0.1f));
        float[] output = new float[64];
        width.render(output, 32);
        assertEquals(0.3f, output[0], 0.00001f);
        assertEquals(-0.1f, output[1], 0.00001f);
    }

    @Test void zeroWidthCollapsesStereoToMono() {
        var width = new StereoWidthAudioRenderSource(constant(0.8f, 0.2f));
        width.setWidth(0.0f);
        float[] output = new float[2];
        width.render(output, 1);
        assertEquals(0.5f, output[0], 0.00001f);
        assertEquals(0.5f, output[1], 0.00001f);
    }

    @Test void increasedWidthExpandsSideSignal() {
        var width = new StereoWidthAudioRenderSource(constant(0.6f, -0.2f));
        width.setWidth(2.0f);
        float[] output = new float[2];
        width.render(output, 1);
        assertEquals(1.0f, output[0], 0.00001f);
        assertEquals(-0.6f, output[1], 0.00001f);
    }

    @Test void sanitizesNonFiniteInputAndValidatesParameters() {
        AudioRenderSource invalid = (output, frames) ->
                java.util.Arrays.fill(output, 0, frames * 2, Float.NaN);
        var width = new StereoWidthAudioRenderSource(invalid);
        float[] output = new float[4];
        width.render(output, 2);
        for (float sample : output) assertEquals(0.0f, sample);
        assertThrows(IllegalArgumentException.class, () -> width.setWidth(2.1f));
        assertThrows(IllegalArgumentException.class, () -> width.setOutputGain(4.1f));
        assertThrows(IllegalArgumentException.class, () -> width.render(new float[2], 2));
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
