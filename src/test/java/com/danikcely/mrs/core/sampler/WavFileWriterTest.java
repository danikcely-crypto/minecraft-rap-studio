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

    @Test void ditheredIntegerExportsUseDeterministicTpdfNoise() throws Exception {
        float[] silence = new float[4096];
        Path pcm16a = directory.resolve("dither16-a.wav");
        Path pcm16b = directory.resolve("dither16-b.wav");
        WavFileWriter.writePcm16Dithered(pcm16a, silence, 44100, 1);
        WavFileWriter.writePcm16Dithered(pcm16b, silence, 44100, 1);
        byte[] bytes16 = Files.readAllBytes(pcm16a);
        assertArrayEquals(bytes16, Files.readAllBytes(pcm16b), "Dither must be reproducible for identical inputs");
        ByteBuffer pcm16 = ByteBuffer.wrap(bytes16).order(ByteOrder.LITTLE_ENDIAN);
        boolean has16Noise = false;
        for (int i = 0; i < silence.length; i++) has16Noise |= pcm16.getShort(44 + i * 2) != 0;
        assertTrue(has16Noise, "TPDF dither should decorrelate quantization from digital silence");

        Path pcm24a = directory.resolve("dither24-a.wav");
        Path pcm24b = directory.resolve("dither24-b.wav");
        WavFileWriter.writePcm24Dithered(pcm24a, silence, 44100, 1);
        WavFileWriter.writePcm24Dithered(pcm24b, silence, 44100, 1);
        byte[] bytes24 = Files.readAllBytes(pcm24a);
        assertArrayEquals(bytes24, Files.readAllBytes(pcm24b));
        boolean has24Noise = false;
        for (int i = 44; i < bytes24.length; i++) has24Noise |= bytes24[i] != 0;
        assertTrue(has24Noise);
    }

    @Test void ditheredIntegerExportStillRespectsFullScaleBounds() throws Exception {
        Path pcm16File = directory.resolve("dithered-clipped16.wav");
        WavFileWriter.writePcm16Dithered(pcm16File, new float[]{-1.0f, 1.0f}, 44100, 1);
        ByteBuffer pcm16 = ByteBuffer.wrap(Files.readAllBytes(pcm16File)).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(Short.MIN_VALUE, pcm16.getShort(44));
        assertTrue(pcm16.getShort(46) > 32000);

        Path pcm24File = directory.resolve("dithered-clipped24.wav");
        WavFileWriter.writePcm24Dithered(pcm24File, new float[]{-1.0f, 1.0f}, 44100, 1);
        byte[] bytes = Files.readAllBytes(pcm24File);
        int negative = (bytes[44] & 0xFF) | ((bytes[45] & 0xFF) << 8) | (bytes[46] << 16);
        int positive = (bytes[47] & 0xFF) | ((bytes[48] & 0xFF) << 8) | (bytes[49] << 16);
        assertEquals(-8_388_608, negative);
        assertTrue(positive > 8_300_000);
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
