package com.danikcely.mrs.audio.scheduling;

import java.util.List;
import java.util.Objects;

/** Synthesizes short, deterministic stereo metronome clicks into an interleaved float PCM buffer. */
public final class MetronomeClickRenderer {
    private static final double DOWNBEAT_FREQUENCY_HZ = 1760.0;
    private static final double BEAT_FREQUENCY_HZ = 1175.0;
    private static final double DOWNBEAT_AMPLITUDE = 0.72;
    private static final double BEAT_AMPLITUDE = 0.52;
    private static final double DECAY_PER_SECOND = 115.0;
    private static final double CLICK_SECONDS = 0.035;

    private MetronomeClickRenderer() {}

    /**
     * Renders clicks into a fresh stereo buffer. Clicks outside [0, frameCount)
     * are ignored; overlapping clicks are summed and softly limited to [-1, 1].
     */
    public static float[] render(List<MetronomeScheduler.Click> clicks, int sampleRate, long frameCount) {
        Objects.requireNonNull(clicks, "clicks");
        if (sampleRate < 8000 || sampleRate > 384000)
            throw new IllegalArgumentException("Sample rate must be between 8 and 384 kHz.");
        if (frameCount < 0 || frameCount > Integer.MAX_VALUE / 2)
            throw new IllegalArgumentException("Rendered click track is outside supported buffer size.");
        float[] output = new float[Math.toIntExact(frameCount * 2)];
        int clickFrames = Math.max(1, (int) Math.ceil(CLICK_SECONDS * sampleRate));
        for (MetronomeScheduler.Click click : clicks) {
            Objects.requireNonNull(click, "click");
            if (click.sampleFrame() >= frameCount) continue;
            int start = Math.toIntExact(click.sampleFrame());
            int end = (int) Math.min(frameCount, (long) start + clickFrames);
            double frequency = click.downbeat() ? DOWNBEAT_FREQUENCY_HZ : BEAT_FREQUENCY_HZ;
            double amplitude = click.downbeat() ? DOWNBEAT_AMPLITUDE : BEAT_AMPLITUDE;
            for (int frame = start; frame < end; frame++) {
                double elapsed = (frame - start) / (double) sampleRate;
                double envelope = Math.exp(-DECAY_PER_SECOND * elapsed);
                float sample = (float) (amplitude * envelope
                        * Math.sin(2.0 * Math.PI * frequency * elapsed));
                int index = frame * 2;
                output[index] = limit(output[index] + sample);
                output[index + 1] = limit(output[index + 1] + sample);
            }
        }
        return output;
    }

    private static float limit(float sample) {
        return Math.max(-1.0f, Math.min(1.0f, sample));
    }
}
