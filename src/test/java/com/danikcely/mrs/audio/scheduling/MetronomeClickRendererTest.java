package com.danikcely.mrs.audio.scheduling;

import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class MetronomeClickRendererTest {
    @Test void rendersStereoTransientAtScheduledFrames() {
        var clicks = List.of(new MetronomeScheduler.Click(0, 0, 0, true),
                new MetronomeScheduler.Click(960, 24000, 1, false));
        float[] pcm = MetronomeClickRenderer.render(clicks, 48000, 30000);
        assertEquals(60000, pcm.length);
        assertEquals(0.0f, pcm[0], 0.000001f);
        assertEquals(pcm[200], pcm[201], 0.000001f);
        assertTrue(maxAbs(pcm, 2, 200) > 0.5f);
        assertTrue(maxAbs(pcm, 24000 * 2, pcm.length) > 0.3f);
    }

    @Test void clipsClicksAtBufferEndAndReturnsSilenceForEmptySchedule() {
        float[] empty = MetronomeClickRenderer.render(List.of(), 44100, 128);
        assertArrayEquals(new float[256], empty);
        float[] clipped = MetronomeClickRenderer.render(
                List.of(new MetronomeScheduler.Click(0, 126, 0, true)), 8000, 128);
        assertEquals(256, clipped.length);
        assertTrue(maxAbs(clipped, 0, clipped.length) > 0.1f);
        assertEquals(0.0f, clipped[0], 0.000001f);
    }

    @Test void rejectsInvalidRenderRangesAndSampleRates() {
        assertThrows(IllegalArgumentException.class,
                () -> MetronomeClickRenderer.render(List.of(), 1000, 10));
        assertThrows(IllegalArgumentException.class,
                () -> MetronomeClickRenderer.render(List.of(), 48000, -1));
        assertThrows(IllegalArgumentException.class,
                () -> MetronomeClickRenderer.render(List.of(), 48000, (long) Integer.MAX_VALUE));
    }

    private static float maxAbs(float[] samples, int from, int to) {
        float max = 0;
        for (int i = from; i < to; i++) max = Math.max(max, Math.abs(samples[i]));
        return max;
    }
}
