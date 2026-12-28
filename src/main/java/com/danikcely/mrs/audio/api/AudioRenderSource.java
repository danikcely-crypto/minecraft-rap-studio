package com.danikcely.mrs.audio.api;

/**
 * Supplies interleaved normalized float PCM to the audio output worker.
 * Implementations must be real-time friendly: no disk, network or UI operations.
 */
@FunctionalInterface
public interface AudioRenderSource {
    void render(float[] interleavedOutput, int frameCount);

    /** Returns true after the source has supplied its final audio frame. */
    default boolean isFinished() {
        return false;
    }
}
