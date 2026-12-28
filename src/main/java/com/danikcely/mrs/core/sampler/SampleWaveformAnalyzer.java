package com.danikcely.mrs.core.sampler;

import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.UnsupportedAudioFileException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

/** Streaming peak-envelope analysis for waveform rendering without loading the full sample into memory. */
public final class SampleWaveformAnalyzer {
    private static final long MAX_INPUT_BYTES = 512L * 1024 * 1024;

    private SampleWaveformAnalyzer() {}

    public static Waveform analyze(Path sample, int bucketCount) throws IOException {
        if (sample == null) throw new IllegalArgumentException("Sample path is required.");
        if (bucketCount < 1 || bucketCount > 65_536)
            throw new IllegalArgumentException("Waveform bucket count must be between 1 and 65536.");
        if (!Files.isRegularFile(sample)) throw new IOException("Sample is not a regular file.");
        if (Files.size(sample) > MAX_INPUT_BYTES) throw new IOException("Sample exceeds the 512 MiB analysis limit.");

        try (AudioInputStream source = AudioSystem.getAudioInputStream(sample.toFile())) {
            var inputFormat = source.getFormat();
            float rate = inputFormat.getSampleRate();
            int channels = inputFormat.getChannels();
            if (!Float.isFinite(rate) || rate <= 0 || channels < 1 || channels > 8)
                throw new IOException("Unsupported audio stream format.");
            var pcm = new javax.sound.sampled.AudioFormat(
                    javax.sound.sampled.AudioFormat.Encoding.PCM_SIGNED,
                    rate, 16, channels, channels * 2, rate, false);
            if (!AudioSystem.isConversionSupported(pcm, inputFormat))
                throw new IOException("No PCM decoder is available for this audio format.");
            try (AudioInputStream decoded = AudioSystem.getAudioInputStream(pcm, source)) {
                long frameCount = decoded.getFrameLength();
                if (frameCount <= 0 || frameCount == AudioSystem.NOT_SPECIFIED)
                    throw new IOException("Audio duration is unknown.");
                int actualBuckets = (int) Math.min(bucketCount, frameCount);
                float[] peaks = new float[actualBuckets];
                int frameSize = pcm.getFrameSize();
                byte[] buffer = new byte[Math.max(frameSize, (8192 / frameSize) * frameSize)];
                long frameIndex = 0;
                int carry = 0;
                while (true) {
                    int read = decoded.read(buffer, carry, buffer.length - carry);
                    if (read < 0) break;
                    int available = carry + read;
                    int complete = available / frameSize;
                    for (int frame = 0; frame < complete; frame++) {
                        int offset = frame * frameSize;
                        float peak = 0;
                        for (int channel = 0; channel < channels; channel++) {
                            int sampleOffset = offset + channel * 2;
                            int value = (short) ((buffer[sampleOffset] & 0xff)
                                    | (buffer[sampleOffset + 1] << 8));
                            peak = Math.max(peak, Math.abs(value / 32768.0f));
                        }
                        int bucket = (int) Math.min(actualBuckets - 1,
                                frameIndex * actualBuckets / frameCount);
                        peaks[bucket] = Math.max(peaks[bucket], peak);
                        frameIndex++;
                    }
                    carry = available - complete * frameSize;
                    if (carry > 0) System.arraycopy(buffer, complete * frameSize, buffer, 0, carry);
                }
                if (frameIndex == 0) throw new IOException("Decoded audio contains no frames.");
                return new Waveform(rate, channels, frameIndex, peaks);
            }
        } catch (UnsupportedAudioFileException exception) {
            throw new IOException("Unsupported audio file or missing decoder.", exception);
        }
    }

    public record Waveform(float sampleRate, int channels, long frameCount, float[] peaks) {
        public Waveform {
            if (!Float.isFinite(sampleRate) || sampleRate <= 0 || channels < 1 || frameCount < 1)
                throw new IllegalArgumentException("Invalid waveform metadata.");
            if (peaks == null || peaks.length == 0) throw new IllegalArgumentException("Waveform needs peak buckets.");
            peaks = Arrays.copyOf(peaks, peaks.length);
            for (float peak : peaks)
                if (!Float.isFinite(peak) || peak < 0 || peak > 1)
                    throw new IllegalArgumentException("Waveform peaks must be normalized between 0 and 1.");
        }
        @Override public float[] peaks() { return Arrays.copyOf(peaks, peaks.length); }
        public double durationSeconds() { return (double) frameCount / sampleRate; }
    }
}
