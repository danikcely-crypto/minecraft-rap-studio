package com.danikcely.mrs.core.sampler;

import java.util.Objects;
import java.util.UUID;

/** Metadata for an imported sample. The path is relative to the project's managed asset directory. */
public record SampleAsset(UUID id, String name, String relativePath, SampleFormat format,
                          int sampleRate, int channels, long frameCount, String sha256) {
    public SampleAsset {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(relativePath, "relativePath");
        Objects.requireNonNull(format, "format");
        Objects.requireNonNull(sha256, "sha256");
        if (name.isBlank()) throw new IllegalArgumentException("Sample name cannot be blank.");
        if (relativePath.isBlank() || relativePath.startsWith("/") || relativePath.startsWith("\\")
                || relativePath.contains("\\") || relativePath.matches("^[A-Za-z]:.*"))
            throw new IllegalArgumentException("Sample path must be a safe relative path.");
        for (String segment : relativePath.split("/")) {
            if (segment.isBlank() || segment.equals(".") || segment.equals(".."))
                throw new IllegalArgumentException("Sample path contains an unsafe segment.");
        }
        if (sampleRate < 8000 || sampleRate > 384000)
            throw new IllegalArgumentException("Sample rate must be between 8000 and 384000 Hz.");
        if (channels < 1 || channels > 8)
            throw new IllegalArgumentException("Channel count must be between 1 and 8.");
        if (frameCount <= 0) throw new IllegalArgumentException("Sample must contain at least one frame.");
        if (!sha256.matches("[0-9a-fA-F]{64}"))
            throw new IllegalArgumentException("Sample SHA-256 must contain 64 hexadecimal characters.");
    }

    public double durationSeconds() {
        return (double) frameCount / sampleRate;
    }
}
