package com.danikcely.mrs.core.sampler;

import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.SourceDataLine;
import javax.sound.sampled.UnsupportedAudioFileException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;

/** Asynchronous, streaming sample audition using the platform's Java Sound output device. */
public final class SamplePreviewPlayer implements AutoCloseable {
    private volatile SourceDataLine activeLine;
    private volatile AtomicBoolean cancellation = new AtomicBoolean();
    private volatile String lastError = "";

    public synchronized void play(Path source) throws IOException {
        if (source == null || !Files.isRegularFile(source))
            throw new IOException("Sample file does not exist.");
        stop();
        AtomicBoolean token = new AtomicBoolean();
        cancellation = token;
        lastError = "";
        Thread worker = new Thread(() -> stream(source, token), "mrs-sample-preview");
        worker.setDaemon(true);
        worker.start();
    }

    public synchronized void stop() {
        cancellation.set(true);
        SourceDataLine line = activeLine;
        activeLine = null;
        if (line != null) {
            line.stop();
            line.flush();
            line.close();
        }
    }

    public String lastError() { return lastError; }

    private void stream(Path source, AtomicBoolean token) {
        SourceDataLine line = null;
        try (AudioInputStream input = AudioSystem.getAudioInputStream(source.toFile())) {
            var original = input.getFormat();
            int channels = original.getChannels();
            float sampleRate = original.getSampleRate();
            if (channels < 1 || channels > 2 || !Float.isFinite(sampleRate)
                    || sampleRate < 8000 || sampleRate > 192000)
                throw new IOException("Preview supports mono/stereo audio between 8 and 192 kHz.");
            var pcm = new javax.sound.sampled.AudioFormat(
                    javax.sound.sampled.AudioFormat.Encoding.PCM_SIGNED,
                    sampleRate, 16, channels, channels * 2, sampleRate, false);
            if (!AudioSystem.isConversionSupported(pcm, original))
                throw new IOException("No decoder can convert this sample for preview.");
            try (AudioInputStream decoded = AudioSystem.getAudioInputStream(pcm, input)) {
                DataLine.Info info = new DataLine.Info(SourceDataLine.class, pcm);
                line = (SourceDataLine) AudioSystem.getLine(info);
                synchronized (this) {
                    if (token.get()) {
                        line.close();
                        return;
                    }
                    activeLine = line;
                }
                line.open(pcm);
                line.start();
                byte[] buffer = new byte[16 * 1024];
                int read;
                while (!token.get() && (read = decoded.read(buffer, 0, buffer.length)) != -1) {
                    if (read > 0) line.write(buffer, 0, read);
                }
                if (!token.get()) line.drain();
            }
        } catch (UnsupportedAudioFileException | LineUnavailableException | IOException
                 | IllegalArgumentException exception) {
            if (!token.get()) lastError = exception.getMessage() == null
                    ? "Sample preview failed." : exception.getMessage();
        } finally {
            if (line != null) {
                line.stop();
                line.flush();
                line.close();
                synchronized (this) {
                    if (activeLine == line) activeLine = null;
                }
            }
        }
    }

    @Override public void close() { stop(); }
}
