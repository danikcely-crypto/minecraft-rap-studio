package com.danikcely.mrs.core.sampler;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** Writes interleaved normalized float PCM as a standards-compliant 32-bit IEEE-float WAV file. */
public final class WavFileWriter {
    private static final long MAX_RIFF_BYTES = 0xFFFF_FFFFL;

    private WavFileWriter() {}

    public static void writeFloat32(Path destination, float[] interleaved, int sampleRate, int channels)
            throws IOException {
        if (destination == null || interleaved == null)
            throw new IllegalArgumentException("Destination and PCM data are required.");
        if (sampleRate < 8000 || sampleRate > 384000)
            throw new IllegalArgumentException("Sample rate must be between 8 and 384 kHz.");
        if (channels != 1 && channels != 2)
            throw new IllegalArgumentException("WAV output must be mono or stereo.");
        if (interleaved.length == 0 || interleaved.length % channels != 0)
            throw new IllegalArgumentException("PCM data must contain complete non-empty frames.");
        long dataBytes = (long) interleaved.length * Float.BYTES;
        long riffBytes = 36L + dataBytes;
        if (riffBytes > MAX_RIFF_BYTES)
            throw new IOException("PCM data exceeds the classic RIFF/WAV 4 GiB limit.");
        for (float sample : interleaved) {
            if (!Float.isFinite(sample))
                throw new IllegalArgumentException("PCM data contains a non-finite sample.");
        }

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
                header.putShort((short) 3); // WAVE_FORMAT_IEEE_FLOAT
                header.putShort((short) channels);
                header.putInt(sampleRate);
                header.putInt(Math.multiplyExact(sampleRate, channels * Float.BYTES));
                header.putShort((short) (channels * Float.BYTES));
                header.putShort((short) 32);
                header.put(new byte[]{'d','a','t','a'});
                header.putInt((int) dataBytes);
                output.write(header.array());

                ByteBuffer block = ByteBuffer.allocate(64 * 1024).order(ByteOrder.LITTLE_ENDIAN);
                for (float sample : interleaved) {
                    if (block.remaining() < Float.BYTES) {
                        output.write(block.array(), 0, block.position());
                        block.clear();
                    }
                    block.putFloat(Math.max(-1.0f, Math.min(1.0f, sample)));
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
