package com.danikcely.mrs.core.mixer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Offline mixer graph renderer. Input buffers are raw stereo lane sums keyed by
 * their assigned insert UUID; null/direct-to-master lanes use the Master UUID.
 * Insert outputs feed Master at unity and may additionally feed configured sends.
 */
public final class MixerGraphProcessor {
    private MixerGraphProcessor() {}

    public static float[] mix(MixerState state, Map<UUID, float[]> laneInputs) {
        return mix(state, laneInputs, 44100.0);
    }

    public static float[] mix(MixerState state, Map<UUID, float[]> laneInputs, double sampleRate) {
        Objects.requireNonNull(state, "state");
        if (!Double.isFinite(sampleRate) || sampleRate < 8000.0 || sampleRate > 192000.0)
            throw new IllegalArgumentException("Sample rate must be between 8000 and 192000 Hz.");
        Objects.requireNonNull(laneInputs, "laneInputs");
        int length = -1;
        for (var entry : laneInputs.entrySet()) {
            state.channel(entry.getKey());
            Objects.requireNonNull(entry.getValue(), "lane input");
            if ((entry.getValue().length & 1) != 0)
                throw new IllegalArgumentException("Stereo buffers must contain complete frames.");
            if (length < 0) length = entry.getValue().length;
            else if (length != entry.getValue().length)
                throw new IllegalArgumentException("All lane buffers must have the same length.");
        }
        if (length < 0) return new float[0];

        final int bufferLength = length;
        UUID masterId = state.masterChannelId();
        MixerChannel master = state.channel(masterId);
        if (!master.sends().isEmpty())
            throw new IllegalArgumentException("Master is a terminal bus and cannot have outgoing sends.");

        Map<UUID, float[]> accumulated = new HashMap<>();
        laneInputs.forEach((id, samples) -> accumulated.put(id, samples.clone()));
        float[] masterInput = accumulated.computeIfAbsent(masterId, ignored -> new float[bufferLength]);

        for (MixerChannel channel : topologicalInserts(state)) {
            UUID id = channel.id();
            float[] incoming = accumulated.computeIfAbsent(id, ignored -> new float[bufferLength]);
            float[] local = laneInputs.get(id);
            if (local != null && !state.isAudible(id)) {
                // A solo elsewhere suppresses this channel's own lanes, but not
                // audio arriving from another channel's send.
                for (int i = 0; i < incoming.length; i++) incoming[i] -= local[i];
            }
            if (channel.muted()) {
                Arrays.fill(incoming, 0.0f);
                continue;
            }

            MixerEffectProcessor.processStereo(incoming, channel.effects(), sampleRate);
            float[] post = incoming.clone();
            applyFaderAndPan(post, channel);
            add(masterInput, post);

            for (MixerSend send : channel.sends()) {
                float[] source = send.preFader() ? incoming : post;
                float[] target = accumulated.computeIfAbsent(send.targetChannelId(), ignored -> new float[bufferLength]);
                addScaled(target, source, send.level());
            }
        }

        if (!state.isAudible(masterId)) {
            float[] direct = laneInputs.get(masterId);
            if (direct != null) {
                for (int i = 0; i < masterInput.length; i++) masterInput[i] -= direct[i];
            }
        }
        if (master.muted()) return new float[bufferLength];
        MixerEffectProcessor.processStereo(masterInput, master.effects(), sampleRate);
        float gain = (float) master.volume();
        for (int i = 0; i < masterInput.length; i++)
            masterInput[i] = clampFinite(masterInput[i] * gain);
        return masterInput;
    }

    private static List<MixerChannel> topologicalInserts(MixerState state) {
        List<MixerChannel> ordered = new ArrayList<>();
        Set<UUID> visited = new HashSet<>();
        for (MixerChannel channel : state.channels()) {
            if (!channel.id().equals(state.masterChannelId()))
                visit(channel.id(), state, visited, ordered);
        }
        Collections.reverse(ordered);
        return ordered;
    }

    private static void visit(UUID id, MixerState state, Set<UUID> visited, List<MixerChannel> ordered) {
        if (!visited.add(id)) return;
        MixerChannel channel = state.channel(id);
        for (MixerSend send : channel.sends()) {
            if (!send.targetChannelId().equals(state.masterChannelId()))
                visit(send.targetChannelId(), state, visited, ordered);
        }
        ordered.add(channel);
    }

    private static void applyFaderAndPan(float[] samples, MixerChannel channel) {
        double angle = (channel.pan() + 1.0) * Math.PI / 4.0;
        double left = channel.volume() * Math.cos(angle) * Math.sqrt(2.0);
        double right = channel.volume() * Math.sin(angle) * Math.sqrt(2.0);
        for (int i = 0; i < samples.length; i += 2) {
            samples[i] = finiteUnclamped(samples[i] * left);
            samples[i + 1] = finiteUnclamped(samples[i + 1] * right);
        }
    }

    private static void add(float[] target, float[] source) {
        for (int i = 0; i < target.length; i++)
            target[i] = finiteUnclamped((double) target[i] + source[i]);
    }

    private static void addScaled(float[] target, float[] source, double gain) {
        for (int i = 0; i < target.length; i++)
            target[i] = finiteUnclamped((double) target[i] + source[i] * gain);
    }

    private static float finiteUnclamped(double value) {
        return Double.isFinite(value) ? (float) value : 0.0f;
    }

    private static float clampFinite(double value) {
        if (!Double.isFinite(value)) return 0.0f;
        return (float) Math.max(-1.0, Math.min(1.0, value));
    }
}
