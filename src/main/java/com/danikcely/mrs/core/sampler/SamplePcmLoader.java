package com.danikcely.mrs.core.sampler;

import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.UnsupportedAudioFileException;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Bounded Java Sound decoder that converts a managed sample into interleaved float PCM. */
public final class SamplePcmLoader {
    public static final long DEFAULT_MAX_FRAMES = 8_000_000L;
    private static final long MAX_SOURCE_BYTES = 512L * 1024 * 1024;

    private SamplePcmLoader() {}

    public static SamplePcmData load(Path path) throws IOException {
        return load(path, DEFAULT_MAX_FRAMES);
    }

    public static SamplePcmData load(Path path, long maxFrames) throws IOException {
        if (path == null || !Files.isRegularFile(path)) throw new IOException("Sample file does not exist.");
        if (maxFrames < 1 || maxFrames > 32_000_000L)
            throw new IllegalArgumentException("Decoded frame limit must be between 1 and 32 million.");
        if (Files.size(path) > MAX_SOURCE_BYTES) throw new IOException("Sample exceeds the 512 MiB source limit.");
        try (AudioInputStream source = AudioSystem.getAudioInputStream(path.toFile())) {
            var original = source.getFormat();
            float rate = original.getSampleRate();
            int channels = original.getChannels();
            if (!Float.isFinite(rate) || rate < 8000 || rate > 384000 || channels < 1 || channels > 2)
                throw new IOException("Sampler supports mono/stereo audio between 8 and 384 kHz.");
            var pcm = new javax.sound.sampled.AudioFormat(
                    javax.sound.sampled.AudioFormat.Encoding.PCM_SIGNED,
                    rate, 16, channels, channels * 2, rate, false);
            if (!AudioSystem.isConversionSupported(pcm, original))
                throw new IOException("No installed decoder can convert this audio format to PCM.");
            try (AudioInputStream decoded = AudioSystem.getAudioInputStream(pcm, source);
                 ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
                int frameSize = pcm.getFrameSize();
                byte[] buffer = new byte[16 * 1024];
                long totalFrames = 0;
                int read;
                while ((read = decoded.read(buffer)) != -1) {
                    if (read == 0) continue;
                    if ((long) bytes.size() + read > maxFrames * frameSize)
                        throw new IOException("Decoded sample exceeds the configured frame limit.");
                    bytes.write(buffer, 0, read);
                    totalFrames += read / frameSize;
                }
                byte[] data = bytes.toByteArray();
                if (data.length == 0 || data.length % frameSize != 0)
                    throw new IOException("Decoded sample has incomplete or empty PCM frames.");
                float[] samples = new float[data.length / 2];
                for (int i = 0; i < samples.length; i++) {
                    int value = (short) ((data[i * 2] & 0xff) | (data[i * 2 + 1] << 8));
                    samples[i] = value / 32768.0f;
                }
                return new SamplePcmData(rate, channels, samples);
            }
        } catch (UnsupportedAudioFileException exception) {
            throw new IOException("Unsupported audio file or missing decoder.", exception);
        }
    }
}
