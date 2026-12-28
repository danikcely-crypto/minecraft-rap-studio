package com.danikcely.mrs.core.time;

import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class TimeSignatureMapTest {
    @Test void calculatesBarsForCommonAndCompoundSignatures() {
        var map = TimeSignatureMap.constant(4, 4);
        assertEquals(3840, map.ticksPerBarAt(0));
        assertEquals(2880, TimeSignatureMap.constant(6, 8).ticksPerBarAt(0));
    }

    @Test void resolvesChangesAtTheirExactTick() {
        var map = new TimeSignatureMap(List.of(
                new TimeSignatureChange(0, 4, 4),
                new TimeSignatureChange(7680, 3, 4)));
        assertEquals(4, map.signatureAt(7679).numerator());
        assertEquals(3, map.signatureAt(7680).numerator());
        assertEquals(2880, map.ticksPerBarAt(7680));
    }

    @Test void findsBarStartAndNextBoundaryFromSignatureAnchor() {
        var map = new TimeSignatureMap(List.of(
                new TimeSignatureChange(0, 4, 4),
                new TimeSignatureChange(7680, 3, 4)));
        assertEquals(3840, map.barStartTickAt(7000));
        assertEquals(10560, map.barStartTickAt(11000));
        assertEquals(13440, map.nextBarTick(11000));
        assertEquals(7680, map.nextBarTick(7680));
    }

    @Test void nextBarStopsAtAnEarlierSignatureChange() {
        var map = new TimeSignatureMap(List.of(
                new TimeSignatureChange(0, 4, 4),
                new TimeSignatureChange(2000, 3, 4)));
        assertEquals(2000, map.nextBarTick(1000));
    }

    @Test void editsChangesImmutably() {
        var original = TimeSignatureMap.constant(4, 4);
        var changed = original.withChange(new TimeSignatureChange(3840, 7, 8));
        assertEquals(7, changed.signatureAt(3840).numerator());
        assertEquals(1, original.changes().size());
        assertEquals(1, changed.withoutChange(3840).changes().size());
    }

    @Test void validatesInitialChangeAndDuplicateTicks() {
        assertThrows(IllegalArgumentException.class, () -> new TimeSignatureMap(
                List.of(new TimeSignatureChange(960, 4, 4))));
        assertThrows(IllegalArgumentException.class, () -> new TimeSignatureMap(List.of(
                new TimeSignatureChange(0, 4, 4), new TimeSignatureChange(0, 3, 4))));
        assertThrows(IllegalArgumentException.class, () -> TimeSignatureMap.constant(4, 4).withoutChange(0));
    }
}
