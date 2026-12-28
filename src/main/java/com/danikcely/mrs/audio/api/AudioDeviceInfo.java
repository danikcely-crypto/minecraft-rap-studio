package com.danikcely.mrs.audio.api;

import java.util.Objects;

public record AudioDeviceInfo(String id, String name, Direction direction, int maxChannels) {
    public AudioDeviceInfo {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(direction, "direction");
        if (id.isBlank() || name.isBlank()) throw new IllegalArgumentException("Device ID and name are required.");
        if (maxChannels < 1) throw new IllegalArgumentException("Device must expose at least one channel.");
    }
    public enum Direction { INPUT, OUTPUT, DUPLEX }
}
