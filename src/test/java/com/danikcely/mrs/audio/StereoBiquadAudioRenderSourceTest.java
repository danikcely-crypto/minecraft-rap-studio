package com.danikcely.mrs.audio;

import com.danikcely.mrs.audio.api.AudioRenderSource;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class StereoBiquadAudioRenderSourceTest {
    @Test void lowPassRejectsAlternatingHighFrequencySignal() {
        AudioRenderSource alternating = (output, frames) -> {
            for (int i = 0; i < frames; i++) {
                float value = (i & 1) == 0 ? 0.5f : -0.5f;
                output[i * 2] = value;
                output[i * 2 + 1] = value;
            }
        };
        var filter = new StereoBiquadAudioRenderSource(alternating, 48000);
        filter.setFrequencyHz(200.0f);
        float[] output = new float[8192 * 2];
        filter.render(output, 8192);
        assertTrue(Math.abs(output[output.length - 2]) < 0.01f);
        assertEquals(output[output.length - 2], output[output.length - 1], 0.00001f);
    }

    @Test void zeroGainPeakingFilterIsTransparent() {
        AudioRenderSource input = (output, frames) -> {
            for (int i = 0; i < frames; i++) {
                output[i * 2] = 0.2f;
                output[i * 2 + 1] = -0.1f;
            }
        };
        var filter = new StereoBiquadAudioRenderSource(input, 48000);
        filter.setType(StereoBiquadAudioRenderSource.Type.PEAKING);
        filter.setFrequencyHz(1200.0f);
        filter.setGainDb(0.0f);
        float[] output = new float[512];
        filter.render(output, 256);
        for (int i = 0; i < 256; i++) {
            assertEquals(0.2f, output[i * 2], 0.00001f);
            assertEquals(-0.1f, output[i * 2 + 1], 0.00001f);
        }
    }

    @Test void sanitizesNonFiniteInputAndPreservesUnusedTail() {
        AudioRenderSource invalid = (output, frames) ->
                java.util.Arrays.fill(output, 0, frames * 2, Float.NaN);
        var filter = new StereoBiquadAudioRenderSource(invalid, 44100);
        float[] output = new float[12];
        java.util.Arrays.fill(output, 5.0f);
        filter.render(output, 4);
        for (int i = 0; i < 8; i++) assertEquals(0.0f, output[i]);
        for (int i = 8; i < 12; i++) assertEquals(5.0f, output[i]);
    }

    @Test void validatesSettingsAndBuffer() {
        var filter = new StereoBiquadAudioRenderSource((output, frames) -> {}, 48000);
        assertThrows(IllegalArgumentException.class, () -> filter.setFrequencyHz(19.0f));
        assertThrows(IllegalArgumentException.class, () -> filter.setFrequencyHz(24000.0f));
        assertThrows(IllegalArgumentException.class, () -> filter.setQ(0.0f));
        assertThrows(IllegalArgumentException.class, () -> filter.setGainDb(25.0f));
        assertThrows(IllegalArgumentException.class, () -> filter.setType(null));
        assertThrows(IllegalArgumentException.class, () -> filter.render(new float[2], 2));
    }
}
