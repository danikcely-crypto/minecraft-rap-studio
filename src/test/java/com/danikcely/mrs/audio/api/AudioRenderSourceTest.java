package com.danikcely.mrs.audio.api;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AudioRenderSourceTest {
    @Test void lambdaSourcesRemainSupportedAndDefaultToNotFinished() {
        AudioRenderSource source = (output, frames) -> java.util.Arrays.fill(output, 0, frames * 2, 0.25f);
        float[] output = new float[4];
        source.render(output, 2);
        assertArrayEquals(new float[]{0.25f, 0.25f, 0.25f, 0.25f}, output);
        assertFalse(source.isFinished());
    }

    @Test void transportCanSignalCompletionWithoutChangingFunctionalContract() {
        PcmCompletionSource source = new PcmCompletionSource();
        assertFalse(source.isFinished());
        source.finish();
        assertTrue(source.isFinished());
    }

    private static final class PcmCompletionSource implements AudioRenderSource {
        private boolean finished;
        @Override public void render(float[] output, int frames) {}
        @Override public boolean isFinished() { return finished; }
        void finish() { finished = true; }
    }
}
