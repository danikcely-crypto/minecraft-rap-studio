package com.danikcely.mrs.core.playlist;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Immutable arrangement lane. Overlapping clips are allowed intentionally. */
public record Playlist(UUID id, String name, List<PlaylistClip> clips) {
    public Playlist {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(clips, "clips");
        if (name.isBlank()) throw new IllegalArgumentException("Playlist name cannot be blank.");
        clips = clips.stream().sorted(Comparator.comparingLong(PlaylistClip::startTick)).toList();
        if (clips.stream().map(PlaylistClip::id).distinct().count() != clips.size())
            throw new IllegalArgumentException("Playlist clip IDs must be unique.");
    }

    public Playlist add(PlaylistClip clip) {
        Objects.requireNonNull(clip, "clip");
        if (clips.stream().anyMatch(existing -> existing.id().equals(clip.id())))
            throw new IllegalArgumentException("A clip with this ID already exists.");
        var updated = new ArrayList<>(clips);
        updated.add(clip);
        return new Playlist(id, name, updated);
    }

    public Playlist remove(UUID clipId) {
        Objects.requireNonNull(clipId, "clipId");
        var updated = clips.stream().filter(clip -> !clip.id().equals(clipId)).toList();
        if (updated.size() == clips.size()) throw new IllegalArgumentException("Clip not found: " + clipId);
        return new Playlist(id, name, updated);
    }

    public Playlist move(UUID clipId, long newStartTick) {
        if (newStartTick < 0) throw new IllegalArgumentException("Clip start cannot be negative.");
        return replace(clipId, clip -> new PlaylistClip(clip.id(), clip.sourceId(), newStartTick,
                clip.lengthTicks(), clip.gain(), clip.muted()));
    }

    /** Changes the arrangement duration without changing the source reference. */
    public Playlist resize(UUID clipId, long newLengthTicks) {
        if (newLengthTicks <= 0) throw new IllegalArgumentException("Clip length must be positive.");
        return replace(clipId, clip -> new PlaylistClip(clip.id(), clip.sourceId(), clip.startTick(),
                newLengthTicks, clip.gain(), clip.muted()));
    }

    public Playlist setGain(UUID clipId, double gain) {
        return replace(clipId, clip -> new PlaylistClip(clip.id(), clip.sourceId(), clip.startTick(),
                clip.lengthTicks(), gain, clip.muted()));
    }

    public Playlist setMuted(UUID clipId, boolean muted) {
        return replace(clipId, clip -> new PlaylistClip(clip.id(), clip.sourceId(), clip.startTick(),
                clip.lengthTicks(), clip.gain(), muted));
    }

    /** Creates an independent arrangement instance with a fresh stable ID. */
    public Playlist duplicate(UUID clipId, long newStartTick) {
        if (newStartTick < 0) throw new IllegalArgumentException("Clip start cannot be negative.");
        PlaylistClip source = find(clipId);
        PlaylistClip copy = new PlaylistClip(UUID.randomUUID(), source.sourceId(), newStartTick,
                source.lengthTicks(), source.gain(), source.muted());
        return add(copy);
    }

    private Playlist replace(UUID clipId, java.util.function.UnaryOperator<PlaylistClip> edit) {
        Objects.requireNonNull(clipId, "clipId");
        boolean found = clips.stream().anyMatch(clip -> clip.id().equals(clipId));
        if (!found) throw new IllegalArgumentException("Clip not found: " + clipId);
        return new Playlist(id, name, clips.stream()
                .map(clip -> clip.id().equals(clipId) ? edit.apply(clip) : clip).toList());
    }

    private PlaylistClip find(UUID clipId) {
        Objects.requireNonNull(clipId, "clipId");
        return clips.stream().filter(clip -> clip.id().equals(clipId)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Clip not found: " + clipId));
    }
}
