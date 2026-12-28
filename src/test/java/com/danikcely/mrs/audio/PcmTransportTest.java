package com.danikcely.mrs.audio;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PcmTransportTest {
    @Test void playsRenderedPcmAndStopsAtEnd() {
        PcmTransport transport = new PcmTransport(new float[]{1, -1, 0.5f, -0.5f});
        transport.play();
        float[] output = new float[6];
        transport.render(output, 3);
        assertArrayEquals(new float[]{1, -1, 0.5f, -0.5f, 0, 0}, output);
        assertEquals(2, transport.positionFrames());
        assertTrue(transport.isFinished());
        assertFalse(transport.isPlaying());
    }

    @Test void pauseHoldsPlayheadAndProducesSilence() {
        PcmTransport transport = new PcmTransport(new float[]{0.25f, -0.25f, 0.5f, -0.5f});
        transport.play();
        float[] first = new float[2];
        transport.render(first, 1);
        transport.pause();
        float[] paused = new float[2];
        transport.render(paused, 1);
        assertArrayEquals(new float[]{0, 0}, paused);
        assertEquals(1, transport.positionFrames());
    }

    @Test void seekAndStopResetPosition() {
        PcmTransport transport = new PcmTransport(new float[]{0.1f, 0.1f, 0.2f, 0.2f, 0.3f, 0.3f});
        transport.seek(2);
        assertEquals(2, transport.positionFrames());
        transport.play();
        float[] output = new float[2];
        transport.render(output, 1);
        assertArrayEquals(new float[]{0.3f, 0.3f}, output);
        transport.stop();
        assertEquals(0, transport.positionFrames());
        assertFalse(transport.isPlaying());
    }

    @Test void rejectsInvalidSeekAndOddStereoBuffers() {
        assertThrows(IllegalArgumentException.class, () -> new PcmTransport(new float[]{1}));
        PcmTransport transport = new PcmTransport(new float[]{0, 0});
        assertThrows(IllegalArgumentException.class, () -> transport.seek(2));
        assertThrows(IllegalArgumentException.class, () -> transport.render(new float[1], 1));
    }

    @Test void publishesStereoMeterLevelsForRenderedAudio() {
        PcmTransport transport = new PcmTransport(new float[]{0.5f, -0.25f, 1.25f, 0.75f}, 8000);
        transport.play();
        transport.render(new float[4], 2);
        var levels = transport.levels();
        assertEquals(1.25, levels.leftPeak(), 0.00001);
        assertEquals(0.75, levels.rightPeak(), 0.00001);
        assertTrue(levels.clipping());
        assertEquals(2, levels.framesAnalyzed());
    }
    @Test void loopRegionWrapsAtItsExclusiveEndAndCanBeCleared() {
        PcmTransport transport = new PcmTransport(new float[]{
                0.1f, 0.1f, 0.2f, 0.2f, 0.3f, 0.3f, 0.4f, 0.4f
        }, 8000);
        transport.setLoopRegion(1, 3);
        assertTrue(transport.isLoopEnabled());
        transport.play();
        float[] output = new float[10];
        transport.render(output, 5);
        assertArrayEquals(new float[]{
                0.2f, 0.2f, 0.3f, 0.3f, 0.2f, 0.2f, 0.3f, 0.3f, 0.2f, 0.2f
        }, output);
        assertEquals(2, transport.positionFrames());
        assertFalse(transport.isFinished());
        transport.clearLoopRegion();
        assertFalse(transport.isLoopEnabled());
        float[] tail = new float[4];
        transport.render(tail, 2);
        assertArrayEquals(new float[]{0.3f, 0.3f, 0.4f, 0.4f}, tail);
        assertTrue(transport.isFinished());
        assertFalse(transport.isPlaying());
    }

    @Test void loopRegionValidatesBoundsAndPlayStartsAtLoopStart() {
        PcmTransport transport = new PcmTransport(new float[12], 8000);
        assertThrows(IllegalArgumentException.class, () -> transport.setLoopRegion(0, 0));
        assertThrows(IllegalArgumentException.class, () -> transport.setLoopRegion(-1, 2));
        assertThrows(IllegalArgumentException.class, () -> transport.setLoopRegion(1, 7));
        transport.seek(2);
        transport.setLoopRegion(4, 6);
        assertEquals(4, transport.positionFrames());
        transport.play();
        float[] output = new float[2];
        transport.render(output, 1);
        assertEquals(5, transport.positionFrames());
    }
    @Test void restartAfterEndStartsFromBeginning() {
        PcmTransport transport = new PcmTransport(new float[]{0.75f, -0.75f});
        transport.play();
        transport.render(new float[2], 1);
        assertTrue(transport.isFinished());
        transport.play();
        float[] output = new float[2];
        transport.render(output, 1);
        assertArrayEquals(new float[]{0.75f, -0.75f}, output);
    }
}
