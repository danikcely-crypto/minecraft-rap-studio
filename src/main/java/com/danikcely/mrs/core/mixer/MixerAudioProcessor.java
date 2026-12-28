package com.danikcely.mrs.core.mixer;

import java.util.Objects;

/**
 * Legacy stateless stereo gain/pan stage. The offline graph renderer uses MixerGraphProcessor
 * and MixerEffectProcessor for full routing and ordered effect-chain execution.
 */
public final class MixerAudioProcessor {
    private MixerAudioProcessor() {}

    /**
     * Applies channel mute/solo, gain and constant-power pan, then master gain.
     * The input is an interleaved stereo buffer and is modified in place.
     */
    public static void processStereo(float[] interleaved, MixerState state, MixerChannel channel) {
        Objects.requireNonNull(interleaved, "interleaved");
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(channel, "channel");
        if ((interleaved.length & 1) != 0)
            throw new IllegalArgumentException("Stereo buffer must contain complete frames.");
        MixerChannel current = state.channel(channel.id());
        MixerChannel master = state.channel(state.masterChannelId());
        if (!state.isAudible(current.id()) || master.muted()) {
            java.util.Arrays.fill(interleaved, 0.0f);
            return;
        }

        double angle = (current.pan() + 1.0) * Math.PI / 4.0;
        double leftGain = current.volume() * Math.cos(angle) * Math.sqrt(2.0);
        double rightGain = current.volume() * Math.sin(angle) * Math.sqrt(2.0);
        double masterGain = master.volume();
        for (int i = 0; i < interleaved.length; i += 2) {
            interleaved[i] = finiteSample(interleaved[i] * leftGain * masterGain);
            interleaved[i + 1] = finiteSample(interleaved[i + 1] * rightGain * masterGain);
        }
    }

    /**
     * Processes an insert for summing into a master mix. It deliberately does not
     * apply master gain or clamp intermediate samples, so multiple lanes can sum
     * before the final master stage.
     */
    public static void processChannelForMix(float[] interleaved, MixerState state, MixerChannel channel) {
        Objects.requireNonNull(interleaved, "interleaved");
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(channel, "channel");
        if ((interleaved.length & 1) != 0)
            throw new IllegalArgumentException("Stereo buffer must contain complete frames.");
        MixerChannel current = state.channel(channel.id());
        MixerChannel master = state.channel(state.masterChannelId());
        if (!state.isAudible(current.id()) || master.muted()) {
            java.util.Arrays.fill(interleaved, 0.0f);
            return;
        }
        double angle = (current.pan() + 1.0) * Math.PI / 4.0;
        double leftGain = current.volume() * Math.cos(angle) * Math.sqrt(2.0);
        double rightGain = current.volume() * Math.sin(angle) * Math.sqrt(2.0);
        for (int i = 0; i < interleaved.length; i += 2) {
            interleaved[i] = finiteUnclamped(interleaved[i] * leftGain);
            interleaved[i + 1] = finiteUnclamped(interleaved[i + 1] * rightGain);
        }
    }

    /** Applies only the master bus to a lane routed directly to Master. */
    public static void processMasterStereo(float[] interleaved, MixerState state) {
        Objects.requireNonNull(interleaved, "interleaved");
        Objects.requireNonNull(state, "state");
        if ((interleaved.length & 1) != 0)
            throw new IllegalArgumentException("Stereo buffer must contain complete frames.");
        MixerChannel master = state.channel(state.masterChannelId());
        if (master.muted()) {
            java.util.Arrays.fill(interleaved, 0.0f);
            return;
        }
        double gain = master.volume();
        for (int i = 0; i < interleaved.length; i++) {
            interleaved[i] = finiteSample(interleaved[i] * gain);
        }
    }

    private static float finiteUnclamped(double value) {
        return Double.isFinite(value) ? (float) value : 0.0f;
    }

    private static float finiteSample(double value) {
        if (!Double.isFinite(value)) return 0.0f;
        return (float) Math.max(-1.0, Math.min(1.0, value));
    }
}
