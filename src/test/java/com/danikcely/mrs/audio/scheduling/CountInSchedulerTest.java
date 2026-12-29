package com.danikcely.mrs.audio.scheduling;

import com.danikcely.mrs.core.time.TempoMap;
import com.danikcely.mrs.core.time.TimeSignatureMap;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CountInSchedulerTest {
    @Test void schedulesOneBarBeforeRecordingAndIncludesDownbeat() {
        var plan = CountInScheduler.schedule(1, 3840,
                TempoMap.constant(120), TimeSignatureMap.constant(4, 4), 48000);
        assertEquals(0, plan.startTick());
        assertEquals(3840, plan.recordingStartTick());
        assertEquals(96000, plan.recordingStartFrame());
        assertEquals(4, plan.clicks().size());
        assertTrue(plan.clicks().getFirst().downbeat());
        assertEquals(72000, plan.clicks().getLast().sampleFrame());
        assertEquals(96000, plan.countInFrames());
    }

    @Test void clampsCountInAtTimelineZero() {
        var plan = CountInScheduler.schedule(4, 960,
                TempoMap.constant(120), TimeSignatureMap.constant(4, 4), 48000);
        assertEquals(0, plan.startTick());
        assertEquals(1, plan.clicks().size());
        assertEquals(0, plan.clicks().getFirst().tick());
    }

    @Test void followsActiveSignatureAndTempoForRecordingStart() {
        var plan = CountInScheduler.schedule(1, 5760,
                TempoMap.constant(120), TimeSignatureMap.constant(3, 4), 48000);
        assertEquals(2880, plan.startTick());
        assertEquals(3, plan.clicks().size());
        assertEquals(144000, plan.recordingStartFrame());
    }

    @Test void rejectsInvalidCountInBarsAndRecordingTick() {
        assertThrows(IllegalArgumentException.class, () -> CountInScheduler.schedule(
                0, 960, TempoMap.constant(120), TimeSignatureMap.constant(4, 4), 48000));
        assertThrows(IllegalArgumentException.class, () -> CountInScheduler.schedule(
                17, 960, TempoMap.constant(120), TimeSignatureMap.constant(4, 4), 48000));
        assertThrows(IllegalArgumentException.class, () -> CountInScheduler.schedule(
                1, -1, TempoMap.constant(120), TimeSignatureMap.constant(4, 4), 48000));
    }
}
