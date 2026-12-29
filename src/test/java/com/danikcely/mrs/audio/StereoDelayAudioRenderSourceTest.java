package com.danikcely.mrs.audio;

import com.danikcely.mrs.audio.api.AudioRenderSource;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class StereoDelayAudioRenderSourceTest {
    @Test void delaysImpulseByConfiguredFrames() {
        AudioRenderSource impulse = new AudioRenderSource() {
            private boolean sent;
            @Override public void render(float[] output, int frames) {
                java.util.Arrays.fill(output, 0, frames * 2, 0.0f);
                if (!sent && frames > 0) { output[0] = 1.0f; sent = true; }
            }
        };
        var delay = new StereoDelayAudioRenderSource(impulse, 8000, 100.0f);
        delay.setDelayMs(10.0f);
        delay.setDry(0.0f);
        delay.setWet(1.0f);
        float[] output = new float[82 * 2];
        delay.render(output, 82);
        assertEquals(0.0f, output[0], 0.00001f);
        assertEquals(0.35f, output[80 * 2], 0.0001f);
    }

    @Test void pingPongRoutesFeedbackAcrossChannels() {
        AudioRenderSource impulse = new AudioRenderSource() {
            private boolean sent;
            @Override public void render(float[] output, int frames) {
                java.util.Arrays.fill(output, 0, frames * 2, 0.0f);
                if (!sent && frames > 0) { output[0] = 1.0f; sent = true; }
            }
        };
        var delay = new StereoDelayAudioRenderSource(impulse, 8000, 100.0f);
        delay.setDelayMs(1.0f);
        delay.setFeedback(0.5f);
        delay.setDry(0.0f);
        delay.setWet(1.0f);
        delay.setPingPong(true);
        float[] output = new float[25 * 2];
        delay.render(output, 25);
        assertTrue(output[16] > 0.49f);
        assertTrue(output[32 + 1] > 0.24f);
    }

    @Test void sanitizesNonFiniteInputAndPreservesUnusedTail() {
        AudioRenderSource invalid = (output, frames) -> {
            for (int i = 0; i < frames * 2; i++) output[i] = Float.NaN;
        };
        var delay = new StereoDelayAudioRenderSource(invalid, 44100, 50.0f);
        float[] output = new float[10];
        java.util.Arrays.fill(output, 7.0f);
        delay.render(output, 3);
        for (int i = 0; i < 6; i++) assertEquals(0.0f, output[i]);
        for (int i = 6; i < 10; i++) assertEquals(7.0f, output[i]);
    }

    @Test void validatesConfigurationAndBuffer() {
        var delay = new StereoDelayAudioRenderSource((output, frames) -> {}, 48000, 500.0f);
        assertThrows(IllegalArgumentException.class, () -> delay.setDelayMs(0.0f));
        assertThrows(IllegalArgumentException.class, () -> delay.setDelayMs(501.0f));
        assertThrows(IllegalArgumentException.class, () -> delay.setFeedback(0.96f));
        assertThrows(IllegalArgumentException.class, () -> delay.setWet(-0.1f));
        assertThrows(IllegalArgumentException.class, () -> delay.setDry(1.1f));
        assertThrows(IllegalArgumentException.class, () -> delay.render(new float[2], 2));
        assertThrows(IllegalArgumentException.class,
                () -> new StereoDelayAudioRenderSource((output, frames) -> {}, 1000, 100.0f));
    }
}
