package com.danikcely.mrs.core.project;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

public record Track(UUID id, String name, TrackType type, boolean muted, boolean solo, List<Clip> clips) {
    public Track {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(clips, "clips");
        if (name.isBlank()) throw new IllegalArgumentException("Track name cannot be blank.");
        clips = List.copyOf(clips);
    }
}
