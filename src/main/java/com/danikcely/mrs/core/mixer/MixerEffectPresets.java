package com.danikcely.mrs.core.mixer;

import java.util.List;
import java.util.Objects;

/**
 * Idempotent starter chains for common recording workflows.
 * Existing user effects are never replaced or reordered relative to one another.
 */
public final class MixerEffectPresets {
    private MixerEffectPresets() {}

    /**
     * Adds only missing effects to a channel, in a conservative rap-vocal signal order:
     * gate, rumble-cut high-pass, low-mid cleanup EQ, compressor, de-esser, then light saturation.
     */
    public static MixerChannel addVocalChain(MixerChannel channel) {
        Objects.requireNonNull(channel, "channel");
        java.util.ArrayList<MixerEffect> ordered = new java.util.ArrayList<>(channel.effects());
        List<StarterEffect> starter = List.of(
                new StarterEffect(MixerEffect.Type.GATE, MixerEffect.gate(-48.0, 4.0, 3.0, 180.0, 1.0)),
                new StarterEffect(MixerEffect.Type.HIGH_PASS, MixerEffect.highPass(85.0, 1.0)),
                new StarterEffect(MixerEffect.Type.EQ, MixerEffect.eq(240.0, -2.0, 1.0)),
                new StarterEffect(MixerEffect.Type.COMPRESSOR, MixerEffect.compressor(-18.0, 3.2, 110.0, 1.0)),
                new StarterEffect(MixerEffect.Type.DE_ESSER, MixerEffect.deEsser(6500.0, -30.0, 9.0, 90.0, 1.0)),
                new StarterEffect(MixerEffect.Type.SATURATION, MixerEffect.saturation(3.0, 0.0, -1.0, 0.2))
        );

        boolean changed = false;
        for (int starterIndex = 0; starterIndex < starter.size(); starterIndex++) {
            StarterEffect candidate = starter.get(starterIndex);
            if (hasType(ordered, candidate.type())) continue;

            int insertionIndex = -1;
            int lastEarlierStage = -1;
            for (int i = 0; i < ordered.size(); i++) {
                int existingRank = rank(ordered.get(i).type());
                if (existingRank > starterIndex) {
                    insertionIndex = i;
                    break;
                }
                if (existingRank >= 0 && existingRank < starterIndex) lastEarlierStage = i;
            }
            if (insertionIndex < 0) {
                insertionIndex = lastEarlierStage >= 0 ? lastEarlierStage + 1 : 0;
            }
            ordered.add(insertionIndex, candidate.effect());
            changed = true;
        }

        return changed ? channel.withEffects(ordered) : channel;
    }

    /**
     * Adds a gentle Master bus glue compressor followed by a true-peak ceiling limiter.
     * Missing stages are inserted in signal order without changing existing effects or settings.
     */
    public static MixerChannel addMasterChain(MixerChannel channel) {
        Objects.requireNonNull(channel, "channel");
        java.util.ArrayList<MixerEffect> ordered = new java.util.ArrayList<>(channel.effects());
        List<StarterEffect> starter = List.of(
                new StarterEffect(MixerEffect.Type.COMPRESSOR,
                        MixerEffect.compressor(-8.0, 2.0, 25.0, 180.0, 0.35)),
                new StarterEffect(MixerEffect.Type.LIMITER,
                        MixerEffect.limiter(-1.0, 120.0, 1.0, 1.0))
        );

        boolean changed = false;
        for (int starterIndex = 0; starterIndex < starter.size(); starterIndex++) {
            StarterEffect candidate = starter.get(starterIndex);
            if (hasType(ordered, candidate.type())) continue;

            int insertionIndex = -1;
            int lastEarlierStage = -1;
            for (int i = 0; i < ordered.size(); i++) {
                int existingRank = masterRank(ordered.get(i).type());
                if (existingRank > starterIndex) {
                    insertionIndex = i;
                    break;
                }
                if (existingRank >= 0 && existingRank < starterIndex) lastEarlierStage = i;
            }
            if (insertionIndex < 0) insertionIndex = lastEarlierStage >= 0 ? lastEarlierStage + 1 : ordered.size();
            ordered.add(insertionIndex, candidate.effect());
            changed = true;
        }

        return changed ? channel.withEffects(ordered) : channel;
    }

    private static int masterRank(MixerEffect.Type type) {
        return switch (type) {
            case COMPRESSOR -> 0;
            case LIMITER -> 1;
            default -> -1;
        };
    }

    private static boolean hasType(List<MixerEffect> effects, MixerEffect.Type type) {
        return effects.stream().anyMatch(effect -> effect.type() == type);
    }

    private static int rank(MixerEffect.Type type) {
        return switch (type) {
            case GATE -> 0;
            case HIGH_PASS -> 1;
            case EQ -> 2;
            case COMPRESSOR -> 3;
            case DE_ESSER -> 4;
            case SATURATION -> 5;
            default -> -1;
        };
    }

    private record StarterEffect(MixerEffect.Type type, MixerEffect effect) {}

    private static boolean hasType(MixerChannel channel, MixerEffect.Type type) {
        return channel.effects().stream().anyMatch(effect -> effect.type() == type);
    }
}
