package com.danikcely.mrs.audio.api;

public record AudioFormatSpec(int sampleRate, int channels, int bitsPerSample, int bufferFrames) {
    public AudioFormatSpec {
        if (sampleRate != 44100 && sampleRate != 48000 && sampleRate != 96000)
            throw new IllegalArgumentException("Supported sample rates: 44100, 48000, 96000.");
        if (channels != 1 && channels != 2) throw new IllegalArgumentException("Channels must be mono or stereo.");
        if (bitsPerSample != 16 && bitsPerSample != 24 && bitsPerSample != 32)
            throw new IllegalArgumentException("Bit depth must be 16, 24 or 32.");
        if (bufferFrames < 16 || bufferFrames > 2048 || Integer.bitCount(bufferFrames) != 1)
            throw new IllegalArgumentException("Buffer size must be a power of two from 16 to 2048.");
    }
}
