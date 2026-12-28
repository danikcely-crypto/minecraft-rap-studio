package com.danikcely.mrs.audio;

import java.util.Objects;

/**
 * Lightweight block meter for interleaved stereo PCM.
 * Intended for one audio-render writer and lock-free snapshot readers.
 */
public final class StereoLevelMeter {
    public record Snapshot(double leftPeak, double rightPeak,
                           double leftRms, double rightRms,
                           double leftPeakHold, double rightPeakHold,
                           boolean clipping, long framesAnalyzed) {
        public static Snapshot silence() {
            return new Snapshot(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, false, 0);
        }
    }

    private final int sampleRate;
    private final long holdFrames;
    private final double releaseDbPerSecond;
    private long leftHoldRemaining;
    private long rightHoldRemaining;
    private double leftHeldPeak;
    private double rightHeldPeak;
    private long framesAnalyzed;
    private volatile Snapshot snapshot = Snapshot.silence();

    public StereoLevelMeter(int sampleRate, double peakHoldSeconds, double releaseDbPerSecond) {
        if (sampleRate < 8000 || sampleRate > 192000)
            throw new IllegalArgumentException("Sample rate must be between 8000 and 192000 Hz.");
        if (!Double.isFinite(peakHoldSeconds) || peakHoldSeconds < 0.0 || peakHoldSeconds > 10.0)
            throw new IllegalArgumentException("Peak hold must be between 0 and 10 seconds.");
        if (!Double.isFinite(releaseDbPerSecond) || releaseDbPerSecond <= 0.0 || releaseDbPerSecond > 120.0)
            throw new IllegalArgumentException("Release must be between 0 and 120 dB per second.");
        this.sampleRate = sampleRate;
        this.holdFrames = Math.round(peakHoldSeconds * sampleRate);
        this.releaseDbPerSecond = releaseDbPerSecond;
    }

    /** Analyzes exactly frameCount stereo frames and publishes one immutable snapshot. */
    public Snapshot process(float[] interleaved, int frameCount) {
        Objects.requireNonNull(interleaved, "interleaved");
        if (frameCount < 0 || (long) frameCount * 2 > interleaved.length)
            throw new IllegalArgumentException("Input buffer is too small for stereo frames.");
        if (frameCount == 0) return snapshot;

        double leftPeak = 0.0, rightPeak = 0.0;
        double leftSquares = 0.0, rightSquares = 0.0;
        for (int frame = 0; frame < frameCount; frame++) {
            double left = interleaved[frame * 2];
            double right = interleaved[frame * 2 + 1];
            if (!Double.isFinite(left) || !Double.isFinite(right))
                throw new IllegalArgumentException("Meter input contains a non-finite sample.");
            leftPeak = Math.max(leftPeak, Math.abs(left));
            rightPeak = Math.max(rightPeak, Math.abs(right));
            leftSquares += left * left;
            rightSquares += right * right;
        }

        leftHeldPeak = updateHold(leftHeldPeak, leftPeak, true, frameCount);
        rightHeldPeak = updateHold(rightHeldPeak, rightPeak, false, frameCount);
        framesAnalyzed = Math.addExact(framesAnalyzed, frameCount);
        snapshot = new Snapshot(leftPeak, rightPeak,
                Math.sqrt(leftSquares / frameCount), Math.sqrt(rightSquares / frameCount),
                leftHeldPeak, rightHeldPeak, leftPeak > 1.0 || rightPeak > 1.0, framesAnalyzed);
        return snapshot;
    }

    public Snapshot snapshot() { return snapshot; }

    private double updateHold(double held, double current, boolean left, int frames) {
        if (current >= held) {
            if (left) leftHoldRemaining = holdFrames;
            else rightHoldRemaining = holdFrames;
            return current;
        }
        long remaining = left ? leftHoldRemaining : rightHoldRemaining;
        if (remaining > 0) {
            remaining = Math.max(0, remaining - frames);
            if (left) leftHoldRemaining = remaining;
            else rightHoldRemaining = remaining;
            return held;
        }
        double release = Math.pow(10.0, -releaseDbPerSecond * frames / sampleRate / 20.0);
        return held * release;
    }
}
