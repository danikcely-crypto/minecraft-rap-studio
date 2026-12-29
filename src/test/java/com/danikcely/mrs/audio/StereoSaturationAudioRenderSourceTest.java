package com.danikcely.mrs.audio;

import com.danikcely.mrs.audio.api.AudioRenderSource;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class StereoSaturationAudioRenderSourceTest {
    @Test void zeroDriveAndZeroBiasRemainTransparent() {
        var saturation = new StereoSaturationAudioRenderSource(constant(0.25f, -0.5f));
        float[] output = new float[128];
        saturation.render(output, 64);
        assertEquals(0.25f, output[0], 0.00001f);
        assertEquals(-0.5f, output[1], 0.00001f);
    }

    @Test void driveSoftClipsLoudSignal() {
        var saturation = new StereoSaturationAudioRenderSource(constant(1.0f, -1.0f));
        saturation.setDriveDb(24.0f);
        float[] output = new float[128];
        saturation.render(output, 64);
        assertTrue(output[0] < 1.0f && output[0] > 0.8f);
        assertEquals(-output[0], output[1], 0.00001f);
    }

    @Test void wetDryAndOutputTrimAreApplied() {
        var saturation = new StereoSaturationAudioRenderSource(constant(0.2f, 0.2f));
        saturation.setMix(0.0f);
        saturation.setOutputDb(-6.0f);
        float[] output = new float[2];
        saturation.render(output, 1);
        assertEquals(0.2f * (float) Math.pow(10.0, -6.0 / 20.0), output[0], 0.00001f);
    }

    @Test void sanitizesNonFiniteInputAndValidatesParameters() {
        AudioRenderSource invalid = (output, frames) ->
                java.util.Arrays.fill(output, 0, frames * 2, Float.NaN);
        var saturation = new StereoSaturationAudioRenderSource(invalid);
        float[] output = new float[4];
        saturation.render(output, 2);
        for (float sample : output) assertEquals(0.0f, sample);
        assertThrows(IllegalArgumentException.class, () -> saturation.setDriveDb(37.0f));
        assertThrows(IllegalArgumentException.class, () -> saturation.setMix(-0.1f));
        assertThrows(IllegalArgumentException.class, () -> saturation.setOutputDb(25.0f));
        assertThrows(IllegalArgumentException.class, () -> saturation.setBias(0.6f));
        assertThrows(IllegalArgumentException.class, () -> saturation.render(new float[2], 2));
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
