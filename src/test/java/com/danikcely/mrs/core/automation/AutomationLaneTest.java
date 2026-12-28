package com.danikcely.mrs.core.automation;

import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class AutomationLaneTest {
    private AutomationLane lane(CurveType curve, AutomationPoint... points) {
        return new AutomationLane(UUID.randomUUID(), "Volume", "track.1.volume", curve, List.of(points));
    }

    @Test void linearlyInterpolatesBetweenPoints() {
        assertEquals(0.5, lane(CurveType.LINEAR, new AutomationPoint(0, 0), new AutomationPoint(100, 1)).valueAt(50), 0.00001);
    }

    @Test void stepCurveHoldsPreviousValue() {
        var lane = lane(CurveType.STEP, new AutomationPoint(0, 0), new AutomationPoint(100, 1));
        assertEquals(0, lane.valueAt(99));
        assertEquals(1, lane.valueAt(100));
    }

    @Test void exponentialAndLogarithmicCurvesUseDistinctEasing() {
        var exponential = lane(CurveType.EXPONENTIAL, new AutomationPoint(0, 0), new AutomationPoint(100, 1));
        var logarithmic = lane(CurveType.LOGARITHMIC, new AutomationPoint(0, 0), new AutomationPoint(100, 1));
        assertEquals(0.25, exponential.valueAt(50), 0.00001);
        assertEquals(Math.sqrt(0.5), logarithmic.valueAt(50), 0.00001);
    }

    @Test void sortsPointsAndHoldsEndpointValues() {
        var lane = lane(CurveType.LINEAR, new AutomationPoint(100, 1), new AutomationPoint(0, 0));
        assertEquals(0, lane.valueAt(-10));
        assertEquals(1, lane.valueAt(1000));
        assertEquals(0, lane.points().getFirst().tick());
    }

    @Test void withPointReplacesAtSameTickAndKeepsSortedOrder() {
        var updated = lane(CurveType.LINEAR, new AutomationPoint(0, 0), new AutomationPoint(100, 1))
                .withPoint(new AutomationPoint(100, 0.75)).withPoint(new AutomationPoint(50, 0.25));
        assertEquals(3, updated.points().size());
        assertEquals(0.75, updated.valueAt(100));
        assertEquals(0.25, updated.valueAt(50));
    }

    @Test void removeAndMovePointAreImmutable() {
        var original = lane(CurveType.LINEAR, new AutomationPoint(0, 0), new AutomationPoint(100, 1));
        var moved = original.movePoint(100, 200);
        assertEquals(1, original.points().size() == 2 ? original.valueAt(100) : -1);
        assertEquals(0.5, moved.valueAt(100), 0.00001);
        assertEquals(1, moved.valueAt(200));
        assertEquals(1, moved.withoutPoint(200).points().size());
    }

    @Test void rejectsDuplicateTicksAndNegativeMoves() {
        assertThrows(IllegalArgumentException.class, () -> lane(CurveType.LINEAR,
                new AutomationPoint(10, 0), new AutomationPoint(10, 1)));
        var lane = lane(CurveType.LINEAR, new AutomationPoint(0, 0));
        assertThrows(IllegalArgumentException.class, () -> lane.movePoint(0, -1));
    }

    @Test void emptyLaneReturnsZeroAndSinglePointHoldsAcrossTimeline() {
        var empty = lane(CurveType.LINEAR);
        assertEquals(0.0, empty.valueAt(100));
        var single = lane(CurveType.LINEAR, new AutomationPoint(40, 0.65));
        assertEquals(0.65, single.valueAt(-100));
        assertEquals(0.65, single.valueAt(40));
        assertEquals(0.65, single.valueAt(10000));
    }

    @Test void movingPointOntoOccupiedTickReplacesDestination() {
        var original = lane(CurveType.LINEAR, new AutomationPoint(0, 0.1),
                new AutomationPoint(100, 0.5), new AutomationPoint(200, 1.0));
        var moved = original.movePoint(100, 200);
        assertEquals(2, moved.points().size());
        assertEquals(0.5, moved.valueAt(200));
        assertEquals(3, original.points().size());
    }

    @Test void curveChangesPreservePointsAndOriginalLane() {
        var original = lane(CurveType.LINEAR, new AutomationPoint(0, 0), new AutomationPoint(100, 1));
        var changed = original.withCurve(CurveType.STEP);
        assertEquals(CurveType.STEP, changed.curve());
        assertEquals(original.points(), changed.points());
        assertEquals(0.0, changed.valueAt(50));
        assertEquals(0.5, original.valueAt(50));
    }

    @Test void constructorDefensivelyCopiesAndExposesImmutablePointList() {
        var points = new java.util.ArrayList<>(List.of(new AutomationPoint(0, 0.2)));
        var lane = new AutomationLane(UUID.randomUUID(), "Gain", "track.gain", CurveType.STEP, points);
        points.add(new AutomationPoint(100, 0.8));
        assertEquals(1, lane.points().size());
        assertThrows(UnsupportedOperationException.class, () -> lane.points().clear());
    }

    @Test void rejectsBlankNamesAndTargetKeys() {
        assertThrows(IllegalArgumentException.class, () -> new AutomationLane(
                UUID.randomUUID(), " ", "track.gain", CurveType.LINEAR, List.of()));
        assertThrows(IllegalArgumentException.class, () -> new AutomationLane(
                UUID.randomUUID(), "Gain", " ", CurveType.LINEAR, List.of()));
    }

}
