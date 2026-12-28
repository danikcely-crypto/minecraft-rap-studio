package com.danikcely.mrs.core.mixer;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** Mixer graph. Send routing must reference existing channels and cannot form feedback loops. */
public record MixerState(List<MixerChannel> channels, UUID masterChannelId) {
    public MixerState {
        Objects.requireNonNull(channels, "channels");
        Objects.requireNonNull(masterChannelId, "masterChannelId");
        channels = List.copyOf(channels);
        Map<UUID, MixerChannel> byId = new HashMap<>();
        for (MixerChannel channel : channels) {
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
}
