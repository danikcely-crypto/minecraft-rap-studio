package com.danikcely.mrs.core.time;

import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class TempoMapTest {
    @Test void calculatesSecondsAcrossTempoChange() {
        var map = new TempoMap(List.of(new TempoChange(0, 120), new TempoChange(960, 60)));
        assertEquals(1.5, map.secondsBetween(0, 1920), 0.00001);
    }
    @Test void rejectsMapWithoutZeroTempo() {
        assertThrows(IllegalArgumentException.class,
                () -> new TempoMap(List.of(new TempoChange(960, 120))));
    }
    @Test void reportsTempoAtTick() {
        var map = new TempoMap(List.of(new TempoChange(0, 120), new TempoChange(3840, 140)));
        assertEquals(120, map.bpmAt(3839));
        assertEquals(140, map.bpmAt(3840));
    }
}
