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
    private volatile boolean loopEnabled;
    private volatile long loopStartFrame;
    private volatile long loopEndFrame;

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
        long position = cursor.get();
        if (loopEnabled) {
            if (position < loopStartFrame || position >= loopEndFrame) cursor.set(loopStartFrame);
        } else if (position >= frameCount()) {
            cursor.set(0);
        }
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
    public boolean isLoopEnabled() { return loopEnabled; }
    public long loopStartFrame() { return loopStartFrame; }
    public long loopEndFrame() { return loopEndFrame; }
    public StereoLevelMeter.Snapshot levels() { return levelMeter.snapshot(); }
    @Override public boolean isFinished() { return !loopEnabled && cursor.get() >= frameCount(); }

    /** Enables a half-open loop region [startFrame, endFrame). */
    public void setLoopRegion(long startFrame, long endFrame) {
        if (startFrame < 0 || endFrame <= startFrame || endFrame > frameCount())
            throw new IllegalArgumentException("Loop region must be a non-empty range inside the PCM buffer.");
        loopStartFrame = startFrame;
        loopEndFrame = endFrame;
        loopEnabled = true;
        long position = cursor.get();
        if (position < startFrame || position >= endFrame) cursor.compareAndSet(position, startFrame);
    }

    public void clearLoopRegion() {
        loopEnabled = false;
    }

    @Override
    public void render(float[] output, int frameCount) {
        Objects.requireNonNull(output, "output");
        if (frameCount < 0 || (long) output.length < (long) frameCount * 2)
            throw new IllegalArgumentException("Output buffer is too small for stereo frames.");
        Arrays.fill(output, 0, frameCount * 2, 0.0f);
        if (playing && frameCount > 0) {
            int writtenFrames = 0;
            while (writtenFrames < frameCount && playing) {
                boolean looping = loopEnabled;
                long start = cursor.get();
                long loopStart = loopStartFrame;
                long loopEnd = loopEndFrame;
                if (looping && (start < loopStart || start >= loopEnd)) {
                    if (!cursor.compareAndSet(start, loopStart)) continue;
                    start = loopStart;
                }

                long limit = looping ? loopEnd : this.frameCount();
                long available = Math.max(0, limit - start);
                if (available == 0) {
                    if (looping) {
                        cursor.compareAndSet(start, loopStart);
                        continue;
                    }
                    playing = false;
                    break;
                }

                int copiedFrames = (int) Math.min(frameCount - writtenFrames, available);
                int sourceOffset = Math.toIntExact(start * 2);
                int outputOffset = writtenFrames * 2;
                System.arraycopy(pcm, sourceOffset, output, outputOffset, copiedFrames * 2);
                // Do not overwrite a seek/stop performed concurrently by the UI thread.
                if (!cursor.compareAndSet(start, start + copiedFrames)) break;
                writtenFrames += copiedFrames;
                if (!loopEnabled && start + copiedFrames >= this.frameCount()) playing = false;
            }
        }
        levelMeter.process(output, frameCount);
    }
}
