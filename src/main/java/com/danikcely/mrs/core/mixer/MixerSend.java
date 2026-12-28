package com.danikcely.mrs.core.mixer;

import java.util.Objects;
import java.util.UUID;

/** Send level is linear amplitude from 0.0 (silent) to 1.0 (unity). */
public record MixerSend(UUID targetChannelId, double level, boolean preFader) {
    public MixerSend {
        Objects.requireNonNull(targetChannelId, "targetChannelId");
        if (!Double.isFinite(level) || level < 0.0 || level > 1.0)
            throw new IllegalArgumentException("Send level must be between 0 and 1.");
    }
}
