package com.danikcely.mrs.audio;

import com.danikcely.mrs.audio.api.AudioDeviceInfo;
import com.danikcely.mrs.audio.api.AudioEngine;
import com.danikcely.mrs.audio.api.AudioFormatSpec;
import com.danikcely.mrs.audio.api.AudioRenderSource;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.Mixer;
import javax.sound.sampled.SourceDataLine;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * First desktop PCM output backend using the Java Sound API.
 * Rendering happens on a dedicated daemon thread, never on the Minecraft UI thread.
 */
public final class JavaSoundAudioEngine implements AudioEngine {
    private AudioFormatSpec format;
    private SourceDataLine line;
    private AudioRenderSource source;
    private Thread worker;
    private final AtomicBoolean running = new AtomicBoolean();
    private volatile boolean drainOnExit;

    public synchronized void setRenderSource(AudioRenderSource source) {
        if (running.get()) throw new IllegalStateException("Stop audio before replacing its render source.");
        this.source = Objects.requireNonNull(source, "source");
    }

    @Override
    public List<AudioDeviceInfo> devices() {
        List<AudioDeviceInfo> result = new ArrayList<>();
        Mixer.Info[] mixers = AudioSystem.getMixerInfo();
        for (int i = 0; i < mixers.length; i++) {
            Mixer mixer = AudioSystem.getMixer(mixers[i]);
            DataLine.Info target = new DataLine.Info(SourceDataLine.class, null);
            if (mixer.isLineSupported(target)) {
                result.add(new AudioDeviceInfo(deviceId(i, mixers[i]), mixers[i].getName(),
                        AudioDeviceInfo.Direction.OUTPUT, 2));
            }
        }
        return List.copyOf(result);
    }

    @Override
    public synchronized void open(AudioDeviceInfo output, AudioFormatSpec format) {
        Objects.requireNonNull(output, "output");
        Objects.requireNonNull(format, "format");
        if (running.get()) throw new IllegalStateException("Stop audio before opening another device.");
        closeLine();
        if (output.direction() == AudioDeviceInfo.Direction.INPUT)
            throw new IllegalArgumentException("Selected device is input-only.");
        Mixer.Info selected = findMixer(output.id());
        if (selected == null) throw new IllegalArgumentException("Output device is no longer available.");
        AudioFormat javaFormat = toJavaFormat(format);
        DataLine.Info info = new DataLine.Info(SourceDataLine.class, javaFormat);
        try {
            line = (SourceDataLine) AudioSystem.getMixer(selected).getLine(info);
            line.open(javaFormat, Math.multiplyExact(format.bufferFrames(), javaFormat.getFrameSize()) * 4);
            this.format = format;
        } catch (LineUnavailableException | IllegalArgumentException exception) {
            closeLine();
            throw new IllegalStateException("Could not open audio output: " + output.name(), exception);
        }
    }

    @Override
    public synchronized void start() {
        if (running.get()) return;
        if (worker != null && worker.isAlive()) {
            stop();
            if (worker != null && worker.isAlive())
                throw new IllegalStateException("Previous audio worker did not stop in time.");
        }
        if (line == null || format == null) throw new IllegalStateException("Open an output device first.");
        if (source == null) throw new IllegalStateException("Set an audio render source first.");
        drainOnExit = false;
        running.set(true);
        line.start();
        worker = new Thread(this::renderLoop, "MRS-Audio-Output");
        worker.setDaemon(true);
        worker.start();
    }

    private void renderLoop() {
        int channels = format.channels();
        int frames = format.bufferFrames();
        float[] pcm = new float[Math.multiplyExact(frames, channels)];
        byte[] bytes = new byte[Math.multiplyExact(pcm.length, format.bitsPerSample() / 8)];
        while (running.get()) {
            java.util.Arrays.fill(pcm, 0.0f);
            try {
                source.render(pcm, frames);
                encodePcm(pcm, format.bitsPerSample(), bytes);
                int offset = 0;
                while (offset < bytes.length && running.get()) {
                    int written = line.write(bytes, offset, bytes.length - offset);
                    if (written <= 0) break;
                    offset += written;
                }
                if (source.isFinished() && running.get()) {
                    drainOnExit = true;
                    running.set(false);
                    break;
                }
            } catch (RuntimeException exception) {
                running.set(false);
                break;
            }
        }
        if (line != null) {
            if (drainOnExit) line.drain();
            line.stop();
        }
    }

    static AudioFormat toJavaFormat(AudioFormatSpec spec) {
        return new AudioFormat(AudioFormat.Encoding.PCM_SIGNED, spec.sampleRate(), spec.bitsPerSample(),
                spec.channels(), spec.channels() * (spec.bitsPerSample() / 8), spec.sampleRate(), false);
    }

    static void encodePcm(float[] input, int bits, byte[] output) {
        int bytesPerSample = bits / 8;
        if ((bits != 16 && bits != 24 && bits != 32)
                || output.length != input.length * bytesPerSample)
            throw new IllegalArgumentException("PCM output buffer does not match the selected bit depth.");
        int offset = 0;
        for (float sample : input) {
            if (!Float.isFinite(sample)) throw new IllegalArgumentException("PCM contains a non-finite sample.");
            double normalized = Math.max(-1.0, Math.min(1.0, sample));
            long maximum = (1L << (bits - 1)) - 1;
            long minimum = -(1L << (bits - 1));
            long value = normalized <= -1.0 ? minimum : Math.round(normalized * maximum);
            for (int b = 0; b < bytesPerSample; b++) output[offset++] = (byte) (value >>> (8 * b));
        }
    }

    @Override public boolean isRunning() { return running.get(); }

    @Override
    public synchronized void stop() {
        running.set(false);
        drainOnExit = false;
        Thread active = worker;
        if (active != null && active != Thread.currentThread()) {
            if (line != null) {
                line.flush();
                line.stop();
            }
            try { active.join(2000); }
            catch (InterruptedException exception) { Thread.currentThread().interrupt(); }
            if (!active.isAlive()) worker = null;
        } else if (line != null) {
            line.flush();
            line.stop();
        }
    }

    @Override
    public synchronized void close() {
        stop();
        closeLine();
        format = null;
    }

    private void closeLine() {
        if (line != null) {
            line.close();
            line = null;
        }
    }

    private static Mixer.Info findMixer(String id) {
        Mixer.Info[] mixers = AudioSystem.getMixerInfo();
        for (int i = 0; i < mixers.length; i++)
            if (deviceId(i, mixers[i]).equals(id)) return mixers[i];
        return null;
    }

    private static String deviceId(int index, Mixer.Info info) {
        return index + ":" + info.getName() + ":" + info.getVendor();
    }
}
