package com.danikcely.mrs.audio;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.TargetDataLine;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;

/**
 * Captures the default Java Sound microphone input to a streaming 16-bit PCM WAV file.
 * Audio is written incrementally on a daemon thread; recording does not accumulate in memory.
 */
public final class MicrophoneRecorder implements AutoCloseable {
    private static final long MAX_WAV_DATA_BYTES = 0xFFFF_FFFFL - 36L;
    private static final int BUFFER_BYTES = 8192;

    public record Result(Path file, long frames, int sampleRate, int channels) {}

    private volatile boolean recording;
    private volatile IOException failure;
    private volatile Result result;
    private volatile TargetDataLine line;
    private volatile Thread worker;
    private volatile Path destination;

    public synchronized void start(Path output, int sampleRate, int channels) throws IOException {
        Objects.requireNonNull(output, "output");
        if (recording || (worker != null && worker.isAlive()))
            throw new IllegalStateException("A microphone recording is already active.");
        if (sampleRate < 8000 || sampleRate > 192000)
            throw new IllegalArgumentException("Recording sample rate must be between 8000 and 192000 Hz.");
        if (channels < 1 || channels > 2)
            throw new IllegalArgumentException("Microphone recording supports mono or stereo input.");

        Path file = output.toAbsolutePath().normalize();
        Path parent = file.getParent();
        if (parent == null) throw new IOException("Recording destination must have a parent directory.");
        Files.createDirectories(parent);
        if (Files.exists(file)) throw new IOException("Recording destination already exists: " + file);

        AudioFormat format = new AudioFormat(AudioFormat.Encoding.PCM_SIGNED,
                sampleRate, 16, channels, channels * 2, sampleRate, false);
        DataLine.Info info = new DataLine.Info(TargetDataLine.class, format);
        TargetDataLine input;
        try {
            input = (TargetDataLine) AudioSystem.getLine(info);
            input.open(format, BUFFER_BYTES * 4);
        } catch (LineUnavailableException | IllegalArgumentException exception) {
            throw new IOException("Could not open the default microphone input.", exception);
        }

        try {
            Files.createFile(file);
            RandomAccessFile wav = new RandomAccessFile(file.toFile(), "rw");
            writeWavHeader(wav, sampleRate, channels, 0);
            wav.getFD().sync();
            this.destination = file;
            this.failure = null;
            this.result = null;
            this.line = input;
            this.recording = true;
            Thread capture = new Thread(() -> capture(input, wav, file, sampleRate, channels),
                    "MRS-Microphone-Recorder");
            capture.setDaemon(true);
            this.worker = capture;
            input.start();
            capture.start();
        } catch (IOException | RuntimeException exception) {
            input.close();
            Files.deleteIfExists(file);
            if (exception instanceof IOException io) throw io;
            throw exception;
        }
    }

    private void capture(TargetDataLine input, RandomAccessFile wav, Path file,
                         int sampleRate, int channels) {
        byte[] buffer = new byte[BUFFER_BYTES];
        long dataBytes = 0;
        IOException problem = null;
        int frameSize = channels * 2;
        try {
            while (recording) {
                int read = input.read(buffer, 0, buffer.length);
                if (read < 0) break;
                if (read == 0) continue;
                int aligned = read - read % frameSize;
                if (aligned == 0) continue;
                if (dataBytes + aligned > MAX_WAV_DATA_BYTES)
                    throw new IOException("WAV recording reached the 4 GiB RIFF size limit.");
                wav.write(buffer, 0, aligned);
                dataBytes += aligned;
            }
        } catch (IOException exception) {
            if (recording) problem = exception;
        } finally {
            recording = false;
            try {
                writeWavHeader(wav, sampleRate, channels, dataBytes);
                wav.getFD().sync();
            } catch (IOException exception) {
                if (problem == null) problem = exception;
                else problem.addSuppressed(exception);
            }
            try { wav.close(); }
            catch (IOException exception) {
                if (problem == null) problem = exception;
                else problem.addSuppressed(exception);
            }
            input.close();
            line = null;
            if (dataBytes == 0 && problem == null)
                problem = new IOException("No audio frames were captured.");
            if (problem != null) failure = problem;
            else result = new Result(file, dataBytes / frameSize, sampleRate, channels);
        }
    }

    public boolean isRecording() { return recording; }
    public Path destination() { return destination; }

    /** Stops capture and waits for the WAV header to be finalized before returning. */
    public Result stop() throws IOException {
        Thread active;
        TargetDataLine input;
        synchronized (this) {
            active = worker;
            if (active == null) throw new IllegalStateException("No microphone recording has been started.");
            recording = false;
            input = line;
            if (input != null) {
                input.stop();
                input.close();
            }
        }
        if (active != Thread.currentThread()) {
            try { active.join(5000); }
            catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw new IOException("Interrupted while finishing microphone recording.", exception);
            }
        }
        if (active.isAlive()) throw new IOException("Microphone capture did not stop in time.");
        IOException problem = failure;
        if (problem != null) throw problem;
        Result completed = result;
        if (completed == null) throw new IOException("Microphone recording did not produce a WAV file.");
        return completed;
    }

    @Override public synchronized void close() {
        try {
            if (worker != null && worker.isAlive()) stop();
        } catch (IOException ignored) {
            // The caller can inspect the resulting file; close is a best-effort lifecycle hook.
        }
    }

    static void writeWavHeader(RandomAccessFile file, int sampleRate, int channels, long dataBytes)
            throws IOException {
        if (sampleRate <= 0 || channels < 1 || channels > 2 || dataBytes < 0
                || dataBytes > MAX_WAV_DATA_BYTES || dataBytes % (channels * 2L) != 0)
            throw new IllegalArgumentException("Invalid PCM WAV header values.");
        long byteRate = (long) sampleRate * channels * 2;
        if (byteRate > 0xFFFF_FFFFL) throw new IllegalArgumentException("PCM WAV byte rate exceeds RIFF limits.");
        file.seek(0);
        file.writeBytes("RIFF");
        writeLittleEndianInt(file, (int) (36 + dataBytes));
        file.writeBytes("WAVE");
        file.writeBytes("fmt ");
        writeLittleEndianInt(file, 16);
        writeLittleEndianShort(file, 1);
        writeLittleEndianShort(file, channels);
        writeLittleEndianInt(file, sampleRate);
        writeLittleEndianInt(file, (int) byteRate);
        writeLittleEndianShort(file, channels * 2);
        writeLittleEndianShort(file, 16);
        file.writeBytes("data");
        writeLittleEndianInt(file, (int) dataBytes);
    }

    private static void writeLittleEndianShort(RandomAccessFile file, int value) throws IOException {
        file.write(value & 0xFF);
        file.write((value >>> 8) & 0xFF);
    }

    private static void writeLittleEndianInt(RandomAccessFile file, int value) throws IOException {
        file.write(value & 0xFF);
        file.write((value >>> 8) & 0xFF);
        file.write((value >>> 16) & 0xFF);
        file.write((value >>> 24) & 0xFF);
    }
}
