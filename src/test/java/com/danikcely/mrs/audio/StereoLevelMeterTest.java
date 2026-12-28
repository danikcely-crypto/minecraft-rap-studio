package com.danikcely.mrs.audio;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class StereoLevelMeterTest {
    @Test void measuresIndependentStereoPeakAndRmsAndDetectsClipping() {
        StereoLevelMeter meter = new StereoLevelMeter(8000, 0.1, 18.0);
        StereoLevelMeter.Snapshot snapshot = meter.process(new float[]{
                0.5f, -0.25f,
                -1.5f, 0.75f
        }, 2);

        assertEquals(1.5, snapshot.leftPeak(), 0.00001);
        assertEquals(0.75, snapshot.rightPeak(), 0.00001);
        assertEquals(Math.sqrt((0.25 + 2.25) / 2.0), snapshot.leftRms(), 0.00001);
        assertEquals(Math.sqrt((0.0625 + 0.5625) / 2.0), snapshot.rightRms(), 0.00001);
        assertTrue(snapshot.clipping());
        assertEquals(2, snapshot.framesAnalyzed());
    }

    @Test void peakHoldWaitsBeforeDecayingAndThenReleasesInDecibels() {
        StereoLevelMeter meter = new StereoLevelMeter(8000, 0.01, 20.0);
        meter.process(new float[]{1.0f, 0.5f}, 1);
        meter.process(new float[80], 40);
        assertEquals(1.0, meter.snapshot().leftPeakHold(), 0.00001);
        meter.process(new float[82], 41);
        meter.process(new float[2], 1);
        assertTrue(meter.snapshot().leftPeakHold() < 1.0);
        assertTrue(meter.snapshot().leftPeakHold() > 0.8);
    }

    @Test void rejectsInvalidBuffersAndNonFiniteSamples() {
        StereoLevelMeter meter = new StereoLevelMeter(44100, 0.5, 18.0);
        assertThrows(IllegalArgumentException.class, () -> meter.process(new float[1], 1));
        assertThrows(IllegalArgumentException.class, () -> meter.process(new float[]{Float.NaN, 0}, 1));
        assertThrows(IllegalArgumentException.class, () -> new StereoLevelMeter(1000, 0.5, 18.0));
    }
}
