package com.danikcely.mrs.audio;

import com.danikcely.mrs.audio.api.AudioRenderSource;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class StereoBitCrusherAudioRenderSourceTest {
    @Test void quantizesSamplesToConfiguredBitDepth() {
        var crusher = new StereoBitCrusherAudioRenderSource(constant(0.12345f, -0.12345f));
        crusher.setBitDepth(4);
        crusher.setDownsampleFactor(1);
        float[] output = new float[2];
        crusher.render(output, 1);
        assertEquals((float) (Math.rint(0.12345 * 7.0) / 7.0), output[0], 0.00001f);
        assertEquals(-output[0], output[1], 0.00001f);
    }

    @Test void sampleHoldPersistsAcrossRenderBlocks() {
        AudioRenderSource changing = new AudioRenderSource() {
            private int cursor;
            @Override public void render(float[] output, int frames) {
                for (int i = 0; i < frames; i++) {
                    float value = cursor++ == 0 ? 0.8f : -0.8f;
                    output[i * 2] = value;
                    output[i * 2 + 1] = value;
                }
            }
        };
        var crusher = new StereoBitCrusherAudioRenderSource(changing);
        crusher.setBitDepth(16);
        crusher.setDownsampleFactor(4);
        float[] first = new float[4];
        float[] second = new float[4];
        crusher.render(first, 2);
        crusher.render(second, 2);
        assertEquals(first[0], first[2], 0.00001f);
        assertEquals(first[0], second[0], 0.00001f);
        float[] third = new float[2];
        crusher.render(third, 1);
        assertEquals(-0.8f, third[0], 0.00001f);
    }

    @Test void dryMixAndGainAreApplied() {
        var crusher = new StereoBitCrusherAudioRenderSource(constant(0.25f, -0.25f));
        crusher.setMix(0.0f);
        crusher.setOutputGain(2.0f);
        float[] output = new float[2];
        crusher.render(output, 1);
        assertEquals(0.5f, output[0], 0.00001f);
        assertEquals(-0.5f, output[1], 0.00001f);
    }

    @Test void sanitizesNonFiniteInputAndValidatesParameters() {
        AudioRenderSource invalid = (output, frames) ->
                java.util.Arrays.fill(output, 0, frames * 2, Float.NaN);
        var crusher = new StereoBitCrusherAudioRenderSource(invalid);
        float[] output = new float[4];
        crusher.render(output, 2);
        for (float sample : output) assertEquals(0.0f, sample);
        assertThrows(IllegalArgumentException.class, () -> crusher.setBitDepth(3));
        assertThrows(IllegalArgumentException.class, () -> crusher.setDownsampleFactor(65));
        assertThrows(IllegalArgumentException.class, () -> crusher.setMix(1.1f));
        assertThrows(IllegalArgumentException.class, () -> crusher.setOutputGain(-0.1f));
        assertThrows(IllegalArgumentException.class, () -> crusher.render(new float[2], 2));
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
