package com.danikcely.mrs.core.automation;

public record AutomationPoint(long tick, double value) {
    public AutomationPoint {
        if (tick < 0) throw new IllegalArgumentException("Automation tick cannot be negative.");
        if (!Double.isFinite(value)) throw new IllegalArgumentException("Automation value must be finite.");
    }
}
