package com.danikcely.mrs.core.project;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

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
    }

    public static StudioProject createEmpty(String name) {
        return new StudioProject(UUID.randomUUID(), name, 140, 4, 4, List.of());
    }
}
