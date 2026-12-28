package com.danikcely.mrs.core.sampler;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class WavFileWriterTest {
    @TempDir Path directory;

    @Test void writesFloat32StereoWaveHeaderAndSamples() throws Exception {
        Path file = directory.resolve("render.wav");
        WavFileWriter.writeFloat32(file, new float[]{0.5f, -0.5f, 1.0f, -1.0f}, 48000, 2);
        byte[] bytes = Files.readAllBytes(file);
        assertEquals(44 + 16, bytes.length);
        ByteBuffer data = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals("RIFF", new String(bytes, 0, 4, java.nio.charset.StandardCharsets.US_ASCII));
        assertEquals("WAVE", new String(bytes, 8, 4, java.nio.charset.StandardCharsets.US_ASCII));
        assertEquals(3, Short.toUnsignedInt(data.getShort(20)));
        assertEquals(2, Short.toUnsignedInt(data.getShort(22)));
        assertEquals(48000, data.getInt(24));
        assertEquals(32, Short.toUnsignedInt(data.getShort(34)));
        assertEquals("data", new String(bytes, 36, 4, java.nio.charset.StandardCharsets.US_ASCII));
        assertEquals(16, data.getInt(40));
        assertEquals(0.5f, data.getFloat(44));
        assertEquals(-0.5f, data.getFloat(48));
        assertEquals(1.0f, data.getFloat(52));
        assertEquals(-1.0f, data.getFloat(56));
    }

    @Test void rejectsInvalidChannelsAndIncompleteFrames() {
        assertThrows(IllegalArgumentException.class,
                () -> WavFileWriter.writeFloat32(directory.resolve("bad.wav"), new float[]{0.1f}, 48000, 2));
        assertThrows(IllegalArgumentException.class,
                () -> WavFileWriter.writeFloat32(directory.resolve("bad.wav"), new float[]{0.1f}, 48000, 3));
    }


    @Test void writesPcm16IntegerWaveWithCorrectHeaderAndClipping() throws Exception {
        Path file = directory.resolve("pcm16.wav");
        WavFileWriter.writePcm16(file, new float[]{-1.0f, 0.5f, 1.0f, -0.5f}, 48000, 2);
        byte[] bytes = Files.readAllBytes(file);
        ByteBuffer data = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(1, Short.toUnsignedInt(data.getShort(20)));
        assertEquals(2, Short.toUnsignedInt(data.getShort(22)));
        assertEquals(48000, data.getInt(24));
        assertEquals(16, Short.toUnsignedInt(data.getShort(34)));
        assertEquals(-32768, data.getShort(44));
        assertEquals(16384, data.getShort(46));
        assertEquals(32767, data.getShort(48));
    }

    @Test void writesPackedPcm24IntegerWave() throws Exception {
        Path file = directory.resolve("pcm24.wav");
        WavFileWriter.writePcm24(file, new float[]{-1.0f, 0.5f}, 44100, 1);
        byte[] bytes = Files.readAllBytes(file);
        ByteBuffer header = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(1, Short.toUnsignedInt(header.getShort(20)));
        assertEquals(1, Short.toUnsignedInt(header.getShort(22)));
        assertEquals(24, Short.toUnsignedInt(header.getShort(34)));
        assertEquals(6, header.getInt(40));
        assertArrayEquals(new byte[]{0, 0, (byte) 0x80, (byte) 0x00, (byte) 0x00, 0x40},
                java.util.Arrays.copyOfRange(bytes, 44, 50));
    }

    @Test void rejectsNonFiniteSamplesForIntegerFormats() {
        assertThrows(IllegalArgumentException.class, () -> WavFileWriter.writePcm16(
                directory.resolve("bad.wav"), new float[]{Float.NaN}, 44100, 1));
    }

    @Test void replacesExistingFileAtomically() throws Exception {
        Path file = directory.resolve("render.wav");
        Files.writeString(file, "old");
        WavFileWriter.writeFloat32(file, new float[]{0.25f, -0.25f}, 44100, 2);
        assertEquals(52, Files.size(file));
    }
}
