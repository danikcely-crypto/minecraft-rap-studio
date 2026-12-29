package com.danikcely.mrs.audio;

import com.danikcely.mrs.audio.api.AudioRenderSource;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class StereoTremoloAudioRenderSourceTest {
    private static AudioRenderSource constant(float left, float right) {
        return new AudioRenderSource() {
            @Override public void render(float[] output, int frames) {
                for (int i = 0; i < frames; i++) {
                    output[i * 2] = left;
                    output[i * 2 + 1] = right;
                }
            }
            @Override public boolean isFinished() { return false; }
        };
    }

    @Test
    void zeroDepthIsTransparent() {
        StereoTremoloAudioRenderSource tremolo = new StereoTremoloAudioRenderSource(constant(0.5f, -0.5f), 8000);
        tremolo.setDepth(0.0f);
        float[] output = new float[32];
        tremolo.render(output, 16);
        for (int i = 0; i < 16; i++) {
            assertEquals(0.5f, output[i * 2], 1e-6f);
            assertEquals(-0.5f, output[i * 2 + 1], 1e-6f);
        }
    }

    @Test
    void fullDepthModulatesSignalAndKeepsFiniteOutput() {
        StereoTremoloAudioRenderSource tremolo = new StereoTremoloAudioRenderSource(constant(1.0f, 1.0f), 8000);
        tremolo.setRateHz(4.0f);
        tremolo.setDepth(1.0f);
        float[] output = new float[8000];
        tremolo.render(output, 4000);
        float min = 1.0f, max = 0.0f;
        for (int i = 0; i < 4000; i++) {
            min = Math.min(min, output[i * 2]);
            max = Math.max(max, output[i * 2]);
            assertTrue(Float.isFinite(output[i * 2]));
        }
        assertTrue(min < 0.01f);
        assertTrue(max > 0.99f);
    }

    @Test
    void validatesSettingsAndBuffer() {
        StereoTremoloAudioRenderSource tremolo = new StereoTremoloAudioRenderSource(constant(1, 1), 44100);
        assertThrows(IllegalArgumentException.class, () -> tremolo.setRateHz(0));
        assertThrows(IllegalArgumentException.class, () -> tremolo.setDepth(1.1f));
        assertThrows(IllegalArgumentException.class, () -> tremolo.setWidth(-0.1f));
        assertThrows(IllegalArgumentException.class, () -> tremolo.setBaseGain(3));
        assertThrows(IllegalArgumentException.class, () -> tremolo.render(new float[2], 2));
    }
}
