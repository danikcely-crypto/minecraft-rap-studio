package com.danikcely.mrs.audio.scheduling;

import com.danikcely.mrs.audio.api.AudioRenderSource;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * Immutable, chunk-readable stereo count-in audio source.
 * The click PCM is prepared once so the audio callback only copies samples.
 */
public final class MetronomeClickTrack implements AudioRenderSource {
    private final float[] pcm;
    private int cursorFrames;

    public MetronomeClickTrack(CountInScheduler.Plan plan, int sampleRate) {
        Objects.requireNonNull(plan, "plan");
        if (sampleRate < 8000 || sampleRate > 384000)
            throw new IllegalArgumentException("Sample rate must be between 8 and 384 kHz.");

        long firstFrame = plan.clicks().isEmpty()
                ? plan.recordingStartFrame() : plan.clicks().getFirst().sampleFrame();
        long frameCount = Math.max(0, plan.recordingStartFrame() - firstFrame);
        if (frameCount > Integer.MAX_VALUE / 2)
            throw new IllegalArgumentException("Count-in audio exceeds supported buffer size.");

        List<MetronomeScheduler.Click> relativeClicks = new ArrayList<>(plan.clicks().size());
        for (MetronomeScheduler.Click click : plan.clicks()) {
            if (click.sampleFrame() < firstFrame || click.sampleFrame() >= plan.recordingStartFrame())
                continue;
            relativeClicks.add(new MetronomeScheduler.Click(click.tick(),
                    click.sampleFrame() - firstFrame, click.beatInBar(), click.downbeat()));
        }
        this.pcm = MetronomeClickRenderer.render(relativeClicks, sampleRate, frameCount);
    }

    /** Copies the next stereo frames; any unused output tail is cleared to silence. */
    @Override
    public synchronized void render(float[] output, int frameCount) {
        Objects.requireNonNull(output, "output");
        if (frameCount < 0 || (long) output.length < (long) frameCount * 2)
            throw new IllegalArgumentException("Output buffer is too small for stereo frames.");
        Arrays.fill(output, 0, frameCount * 2, 0.0f);
        int available = pcm.length / 2 - cursorFrames;
        int copied = Math.min(frameCount, Math.max(0, available));
        if (copied > 0) {
            System.arraycopy(pcm, cursorFrames * 2, output, 0, copied * 2);
            cursorFrames += copied;
        }
    }

    @Override
    public synchronized boolean isFinished() {
        return cursorFrames >= pcm.length / 2;
    }

    public synchronized long positionFrames() {
        return cursorFrames;
    }

    public long frameCount() {
        return pcm.length / 2L;
    }
}
