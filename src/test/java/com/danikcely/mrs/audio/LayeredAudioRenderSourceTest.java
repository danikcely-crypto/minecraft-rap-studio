package com.danikcely.mrs.audio;

import com.danikcely.mrs.audio.api.AudioRenderSource;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class LayeredAudioRenderSourceTest {
    @Test void sumsStereoSourcesAndLimitsOutput() {
        AudioRenderSource loudA = constant(0.8f, false);
        AudioRenderSource loudB = constant(0.7f, false);
        var mixer = new LayeredAudioRenderSource(List.of(loudA, loudB), 64);
        float[] output = new float[32];
        mixer.render(output, 16);
        for (float sample : output) assertEquals(1.0f, sample, 0.000001f);
        assertFalse(mixer.isFinished());
        assertEquals(2, mixer.sourceCount());
    }

    @Test void ignoresFinishedSourcesAndClearsUnusedOutputTail() {
        AudioRenderSource finished = new AudioRenderSource() {
            @Override public void render(float[] output, int frames) { fail("Finished source must not render."); }
            @Override public boolean isFinished() { return true; }
        };
        var mixer = new LayeredAudioRenderSource(List.of(finished, constant(-0.25f, false)), 8);
        float[] output = new float[20];
        java.util.Arrays.fill(output, 99.0f);
        mixer.render(output, 6);
        for (int i = 0; i < 12; i++) assertEquals(-0.25f, output[i], 0.000001f);
        for (int i = 12; i < output.length; i++) assertEquals(99.0f, output[i]);
    }

    @Test void reportsFinishedOnlyWhenEveryChildIsFinished() {
        var first = new FiniteSource(2);
        var second = new FiniteSource(4);
        var mixer = new LayeredAudioRenderSource(List.of(first, second), 8);
        float[] output = new float[16];
        mixer.render(output, 2);
        assertFalse(mixer.isFinished());
        mixer.render(output, 2);
        assertTrue(mixer.isFinished());
    }

    @Test void validatesBlockSizeAndOutputCapacity() {
        assertThrows(IllegalArgumentException.class, () -> new LayeredAudioRenderSource(List.of(), 0));
        var mixer = new LayeredAudioRenderSource(List.of(), 4);
        assertThrows(IllegalArgumentException.class, () -> mixer.render(new float[2], 2));
        assertThrows(IllegalArgumentException.class, () -> mixer.render(new float[16], 5));
    }

    private static AudioRenderSource constant(float value, boolean finished) {
        return new AudioRenderSource() {
            @Override public void render(float[] output, int frames) {
                for (int i = 0; i < frames * 2; i++) output[i] = value;
            }
            @Override public boolean isFinished() { return finished; }
        };
    }

    private static final class FiniteSource implements AudioRenderSource {
        private int remaining;
        FiniteSource(int frames) { remaining = frames; }
        @Override public void render(float[] output, int frames) {
            int count = Math.min(remaining, frames);
            java.util.Arrays.fill(output, 0, count * 2, 0.1f);
            remaining -= count;
        }
        @Override public boolean isFinished() { return remaining == 0; }
    }
}
