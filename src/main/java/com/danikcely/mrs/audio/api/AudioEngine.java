package com.danikcely.mrs.audio.api;

import java.util.List;

/**
 * Boundary for a future native low-latency audio backend.
 * Implementations must not block the render callback on UI, network or disk work.
 */
public interface AudioEngine extends AutoCloseable {
    List<AudioDeviceInfo> devices();
    void open(AudioDeviceInfo output, AudioFormatSpec format);
    void start();
    void stop();
    boolean isRunning();
    @Override void close();
}
