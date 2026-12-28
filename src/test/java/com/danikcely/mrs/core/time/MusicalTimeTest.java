package com.danikcely.mrs.core.time;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MusicalTimeTest {
    @Test void fourFourBarHas3840Ticks() { assertEquals(3840L, MusicalTime.ticksPerBar(4, 4)); }
    @Test void sixEightBarHas2880Ticks() { assertEquals(2880L, MusicalTime.ticksPerBar(6, 8)); }
    @Test void convertsFourBars() { assertEquals(15360L, MusicalTime.barsToTicks(4, 4, 4)); }
    @Test void rejectsInvalidDenominator() {
        assertThrows(IllegalArgumentException.class, () -> MusicalTime.ticksPerBeat(3));
    }
}
