package com.danikcely.mrs.core.project;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** Immutable project metadata and track collection. */
public record StudioProject(UUID id, String name, int bpm, int timeSignatureNumerator,
                            int timeSignatureDenominator, List<Track> tracks) {
    public StudioProject {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(tracks, "tracks");
        if (name.isBlank()) throw new IllegalArgumentException("Project name cannot be blank.");
        if (bpm < 20 || bpm > 300) throw new IllegalArgumentException("BPM must be between 20 and 300.");
        if (timeSignatureNumerator < 1 || timeSignatureNumerator > 32)
            throw new IllegalArgumentException("Numerator must be between 1 and 32.");
        if (timeSignatureDenominator < 1 || timeSignatureDenominator > 32
                || (timeSignatureDenominator & (timeSignatureDenominator - 1)) != 0)
            throw new IllegalArgumentException("Denominator must be a power of two up to 32.");
        tracks = List.copyOf(tracks);
        Set<UUID> trackIds = new HashSet<>();
        for (Track track : tracks) {
            Objects.requireNonNull(track, "track");
            if (!trackIds.add(track.id()))
                throw new IllegalArgumentException("Duplicate track ID: " + track.id());
        }
    }

    public static StudioProject createEmpty(String name) {
        return new StudioProject(UUID.randomUUID(), name, 140, 4, 4, List.of());
    }

    public StudioProject withName(String newName) {
        return new StudioProject(id, newName, bpm, timeSignatureNumerator, timeSignatureDenominator, tracks);
    }

    public StudioProject withTempo(int newBpm) {
        return new StudioProject(id, name, newBpm, timeSignatureNumerator, timeSignatureDenominator, tracks);
    }

    public StudioProject withTimeSignature(int numerator, int denominator) {
        return new StudioProject(id, name, bpm, numerator, denominator, tracks);
    }

    public StudioProject addTrack(Track track) {
        Objects.requireNonNull(track, "track");
        if (tracks.stream().anyMatch(existing -> existing.id().equals(track.id())))
            throw new IllegalArgumentException("Track already exists: " + track.id());
        List<Track> updated = new ArrayList<>(tracks);
        updated.add(track);
        return new StudioProject(id, name, bpm, timeSignatureNumerator, timeSignatureDenominator, updated);
    }

    public StudioProject replaceTrack(Track replacement) {
        Objects.requireNonNull(replacement, "replacement");
        track(replacement.id());
        List<Track> updated = tracks.stream()
                .map(existing -> existing.id().equals(replacement.id()) ? replacement : existing).toList();
        return new StudioProject(id, name, bpm, timeSignatureNumerator, timeSignatureDenominator, updated);
    }

    public StudioProject removeTrack(UUID trackId) {
        track(trackId);
        return new StudioProject(id, name, bpm, timeSignatureNumerator, timeSignatureDenominator,
                tracks.stream().filter(track -> !track.id().equals(trackId)).toList());
    }

    public Track track(UUID trackId) {
        Objects.requireNonNull(trackId, "trackId");
        return tracks.stream().filter(track -> track.id().equals(trackId)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Track not found: " + trackId));
    }
}
