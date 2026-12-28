package com.danikcely.mrs.core.mixer;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Immutable mixer channel control state and ordered insert-effect chain. */
public record MixerChannel(UUID id, String name, double volume, double pan,
                           boolean muted, boolean solo, List<MixerSend> sends,
                           List<MixerEffect> effects) {
    /** Backwards-compatible constructor for projects and callers predating effect chains. */
    public MixerChannel(UUID id, String name, double volume, double pan,
                        boolean muted, boolean solo, List<MixerSend> sends) {
        this(id, name, volume, pan, muted, solo, sends, List.of());
    }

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
        effects = effects == null ? List.of() : List.copyOf(effects);
        if (sends.stream().map(MixerSend::targetChannelId).distinct().count() != sends.size())
            throw new IllegalArgumentException("Duplicate send targets are not allowed.");
        if (effects.stream().map(MixerEffect::id).distinct().count() != effects.size())
            throw new IllegalArgumentException("Duplicate effect IDs are not allowed.");
    }

    public MixerChannel withVolume(double value) {
        return copy(value, pan, muted, solo, sends, effects);
    }
    public MixerChannel withPan(double value) {
        return copy(volume, value, muted, solo, sends, effects);
    }
    public MixerChannel withMute(boolean value) {
        return copy(volume, pan, value, solo, sends, effects);
    }
    public MixerChannel withSolo(boolean value) {
        return copy(volume, pan, muted, value, sends, effects);
    }
    public MixerChannel withSend(MixerSend send) {
        Objects.requireNonNull(send, "send");
        var updated = new java.util.ArrayList<>(sends);
        updated.removeIf(existing -> existing.targetChannelId().equals(send.targetChannelId()));
        updated.add(send);
        return copy(volume, pan, muted, solo, updated, effects);
    }
    public MixerChannel withoutSend(UUID targetChannelId) {
        Objects.requireNonNull(targetChannelId, "targetChannelId");
        return copy(volume, pan, muted, solo,
                sends.stream().filter(send -> !send.targetChannelId().equals(targetChannelId)).toList(), effects);
    }
    public MixerChannel withEffect(MixerEffect effect) {
        Objects.requireNonNull(effect, "effect");
        var updated = new java.util.ArrayList<>(effects);
        updated.removeIf(existing -> existing.id().equals(effect.id()));
        updated.add(effect);
        return copy(volume, pan, muted, solo, sends, updated);
    }
    /** Replaces an existing effect in place without changing its chain position. */
    public MixerChannel replaceEffect(MixerEffect replacement) {
        Objects.requireNonNull(replacement, "replacement");
        var updated = new java.util.ArrayList<>(effects);
        for (int i = 0; i < updated.size(); i++) {
            if (updated.get(i).id().equals(replacement.id())) {
                updated.set(i, replacement);
                return copy(volume, pan, muted, solo, sends, updated);
            }
        }
        throw new IllegalArgumentException("Effect not found: " + replacement.id());
    }
    public MixerChannel withoutEffect(UUID effectId) {
        Objects.requireNonNull(effectId, "effectId");
        return copy(volume, pan, muted, solo, sends,
                effects.stream().filter(effect -> !effect.id().equals(effectId)).toList());
    }
    public MixerChannel withEffects(List<MixerEffect> value) {
        return copy(volume, pan, muted, solo, sends, value);
    }

    /** Moves an effect to a new zero-based position while preserving chain order otherwise. */
    public MixerChannel moveEffect(UUID effectId, int newIndex) {
        Objects.requireNonNull(effectId, "effectId");
        if (newIndex < 0 || newIndex >= effects.size())
            throw new IndexOutOfBoundsException("Effect index is outside the chain.");
        var updated = new java.util.ArrayList<>(effects);
        int oldIndex = -1;
        for (int i = 0; i < updated.size(); i++) {
            if (updated.get(i).id().equals(effectId)) { oldIndex = i; break; }
        }
        if (oldIndex < 0) throw new IllegalArgumentException("Effect not found: " + effectId);
        MixerEffect effect = updated.remove(oldIndex);
        updated.add(newIndex, effect);
        return copy(volume, pan, muted, solo, sends, updated);
    }

    private MixerChannel copy(double nextVolume, double nextPan, boolean nextMuted, boolean nextSolo,
                              List<MixerSend> nextSends, List<MixerEffect> nextEffects) {
        return new MixerChannel(id, name, nextVolume, nextPan, nextMuted, nextSolo, nextSends, nextEffects);
    }
}
