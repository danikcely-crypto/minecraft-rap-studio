package com.danikcely.mrs.audio;

import com.danikcely.mrs.audio.api.AudioRenderSource;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class StereoGainAudioRenderSourceTest {
    @Test void appliesGainToStereoSamples() {
        var stage = new StereoGainAudioRenderSource(constant(0.5f));
        stage.setGain(0.5f);
        float[] out = new float[512];
        stage.render(out, 256);
        assertEquals(0.25f, out[510], 0.00001f);
        assertEquals(0.25f, out[511], 0.00001f);
    }

    @Test void pansToLeftAndRight() {
        var left = new StereoGainAudioRenderSource(constant(1.0f));
        left.setPan(-1.0f);
        float[] out = new float[512];
        left.render(out, 256);
        assertEquals(1.0f, out[510], 0.00001f);
        assertEquals(0.0f, out[511], 0.00001f);

        var right = new StereoGainAudioRenderSource(constant(1.0f));
        right.setPan(1.0f);
        right.render(out, 256);
        assertEquals(0.0f, out[510], 0.00001f);
        assertEquals(1.0f, out[511], 0.00001f);
    }

    @Test void muteRampsToSilenceAndCanBeReadBack() {
        var stage = new StereoGainAudioRenderSource(constant(0.75f));
        stage.setMuted(true);
        float[] out = new float[512];
        stage.render(out, 256);
        assertEquals(0.0f, out[510], 0.00001f);
        assertEquals(0.0f, out[511], 0.00001f);
        assertTrue(stage.isMuted());
    }

    @Test void parameterChangesAreRampedAcrossSmallBlocks() {
        var stage = new StereoGainAudioRenderSource(constant(1.0f));
        stage.setGain(0.0f);
        float[] first = new float[32];
        stage.render(first, 16);
        assertTrue(first[0] > first[30]);
        assertEquals(0.0f, first[30], 0.00001f);
    }

    @Test void validatesParametersAndBuffer() {
        var stage = new StereoGainAudioRenderSource(constant(1.0f));
        assertThrows(IllegalArgumentException.class, () -> stage.setGain(Float.NaN));
        assertThrows(IllegalArgumentException.class, () -> stage.setGain(4.1f));
        assertThrows(IllegalArgumentException.class, () -> stage.setPan(-1.1f));
        assertThrows(IllegalArgumentException.class, () -> stage.render(new float[2], 2));
    }

    private static AudioRenderSource constant(float value) {
        return (output, frames) -> {
            for (int i = 0; i < frames * 2; i++) output[i] = value;
        };
    }
}
