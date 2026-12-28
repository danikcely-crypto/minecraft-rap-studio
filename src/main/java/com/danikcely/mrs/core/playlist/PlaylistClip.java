package com.danikcely.mrs.core.playlist;

import java.util.Objects;
import java.util.UUID;

/** Arrangement instance referencing a source pattern or audio asset by UUID. */
public record PlaylistClip(UUID id, UUID sourceId, long startTick, long lengthTicks,
                           double gain, boolean muted) {
    public PlaylistClip {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(sourceId, "sourceId");
        if (startTick < 0 || lengthTicks <= 0) throw new IllegalArgumentException("Invalid clip position or length.");
        if (!Double.isFinite(gain) || gain < 0.0 || gain > 4.0)
            throw new IllegalArgumentException("Clip gain must be between 0 and 4.");
        Math.addExact(startTick, lengthTicks);
    }
    public long endTick() { return startTick + lengthTicks; }
}
