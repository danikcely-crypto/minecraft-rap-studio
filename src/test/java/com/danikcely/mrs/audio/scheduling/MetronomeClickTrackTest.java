package com.danikcely.mrs.audio.scheduling;

import com.danikcely.mrs.core.time.TempoMap;
import com.danikcely.mrs.core.time.TimeSignatureMap;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MetronomeClickTrackTest {
    @Test void streamsCountInInChunksWithoutChangingRenderedAudio() {
        var plan = CountInScheduler.schedule(1, 3840,
                TempoMap.constant(120), TimeSignatureMap.constant(4, 4), 48000);
        var track = new MetronomeClickTrack(plan, 48000);
        assertEquals(96000, track.frameCount());
        assertFalse(track.isFinished());

        float[] first = new float[4096 * 2];
        track.render(first, 4096);
        assertEquals(4096, track.positionFrames());
        assertFalse(track.isFinished());

        float[] rest = new float[(96000 - 4096) * 2];
        track.render(rest, rest.length / 2);
        assertTrue(track.isFinished());
        assertEquals(96000, track.positionFrames());

        float[] afterEnd = new float[64];
        track.render(afterEnd, 32);
        assertArrayEquals(new float[64], afterEnd);
    }

    @Test void chunkedOutputMatchesSingleRender() {
        var plan = CountInScheduler.schedule(1, 3840,
                TempoMap.constant(120), TimeSignatureMap.constant(4, 4), 48000);
        float[] expected = MetronomeClickRenderer.render(plan.clicks(), 48000, 96000);
        var track = new MetronomeClickTrack(plan, 48000);
        float[] actual = new float[expected.length];
        int offset = 0;
        while (offset < expected.length / 2) {
            int frames = Math.min(997, expected.length / 2 - offset);
            float[] chunk = new float[frames * 2];
            track.render(chunk, frames);
            System.arraycopy(chunk, 0, actual, offset * 2, chunk.length);
            offset += frames;
        }
        assertArrayEquals(expected, actual);
    }

    @Test void emptyCountInFinishesImmediatelyAndValidatesBuffers() {
        var plan = CountInScheduler.schedule(1, 0,
                TempoMap.constant(120), TimeSignatureMap.constant(4, 4), 48000);
        var track = new MetronomeClickTrack(plan, 48000);
        assertEquals(0, track.frameCount());
        assertTrue(track.isFinished());
        assertThrows(IllegalArgumentException.class, () -> track.render(new float[2], 2));
        assertThrows(IllegalArgumentException.class, () -> new MetronomeClickTrack(plan, 1000));
    }
}
