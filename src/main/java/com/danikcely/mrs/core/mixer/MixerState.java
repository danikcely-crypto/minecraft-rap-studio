package com.danikcely.mrs.core.mixer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** Immutable mixer graph. Sends must reference existing channels and cannot form feedback loops. */
public record MixerState(List<MixerChannel> channels, UUID masterChannelId) {
    public MixerState {
        Objects.requireNonNull(channels, "channels");
        Objects.requireNonNull(masterChannelId, "masterChannelId");
        channels = List.copyOf(channels);
        Map<UUID, MixerChannel> byId = new HashMap<>();
        for (MixerChannel channel : channels) {
            Objects.requireNonNull(channel, "channel");
            if (byId.put(channel.id(), channel) != null)
                throw new IllegalArgumentException("Duplicate mixer channel ID: " + channel.id());
        }
        if (!byId.containsKey(masterChannelId))
            throw new IllegalArgumentException("Master channel does not exist.");
        for (MixerChannel channel : channels) {
            for (MixerSend send : channel.sends()) {
                if (!byId.containsKey(send.targetChannelId()))
                    throw new IllegalArgumentException("Send target does not exist: " + send.targetChannelId());
                if (channel.id().equals(send.targetChannelId()))
                    throw new IllegalArgumentException("A channel cannot send to itself.");
            }
        }
        Map<UUID, Integer> marks = new HashMap<>();
        for (UUID id : byId.keySet()) visit(id, byId, marks);
    }

    private static void visit(UUID id, Map<UUID, MixerChannel> channels, Map<UUID, Integer> marks) {
        int mark = marks.getOrDefault(id, 0);
        if (mark == 1) throw new IllegalArgumentException("Mixer routing contains a feedback cycle.");
        if (mark == 2) return;
        marks.put(id, 1);
        for (MixerSend send : channels.get(id).sends()) visit(send.targetChannelId(), channels, marks);
        marks.put(id, 2);
    }

    public static MixerState empty() {
        UUID masterId = UUID.randomUUID();
        return new MixerState(List.of(new MixerChannel(masterId, "Master", 1.0, 0.0,
                false, false, List.of())), masterId);
    }

    public MixerChannel channel(UUID id) {
        return channels.stream().filter(channel -> channel.id().equals(id)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Mixer channel not found: " + id));
    }

    public boolean hasAnySolo() {
        return channels.stream().anyMatch(MixerChannel::solo);
    }

    public boolean isAudible(UUID channelId) {
        MixerChannel channel = channel(channelId);
        return !channel.muted() && (!hasAnySolo() || channel.solo());
    }

    public MixerState addChannel(MixerChannel channel) {
        Objects.requireNonNull(channel, "channel");
        if (channels.stream().anyMatch(existing -> existing.id().equals(channel.id())))
            throw new IllegalArgumentException("Mixer channel already exists: " + channel.id());
        List<MixerChannel> updated = new ArrayList<>(channels);
        updated.add(channel);
        return new MixerState(updated, masterChannelId);
    }

    public MixerState replaceChannel(MixerChannel replacement) {
        Objects.requireNonNull(replacement, "replacement");
        channel(replacement.id());
        List<MixerChannel> updated = channels.stream()
                .map(existing -> existing.id().equals(replacement.id()) ? replacement : existing).toList();
        return new MixerState(updated, masterChannelId);
    }

    public MixerState removeChannel(UUID channelId) {
        channel(channelId);
        if (masterChannelId.equals(channelId))
            throw new IllegalArgumentException("The master channel cannot be removed.");
        List<MixerChannel> updated = channels.stream().filter(channel -> !channel.id().equals(channelId))
                .map(channel -> new MixerChannel(channel.id(), channel.name(), channel.volume(), channel.pan(),
                        channel.muted(), channel.solo(),
                        channel.sends().stream().filter(send -> !send.targetChannelId().equals(channelId)).toList(),
                        channel.effects()))
                .toList();
        return new MixerState(updated, masterChannelId);
    }

    /** Adds or replaces a send and validates the resulting routing graph. */
    public MixerState withSend(UUID sourceChannelId, MixerSend send) {
        Objects.requireNonNull(send, "send");
        MixerChannel source = channel(sourceChannelId);
        channel(send.targetChannelId());
        return replaceChannel(source.withSend(send));
    }

    public MixerState withoutSend(UUID sourceChannelId, UUID targetChannelId) {
        MixerChannel source = channel(sourceChannelId);
        return replaceChannel(source.withoutSend(targetChannelId));
    }

    public MixerState withMaster(UUID channelId) {
        channel(channelId);
        return new MixerState(channels, channelId);
    }
}
