package com.danikcely.mrs.core.mixer;

import java.util.Objects;

/**
 * Idempotent starter chains for common recording workflows.
 * Existing user effects are never replaced or reordered.
 */
public final class MixerEffectPresets {
    private MixerEffectPresets() {}

    /**
     * Adds only missing effects to a channel, in a conservative rap-vocal signal order:
     * gate, low-mid cleanup EQ, compressor, de-esser, then light saturation.
     */
    public static MixerChannel addVocalChain(MixerChannel channel) {
        Objects.requireNonNull(channel, "channel");
        MixerChannel updated = channel;
        if (!hasType(updated, MixerEffect.Type.GATE))
            updated = updated.withEffect(MixerEffect.gate(-48.0, 4.0, 3.0, 180.0, 1.0));
        if (!hasType(updated, MixerEffect.Type.EQ))
            updated = updated.withEffect(MixerEffect.eq(240.0, -2.0, 1.0));
        if (!hasType(updated, MixerEffect.Type.COMPRESSOR))
            updated = updated.withEffect(MixerEffect.compressor(-18.0, 3.2, 110.0, 1.0));
        if (!hasType(updated, MixerEffect.Type.DE_ESSER))
            updated = updated.withEffect(MixerEffect.deEsser(6500.0, -30.0, 9.0, 90.0, 1.0));
        if (!hasType(updated, MixerEffect.Type.SATURATION))
            updated = updated.withEffect(MixerEffect.saturation(3.0, 0.0, -1.0, 0.2));
        return updated;
    }

    private static boolean hasType(MixerChannel channel, MixerEffect.Type type) {
        return channel.effects().stream().anyMatch(effect -> effect.type() == type);
    }
}
