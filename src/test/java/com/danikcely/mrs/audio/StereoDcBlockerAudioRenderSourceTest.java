package com.danikcely.mrs.audio;

import com.danikcely.mrs.audio.api.AudioRenderSource;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class StereoDcBlockerAudioRenderSourceTest {
    @Test void removesSteadyDcOffset() {
        AudioRenderSource dc = (output, frames) -> {
            for (int i = 0; i < frames; i++) {
                output[i * 2] = 0.2f;
                output[i * 2 + 1] = -0.1f;
            }
        };
        var blocker = new StereoDcBlockerAudioRenderSource(dc, 48000);
        float[] output = new float[48000 * 2];
        blocker.render(output, 48000);
        assertTrue(Math.abs(output[output.length - 2]) < 0.0001f);
        assertTrue(Math.abs(output[output.length - 1]) < 0.0001f);
    }

    @Test void keepsChannelsIndependent() {
        AudioRenderSource input = (output, frames) -> {
            for (int i = 0; i < frames; i++) {
                output[i * 2] = 0.5f;
                output[i * 2 + 1] = 0.0f;
            }
        };
        var blocker = new StereoDcBlockerAudioRenderSource(input, 48000);
        float[] output = new float[2048];
        blocker.render(output, 1024);
        assertTrue(Math.abs(output[output.length - 1]) < 0.00001f);
        assertTrue(Math.abs(output[output.length - 2]) > 0.001f);
    }

    @Test void sanitizesNonFiniteInputAndPreservesUnusedTail() {
        AudioRenderSource invalid = (output, frames) ->
                java.util.Arrays.fill(output, 0, frames * 2, Float.POSITIVE_INFINITY);
        var blocker = new StereoDcBlockerAudioRenderSource(invalid, 44100);
        float[] output = new float[10];
        java.util.Arrays.fill(output, 3.0f);
        blocker.render(output, 3);
        for (int i = 0; i < 6; i++) assertEquals(0.0f, output[i]);
        for (int i = 6; i < 10; i++) assertEquals(3.0f, output[i]);
    }

    @Test void validatesSettingsAndBuffer() {
        var blocker = new StereoDcBlockerAudioRenderSource((output, frames) -> {}, 48000);
        assertThrows(IllegalArgumentException.class, () -> blocker.setCutoffHz(0.0f));
        assertThrows(IllegalArgumentException.class, () -> blocker.setCutoffHz(41.0f));
        assertThrows(IllegalArgumentException.class, () -> blocker.render(new float[2], 2));
    }
}
