package com.danikcely.mrs.audio;

import com.danikcely.mrs.audio.api.AudioRenderSource;

import java.util.Arrays;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Thread-safe transport for an already-rendered interleaved stereo PCM buffer.
 * Control operations are lock-free; the audio worker only copies samples and advances a cursor.
 */
public final class PcmTransport implements AudioRenderSource {
    private final float[] pcm;
    private final AtomicLong cursor = new AtomicLong();
    private final StereoLevelMeter levelMeter;
    private volatile boolean playing;

    public PcmTransport(float[] interleavedStereoPcm) {
        this(interleavedStereoPcm, 44100);
    }

    public PcmTransport(float[] interleavedStereoPcm, int sampleRate) {
        Objects.requireNonNull(interleavedStereoPcm, "interleavedStereoPcm");
        this.levelMeter = new StereoLevelMeter(sampleRate, 0.75, 18.0);
        if (interleavedStereoPcm.length % 2 != 0)
            throw new IllegalArgumentException("Stereo PCM must contain complete frames.");
        this.pcm = Arrays.copyOf(interleavedStereoPcm, interleavedStereoPcm.length);
        for (float sample : pcm)
            if (!Float.isFinite(sample))
                throw new IllegalArgumentException("PCM contains a non-finite sample.");
    }

    public void play() {
        if (cursor.get() >= frameCount()) cursor.set(0);
        playing = true;
    }

    public void pause() { playing = false; }

    /** Stops playback and returns the playhead to the beginning. */
    public void stop() {
        playing = false;
        cursor.set(0);
    }

    public void seek(long frame) {
        if (frame < 0 || frame > frameCount())
            throw new IllegalArgumentException("Seek frame is outside the rendered audio.");
        cursor.set(frame);
    }

    public long positionFrames() { return cursor.get(); }
    public long frameCount() { return pcm.length / 2L; }
    public boolean isPlaying() { return playing; }
    public StereoLevelMeter.Snapshot levels() { return levelMeter.snapshot(); }
    @Override public boolean isFinished() { return cursor.get() >= frameCount(); }

    @Override
    public void render(float[] output, int frameCount) {
        Objects.requireNonNull(output, "output");
        if (frameCount < 0 || (long) output.length < (long) frameCount * 2)
            throw new IllegalArgumentException("Output buffer is too small for stereo frames.");
        Arrays.fill(output, 0, frameCount * 2, 0.0f);
        if (!playing || frameCount == 0) return;

        long start = cursor.get();
        long available = Math.max(0, this.frameCount() - start);
        int copiedFrames = (int) Math.min(frameCount, available);
        if (copiedFrames > 0) {
            System.arraycopy(pcm, Math.toIntExact(start * 2), output, 0, copiedFrames * 2);
            // Do not overwrite a seek/stop performed concurrently by the UI thread.
            if (cursor.compareAndSet(start, start + copiedFrames)
                    && start + copiedFrames >= this.frameCount()) {
                playing = false;
            }
        } else if (cursor.compareAndSet(start, start)) {
            // The snapshot was still current and already at EOF.
            playing = false;
        }
        levelMeter.process(output, frameCount);
    }
}
