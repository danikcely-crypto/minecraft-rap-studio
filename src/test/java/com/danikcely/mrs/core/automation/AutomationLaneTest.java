package com.danikcely.mrs.core.automation;

import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class AutomationLaneTest {
    @Test void linearlyInterpolatesBetweenPoints() {
        var lane = new AutomationLane(UUID.randomUUID(), "Volume", "track.1.volume", CurveType.LINEAR,
                List.of(new AutomationPoint(0, 0), new AutomationPoint(100, 1)));
        assertEquals(0.5, lane.valueAt(50), 0.00001);
    }
    @Test void stepCurveHoldsPreviousValue() {
        var lane = new AutomationLane(UUID.randomUUID(), "Mute", "track.1.mute", CurveType.STEP,
                List.of(new AutomationPoint(0, 0), new AutomationPoint(100, 1)));
        assertEquals(0, lane.valueAt(99));
        assertEquals(1, lane.valueAt(100));
    }
}
