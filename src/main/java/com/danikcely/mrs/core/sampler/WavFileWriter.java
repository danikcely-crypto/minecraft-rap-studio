package com.danikcely.mrs.core.sampler;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** Writes normalized interleaved PCM to standards-compliant classic RIFF/WAV files. */
public final class WavFileWriter {
    private static final long MAX_RIFF_BYTES = 0xFFFF_FFFFL;

    private WavFileWriter() {}

    public static void writeFloat32(Path destination, float[] interleaved, int sampleRate, int channels)
            throws IOException {
        validate(destination, interleaved, sampleRate, channels);
        write(destination, interleaved, sampleRate, channels, 32, true, false);
    }

    /** Writes signed little-endian 16-bit integer PCM without adding dither. */
    public static void writePcm16(Path destination, float[] interleaved, int sampleRate, int channels)
            throws IOException {
        validate(destination, interleaved, sampleRate, channels);
        write(destination, interleaved, sampleRate, channels, 16, false, false);
    }

    /** Writes signed little-endian packed 24-bit integer PCM without adding dither. */
    public static void writePcm24(Path destination, float[] interleaved, int sampleRate, int channels)
            throws IOException {
        validate(destination, interleaved, sampleRate, channels);
        write(destination, interleaved, sampleRate, channels, 24, false, false);
    }

    /** Writes PCM16 with deterministic triangular-probability-density (TPDF) dither. */
    public static void writePcm16Dithered(Path destination, float[] interleaved, int sampleRate, int channels)
            throws IOException {
        validate(destination, interleaved, sampleRate, channels);
        write(destination, interleaved, sampleRate, channels, 16, false, true);
    }

    /** Writes packed PCM24 with deterministic triangular-probability-density (TPDF) dither. */
    public static void writePcm24Dithered(Path destination, float[] interleaved, int sampleRate, int channels)
            throws IOException {
        validate(destination, interleaved, sampleRate, channels);
        write(destination, interleaved, sampleRate, channels, 24, false, true);
    }

    private static void validate(Path destination, float[] interleaved, int sampleRate, int channels) {
        if (destination == null || interleaved == null)
            throw new IllegalArgumentException("Destination and PCM data are required.");
        if (sampleRate < 8000 || sampleRate > 384000)
            throw new IllegalArgumentException("Sample rate must be between 8 and 384 kHz.");
        if (channels != 1 && channels != 2)
            throw new IllegalArgumentException("WAV output must be mono or stereo.");
        if (interleaved.length == 0 || interleaved.length % channels != 0)
            throw new IllegalArgumentException("PCM data must contain complete non-empty frames.");
        for (float sample : interleaved) {
            if (!Float.isFinite(sample))
                throw new IllegalArgumentException("PCM data contains a non-finite sample.");
        }
    }

    private static void write(Path destination, float[] interleaved, int sampleRate, int channels,
                              int bitsPerSample, boolean floatingPoint, boolean dither) throws IOException {
        int bytesPerSample = bitsPerSample / 8;
        long dataBytes = (long) interleaved.length * bytesPerSample;
        long riffBytes = 36L + dataBytes;
        if (riffBytes > MAX_RIFF_BYTES)
            throw new IOException("PCM data exceeds the classic RIFF/WAV 4 GiB limit.");

        Path absolute = destination.toAbsolutePath().normalize();
        Path parent = absolute.getParent();
        if (parent == null) throw new IOException("WAV destination needs a parent directory.");
        Files.createDirectories(parent);
        Path temporary = Files.createTempFile(parent, ".mrs-wav-", ".tmp");
        boolean moved = false;
        try {
            try (var output = Files.newOutputStream(temporary)) {
                ByteBuffer header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
                header.put(new byte[]{'R','I','F','F'});
                header.putInt((int) riffBytes);
                header.put(new byte[]{'W','A','V','E'});
                header.put(new byte[]{'f','m','t',' '});
                header.putInt(16);
                header.putShort((short) (floatingPoint ? 3 : 1));
                header.putShort((short) channels);
                header.putInt(sampleRate);
                header.putInt(Math.multiplyExact(sampleRate, channels * bytesPerSample));
                header.putShort((short) (channels * bytesPerSample));
                header.putShort((short) bitsPerSample);
                header.put(new byte[]{'d','a','t','a'});
                header.putInt((int) dataBytes);
                output.write(header.array());

                ByteBuffer block = ByteBuffer.allocate(64 * 1024).order(ByteOrder.LITTLE_ENDIAN);
                java.util.SplittableRandom random = new java.util.SplittableRandom(
                        0x4D5253L ^ sampleRate ^ channels ^ bitsPerSample ^ interleaved.length);
                for (float value : interleaved) {
                    float sample = Math.max(-1.0f, Math.min(1.0f, value));
                    double noiseLsb = dither ? random.nextDouble() - random.nextDouble() : 0.0;
                    if (block.remaining() < bytesPerSample) {
                        output.write(block.array(), 0, block.position());
                        block.clear();
                    }
                    if (floatingPoint) {
                        block.putFloat(sample);
                    } else if (bitsPerSample == 16) {
                        int pcm = sample <= -1.0f ? Short.MIN_VALUE
                                : (int) Math.max(Short.MIN_VALUE,
                                Math.min(Short.MAX_VALUE, Math.round(sample * Short.MAX_VALUE + noiseLsb)));
                        block.putShort((short) pcm);
                    } else {
                        int pcm = sample <= -1.0f ? -8_388_608
                                : (int) Math.max(-8_388_608,
                                Math.min(8_388_607, Math.round(sample * 8_388_607.0 + noiseLsb)));
                        block.put((byte) pcm);
                        block.put((byte) (pcm >>> 8));
                        block.put((byte) (pcm >>> 16));
                    }
                }
                if (block.position() > 0) output.write(block.array(), 0, block.position());
            }
            try {
                Files.move(temporary, absolute, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ignored) {
                Files.move(temporary, absolute, StandardCopyOption.REPLACE_EXISTING);
            }
            moved = true;
        } finally {
            if (!moved) Files.deleteIfExists(temporary);
        }
    }
}
