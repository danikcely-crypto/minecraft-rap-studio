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

class SampleImporterTest {
    @TempDir Path tempDir;

    @Test void importsWaveIntoManagedProjectDirectoryAndCalculatesMetadata() throws Exception {
        Path source = tempDir.resolve("source.wav");
        AudioFormat format = new AudioFormat(44100, 16, 2, true, false);
        byte[] pcm = new byte[4410 * format.getFrameSize()];
        try (AudioInputStream stream = new AudioInputStream(
                new java.io.ByteArrayInputStream(pcm), format, 4410)) {
            AudioSystem.write(stream, AudioFileFormat.Type.WAVE, source.toFile());
        }

        Path project = tempDir.resolve("project");
        SampleAsset imported = SampleImporter.importFile(source, project, "Test Kick");

        assertEquals("Test Kick", imported.name());
        assertEquals(SampleFormat.WAV, imported.format());
        assertEquals(44100, imported.sampleRate());
        assertEquals(2, imported.channels());
        assertEquals(4410, imported.frameCount());
        assertEquals(0.1, imported.durationSeconds(), 1.0e-6);
        assertTrue(imported.relativePath().startsWith("samples/"));
        assertTrue(Files.isRegularFile(project.resolve(imported.relativePath())));
        assertEquals(64, imported.sha256().length());
    }

    @Test void rejectsUnsupportedExtensionAndMissingSource() {
        Path unknown = tempDir.resolve("sample.xyz");
        assertThrows(java.io.IOException.class,
                () -> SampleImporter.importFile(unknown, tempDir.resolve("project"), "Unknown"));
        assertThrows(java.io.IOException.class,
                () -> SampleImporter.importFile(tempDir.resolve("missing.wav"), tempDir.resolve("project"), "Missing"));
    }

    @Test void rejectsBlankNameAndOversizedInput() throws Exception {
        Path source = tempDir.resolve("tiny.wav");
        AudioFormat format = new AudioFormat(44100, 16, 1, true, false);
        try (AudioInputStream stream = new AudioInputStream(
                new java.io.ByteArrayInputStream(new byte[128]), format, 64)) {
            AudioSystem.write(stream, AudioFileFormat.Type.WAVE, source.toFile());
        }
        assertThrows(IllegalArgumentException.class,
                () -> SampleImporter.importFile(source, tempDir.resolve("project"), " "));
    }

    @Test void rejectsMultichannelAudioThatSamplerCannotDecode() throws Exception {
        Path source = tempDir.resolve("surround.wav");
        AudioFormat format = new AudioFormat(44100, 16, 3, true, false);
        byte[] pcm = new byte[128 * format.getFrameSize()];
        try (AudioInputStream stream = new AudioInputStream(
                new java.io.ByteArrayInputStream(pcm), format, 128)) {
            AudioSystem.write(stream, AudioFileFormat.Type.WAVE, source.toFile());
        }

        java.io.IOException error = assertThrows(java.io.IOException.class,
                () -> SampleImporter.importFile(source, tempDir.resolve("project"), "Surround"));
        assertTrue(error.getMessage().contains("mono/stereo"));
        assertFalse(Files.exists(tempDir.resolve("project/samples")));
    }
}
