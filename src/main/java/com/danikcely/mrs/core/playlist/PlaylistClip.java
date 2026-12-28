package com.danikcely.mrs.core.playlist;

import java.util.Objects;
import java.util.UUID;

/**
 * Arrangement instance referencing a source pattern or audio asset by UUID.
 * sourceOffsetTicks identifies the first source tick used by this arrangement instance.
 * Fade durations are expressed in arrangement ticks and are rendered as linear gain ramps.
 */
public record PlaylistClip(UUID id, UUID sourceId, long startTick, long lengthTicks,
                           double gain, boolean muted, long sourceOffsetTicks,
                           long fadeInTicks, long fadeOutTicks) {
    /** Backwards-compatible constructor for clips created before source offsets were added. */
    public PlaylistClip(UUID id, UUID sourceId, long startTick, long lengthTicks, double gain, boolean muted) {
        this(id, sourceId, startTick, lengthTicks, gain, muted, 0, 0, 0);
    }

    /** Backwards-compatible constructor for clips created before fade controls were added. */
    public PlaylistClip(UUID id, UUID sourceId, long startTick, long lengthTicks,
                        double gain, boolean muted, long sourceOffsetTicks) {
        this(id, sourceId, startTick, lengthTicks, gain, muted, sourceOffsetTicks, 0, 0);
    }

    public PlaylistClip {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(sourceId, "sourceId");
        if (startTick < 0 || lengthTicks <= 0 || sourceOffsetTicks < 0
                || fadeInTicks < 0 || fadeOutTicks < 0)
            throw new IllegalArgumentException("Invalid clip position, source offset, length or fade.");
        if (!Double.isFinite(gain) || gain < 0.0 || gain > 4.0)
            throw new IllegalArgumentException("Clip gain must be between 0 and 4.");
        if (Math.addExact(fadeInTicks, fadeOutTicks) > lengthTicks)
            throw new IllegalArgumentException("Clip fade-in and fade-out cannot exceed its length.");
        Math.addExact(startTick, lengthTicks);
        Math.addExact(sourceOffsetTicks, lengthTicks);
    }

    public long endTick() { return Math.addExact(startTick, lengthTicks); }
}
