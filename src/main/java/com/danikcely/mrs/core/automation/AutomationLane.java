package com.danikcely.mrs.core.automation;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Automation for a parameter identified by a stable target key. */
public record AutomationLane(UUID id, String name, String targetKey, CurveType curve,
                             List<AutomationPoint> points) {
    public AutomationLane {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(targetKey, "targetKey");
        Objects.requireNonNull(curve, "curve");
        Objects.requireNonNull(points, "points");
        if (name.isBlank() || targetKey.isBlank()) throw new IllegalArgumentException("Name and target key are required.");
        points = points.stream().sorted(Comparator.comparingLong(AutomationPoint::tick)).toList();
        for (int i = 1; i < points.size(); i++) {
            if (points.get(i - 1).tick() == points.get(i).tick())
                throw new IllegalArgumentException("Automation point ticks must be unique.");
        }
    }

    /** Returns the value at tick, holding endpoints outside the point range. */
    public double valueAt(long tick) {
        if (points.isEmpty()) return 0.0;
        if (tick <= points.getFirst().tick()) return points.getFirst().value();
        if (tick >= points.getLast().tick()) return points.getLast().value();
        for (int i = 1; i < points.size(); i++) {
            AutomationPoint right = points.get(i);
            AutomationPoint left = points.get(i - 1);
            if (tick <= right.tick()) {
                if (curve == CurveType.STEP) return left.value();
                double t = (double) (tick - left.tick()) / (right.tick() - left.tick());
                t = switch (curve) {
                    case EXPONENTIAL -> t * t;
                    case LOGARITHMIC -> Math.sqrt(t);
                    default -> t;
                };
                return left.value() + (right.value() - left.value()) * t;
            }
        }
        return points.getLast().value();
    }
}
