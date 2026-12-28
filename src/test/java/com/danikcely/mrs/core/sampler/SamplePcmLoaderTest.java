package com.danikcely.mrs.core.sampler;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class SamplePcmLoaderTest {
    @TempDir Path tempDir;

    @Test void decodesPcmWaveToNormalizedFloatSamples() throws Exception {
        Path wave = tempDir.resolve("tone.wav");
        AudioFormat format = new AudioFormat(48000, 16, 1, true, false);
        byte[] raw = new byte[]{0, 64, 0, (byte) 192, 0, 0, 0, 0};
        try (AudioInputStream input = new AudioInputStream(
                new java.io.ByteArrayInputStream(raw), format, raw.length / 2)) {
            AudioSystem.write(input, AudioFileFormat.Type.WAVE, wave.toFile());
        }

        SamplePcmData pcm = SamplePcmLoader.load(wave);
        assertEquals(48000, pcm.sampleRate());
        assertEquals(1, pcm.channels());
        assertEquals(4, pcm.frameCount());
        assertEquals(0.5f, pcm.samples()[0], 1.0e-5);
        assertEquals(-0.5f, pcm.samples()[1], 1.0e-5);
    }

    @Test void rejectsMissingAndOverLimitSamples() throws Exception {
        assertThrows(java.io.IOException.class, () -> SamplePcmLoader.load(tempDir.resolve("missing.wav")));
        Path wave = tempDir.resolve("tiny.wav");
        AudioFormat format = new AudioFormat(44100, 16, 1, true, false);
        byte[] raw = new byte[64];
        try (AudioInputStream input = new AudioInputStream(
                new java.io.ByteArrayInputStream(raw), format, raw.length / 2)) {
            AudioSystem.write(input, AudioFileFormat.Type.WAVE, wave.toFile());
        }
        assertThrows(java.io.IOException.class, () -> SamplePcmLoader.load(wave, 4));
    }
}
