package com.danikcely.mrs.core.playlist;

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
    }
    public Playlist add(PlaylistClip clip) {
        Objects.requireNonNull(clip, "clip");
        if (clips.stream().anyMatch(existing -> existing.id().equals(clip.id())))
            throw new IllegalArgumentException("A clip with this ID already exists.");
        var updated = new java.util.ArrayList<>(clips);
        updated.add(clip);
        return new Playlist(id, name, updated);
    }
    public Playlist remove(UUID clipId) {
        var updated = clips.stream().filter(clip -> !clip.id().equals(clipId)).toList();
        if (updated.size() == clips.size()) throw new IllegalArgumentException("Clip not found: " + clipId);
        return new Playlist(id, name, updated);
    }
    public Playlist move(UUID clipId, long newStartTick) {
        if (newStartTick < 0) throw new IllegalArgumentException("Clip start cannot be negative.");
        boolean exists = clips.stream().anyMatch(clip -> clip.id().equals(clipId));
        if (!exists) throw new IllegalArgumentException("Clip not found: " + clipId);
        var updated = clips.stream().map(clip -> clip.id().equals(clipId)
                ? new PlaylistClip(clip.id(), clip.sourceId(), newStartTick, clip.lengthTicks(), clip.gain(), clip.muted())
                : clip).toList();
        return new Playlist(id, name, updated);
    }
}
