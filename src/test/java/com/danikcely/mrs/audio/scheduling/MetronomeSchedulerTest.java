package com.danikcely.mrs.audio.scheduling;

import com.danikcely.mrs.core.time.TempoMap;
import com.danikcely.mrs.core.time.TimeSignatureMap;
import com.danikcely.mrs.core.time.TempoChange;
import com.danikcely.mrs.core.time.TimeSignatureChange;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class MetronomeSchedulerTest {
    @Test void schedulesQuarterNoteClicksAndBarAccents() {
        var clicks = MetronomeScheduler.schedule(0, 4L * 960,
                TempoMap.constant(120), TimeSignatureMap.constant(4, 4), 48000);
        assertEquals(4, clicks.size());
        assertEquals(List.of(0L, 24000L, 48000L, 72000L),
                clicks.stream().map(MetronomeScheduler.Click::sampleFrame).toList());
        assertTrue(clicks.get(0).downbeat());
        assertFalse(clicks.get(1).downbeat());
        assertEquals(3, clicks.get(3).beatInBar());
    }

    @Test void followsTempoAndSignatureChanges() {
        var tempo = new TempoMap(List.of(new TempoChange(0, 120), new TempoChange(1920, 60)));
        var signatures = new TimeSignatureMap(List.of(
                new TimeSignatureChange(0, 4, 4), new TimeSignatureChange(3840, 3, 4)));
        var clicks = MetronomeScheduler.schedule(0, 6720, tempo, signatures, 48000);
        assertEquals(7, clicks.size());
        assertEquals(288000L, clicks.get(4).sampleFrame());
        assertTrue(clicks.get(4).downbeat());
        assertEquals(0, clicks.get(4).beatInBar());
        assertEquals(1, clicks.get(5).beatInBar());
    }

    @Test void rangeIsHalfOpenAndEmptyRangesReturnNoClicks() {
        assertTrue(MetronomeScheduler.schedule(960, 960, TempoMap.constant(120),
                TimeSignatureMap.constant(4, 4), 48000).isEmpty());
        var clicks = MetronomeScheduler.schedule(960, 1920, TempoMap.constant(120),
                TimeSignatureMap.constant(4, 4), 48000);
        assertEquals(1, clicks.size());
        assertEquals(960, clicks.getFirst().tick());
    }

    @Test void rejectsInvalidArguments() {
        assertThrows(IllegalArgumentException.class, () -> MetronomeScheduler.schedule(
                -1, 960, TempoMap.constant(120), TimeSignatureMap.constant(4, 4), 48000));
        assertThrows(IllegalArgumentException.class, () -> MetronomeScheduler.schedule(
                0, 960, TempoMap.constant(120), TimeSignatureMap.constant(4, 4), 1000));
    }
}
