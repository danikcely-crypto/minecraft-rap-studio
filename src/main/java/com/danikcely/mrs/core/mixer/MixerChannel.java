package com.danikcely.mrs.core.mixer;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Immutable mixer channel control state. */
public record MixerChannel(UUID id, String name, double volume, double pan,
                           boolean muted, boolean solo, List<MixerSend> sends) {
    public MixerChannel {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(sends, "sends");
        if (name.isBlank()) throw new IllegalArgumentException("Channel name cannot be blank.");
        if (!Double.isFinite(volume) || volume < 0.0 || volume > 2.0)
            throw new IllegalArgumentException("Volume must be between 0 and 2.");
        if (!Double.isFinite(pan) || pan < -1.0 || pan > 1.0)
            throw new IllegalArgumentException("Pan must be between -1 and 1.");
        sends = List.copyOf(sends);
        if (sends.stream().map(MixerSend::targetChannelId).distinct().count() != sends.size())
            throw new IllegalArgumentException("Duplicate send targets are not allowed.");
    }

    public MixerChannel withVolume(double value) {
        return new MixerChannel(id, name, value, pan, muted, solo, sends);
    }
    public MixerChannel withPan(double value) {
        return new MixerChannel(id, name, volume, value, muted, solo, sends);
    }
    public MixerChannel withMute(boolean value) {
        return new MixerChannel(id, name, volume, pan, value, solo, sends);
    }
    public MixerChannel withSolo(boolean value) {
        return new MixerChannel(id, name, volume, pan, muted, value, sends);
    }
    public MixerChannel withSend(MixerSend send) {
        Objects.requireNonNull(send, "send");
        var updated = new java.util.ArrayList<>(sends);
        updated.removeIf(existing -> existing.targetChannelId().equals(send.targetChannelId()));
        updated.add(send);
        return new MixerChannel(id, name, volume, pan, muted, solo, updated);
    }
    public MixerChannel withoutSend(UUID targetChannelId) {
        Objects.requireNonNull(targetChannelId, "targetChannelId");
        return new MixerChannel(id, name, volume, pan, muted, solo,
                sends.stream().filter(send -> !send.targetChannelId().equals(targetChannelId)).toList());
    }
}
