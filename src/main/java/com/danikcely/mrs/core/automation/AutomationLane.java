package com.danikcely.mrs.core.automation;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Immutable automation for a parameter identified by a stable target key. */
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

    /** Inserts or replaces the point at the same tick. */
    public AutomationLane withPoint(AutomationPoint point) {
        Objects.requireNonNull(point, "point");
        List<AutomationPoint> updated = new ArrayList<>(points);
        updated.removeIf(existing -> existing.tick() == point.tick());
        updated.add(point);
        return new AutomationLane(id, name, targetKey, curve, updated);
    }

    public AutomationLane withoutPoint(long tick) {
        if (tick < 0) throw new IllegalArgumentException("Automation tick cannot be negative.");
        return new AutomationLane(id, name, targetKey, curve,
                points.stream().filter(point -> point.tick() != tick).toList());
    }

    /** Moves an existing point; collisions replace the destination point. */
    public AutomationLane movePoint(long fromTick, long toTick) {
        if (toTick < 0) throw new IllegalArgumentException("Automation tick cannot be negative.");
        AutomationPoint moving = points.stream().filter(point -> point.tick() == fromTick)
                .findFirst().orElseThrow(() -> new IllegalArgumentException("No automation point at source tick."));
        return withoutPoint(fromTick).withPoint(new AutomationPoint(toTick, moving.value()));
    }

    public AutomationLane withCurve(CurveType newCurve) {
        return new AutomationLane(id, name, targetKey, newCurve, points);
    }
}
