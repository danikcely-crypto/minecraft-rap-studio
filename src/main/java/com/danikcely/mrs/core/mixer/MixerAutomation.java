package com.danikcely.mrs.core.mixer;

import java.util.Objects;
import java.util.UUID;

/** Stable target-key helpers for mixer automation lanes. */
public final class MixerAutomation {
    private MixerAutomation() {}

    public enum Parameter {
        VOLUME("volume"),
        PAN("pan");

        private final String key;
        Parameter(String key) { this.key = key; }
    }

    /** Returns the canonical automation target key for a mixer channel parameter. */
    public static String targetKey(UUID channelId, Parameter parameter) {
        Objects.requireNonNull(channelId, "channelId");
        Objects.requireNonNull(parameter, "parameter");
        return "mixer:" + channelId + ":" + parameter.key;
    }
}
