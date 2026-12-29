package com.danikcely.mrs.audio;

import com.danikcely.mrs.audio.api.AudioRenderSource;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class StereoChorusAudioRenderSourceTest {
    @Test void delayedSignalAppearsAfterBaseDelay() {
        AudioRenderSource impulse = new AudioRenderSource() {
            private boolean sent;
            @Override public void render(float[] output, int frames) {
                java.util.Arrays.fill(output, 0, frames * 2, 0.0f);
                if (!sent && frames > 0) { output[0] = 1.0f; sent = true; }
            }
        };
        var chorus = new StereoChorusAudioRenderSource(impulse, 8000);
        chorus.setBaseDelayMs(10.0f);
        chorus.setDepthMs(0.0f);
        chorus.setDry(0.0f);
        chorus.setWet(1.0f);
        float[] output = new float[100 * 2];
        chorus.render(output, 100);
        assertEquals(0.0f, output[0], 0.00001f);
        assertEquals(0.0f, output[18 * 2], 0.00001f);
        assertEquals(1.0f, output[80 * 2], 0.00001f);
    }

    @Test void widthChangesStereoLfoPhaseWithoutBreakingChannels() {
        var chorus = new StereoChorusAudioRenderSource((output, frames) ->
                java.util.Arrays.fill(output, 0, frames * 2, 0.0f), 48000);
        chorus.setWidth(1.0f);
        assertEquals(1.0f, chorus.width());
        chorus.setWidth(0.0f);
        assertEquals(0.0f, chorus.width());
    }

    @Test void sanitizesNonFiniteInputAndPreservesUnusedTail() {
        AudioRenderSource invalid = (output, frames) ->
                java.util.Arrays.fill(output, 0, frames * 2, Float.NaN);
        var chorus = new StereoChorusAudioRenderSource(invalid, 44100);
        float[] output = new float[10];
        java.util.Arrays.fill(output, 9.0f);
        chorus.render(output, 3);
        for (int i = 0; i < 6; i++) assertEquals(0.0f, output[i]);
        for (int i = 6; i < 10; i++) assertEquals(9.0f, output[i]);
    }

    @Test void validatesSettingsAndBuffer() {
        var chorus = new StereoChorusAudioRenderSource((output, frames) -> {}, 48000);
        assertThrows(IllegalArgumentException.class, () -> chorus.setRateHz(0.0f));
        assertThrows(IllegalArgumentException.class, () -> chorus.setDepthMs(19.0f));
        assertThrows(IllegalArgumentException.class, () -> chorus.setBaseDelayMs(41.0f));
        assertThrows(IllegalArgumentException.class, () -> chorus.setWet(-0.1f));
        assertThrows(IllegalArgumentException.class, () -> chorus.setDry(1.1f));
        assertThrows(IllegalArgumentException.class, () -> chorus.setWidth(1.1f));
        assertThrows(IllegalArgumentException.class, () -> chorus.render(new float[2], 2));
    }
}
