package com.danikcely.mrs.core.project;

import java.util.Objects;
import java.util.UUID;

public record Clip(UUID id, String name, long startTick, long lengthTicks) {
    public Clip {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(name, "name");
        if (name.isBlank()) throw new IllegalArgumentException("Clip name cannot be blank.");
        if (startTick < 0) throw new IllegalArgumentException("Clip start cannot be negative.");
        if (lengthTicks <= 0) throw new IllegalArgumentException("Clip length must be positive.");
    }
    public long endTick() { return Math.addExact(startTick, lengthTicks); }
}
