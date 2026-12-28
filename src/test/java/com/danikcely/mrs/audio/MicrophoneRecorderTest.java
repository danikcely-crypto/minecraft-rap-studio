package com.danikcely.mrs.audio;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class MicrophoneRecorderTest {
    @TempDir Path directory;

    @Test void writesValidLittleEndianPcm16WavHeaderAndFinalDataLength() throws Exception {
        Path file = directory.resolve("take.wav");
        try (RandomAccessFile wav = new RandomAccessFile(file.toFile(), "rw")) {
            MicrophoneRecorder.writeWavHeader(wav, 44100, 2, 0);
            wav.seek(44);
            wav.write(new byte[16]);
            MicrophoneRecorder.writeWavHeader(wav, 44100, 2, 16);
        }

        byte[] bytes = Files.readAllBytes(file);
        ByteBuffer data = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals("RIFF", new String(bytes, 0, 4, java.nio.charset.StandardCharsets.US_ASCII));
        assertEquals(52, data.getInt(4));
        assertEquals("WAVE", new String(bytes, 8, 4, java.nio.charset.StandardCharsets.US_ASCII));
        assertEquals("fmt ", new String(bytes, 12, 4, java.nio.charset.StandardCharsets.US_ASCII));
        assertEquals(16, data.getInt(16));
        assertEquals(1, Short.toUnsignedInt(data.getShort(20)));
        assertEquals(2, Short.toUnsignedInt(data.getShort(22)));
        assertEquals(44100, data.getInt(24));
        assertEquals(176400, data.getInt(28));
        assertEquals(4, Short.toUnsignedInt(data.getShort(32)));
        assertEquals(16, Short.toUnsignedInt(data.getShort(34)));
        assertEquals("data", new String(bytes, 36, 4, java.nio.charset.StandardCharsets.US_ASCII));
        assertEquals(16, data.getInt(40));
        assertEquals(60, bytes.length);
    }

    @Test void rejectsInvalidWavHeaderValues() throws Exception {
        Path file = directory.resolve("invalid.wav");
        try (RandomAccessFile wav = new RandomAccessFile(file.toFile(), "rw")) {
            assertThrows(IllegalArgumentException.class,
                    () -> MicrophoneRecorder.writeWavHeader(wav, 0, 1, 0));
            assertThrows(IllegalArgumentException.class,
                    () -> MicrophoneRecorder.writeWavHeader(wav, 44100, 3, 0));
            assertThrows(IllegalArgumentException.class,
                    () -> MicrophoneRecorder.writeWavHeader(wav, 44100, 2, 3));
        }
    }

    @Test void rejectsExistingDestinationBeforeStartingCapture() throws Exception {
        Path file = directory.resolve("existing.wav");
        Files.write(file, new byte[]{1, 2, 3});
        MicrophoneRecorder recorder = new MicrophoneRecorder();
        assertThrows(java.io.IOException.class, () -> recorder.start(file, 44100, 1));
        assertArrayEquals(new byte[]{1, 2, 3}, Files.readAllBytes(file));
    }
}
