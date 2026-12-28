package com.danikcely.mrs.core.sampler;

import java.util.Objects;
import java.util.UUID;

/** Maps a sample asset to a keyboard/velocity range with optional looping and tuning. */
public record SampleRegion(UUID id, UUID assetId, int rootKey, int lowKey, int highKey,
                           int lowVelocity, int highVelocity, double gain, int tuningCents,
                           boolean loopEnabled, long loopStartFrame, long loopEndFrame, boolean reverse) {
    public SampleRegion {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(assetId, "assetId");
        if (rootKey < 0 || rootKey > 127 || lowKey < 0 || highKey > 127
                || lowKey > rootKey || rootKey > highKey)
            throw new IllegalArgumentException("Key range must contain the root key within MIDI 0..127.");
        if (lowVelocity < 1 || highVelocity > 127 || lowVelocity > highVelocity)
            throw new IllegalArgumentException("Velocity range must be within MIDI 1..127.");
        if (!Double.isFinite(gain) || gain < 0 || gain > 4)
            throw new IllegalArgumentException("Region gain must be between 0 and 4.");
        if (tuningCents < -1200 || tuningCents > 1200)
            throw new IllegalArgumentException("Tuning must be between -1200 and 1200 cents.");
        if (loopStartFrame < 0 || loopEndFrame < 0)
            throw new IllegalArgumentException("Loop positions cannot be negative.");
        if (loopEnabled && loopEndFrame <= loopStartFrame)
            throw new IllegalArgumentException("Enabled sample loop must have positive length.");
    }

    public SampleRegion withKeyRange(int low, int high) {
        return new SampleRegion(id, assetId, rootKey, low, high, lowVelocity, highVelocity,
                gain, tuningCents, loopEnabled, loopStartFrame, loopEndFrame, reverse);
    }

    public SampleRegion withVelocityRange(int low, int high) {
        return new SampleRegion(id, assetId, rootKey, lowKey, highKey, low, high,
                gain, tuningCents, loopEnabled, loopStartFrame, loopEndFrame, reverse);
    }

    public SampleRegion withGain(double value) {
        return new SampleRegion(id, assetId, rootKey, lowKey, highKey, lowVelocity, highVelocity,
                value, tuningCents, loopEnabled, loopStartFrame, loopEndFrame, reverse);
    }

    public SampleRegion withTuningCents(int value) {
        return new SampleRegion(id, assetId, rootKey, lowKey, highKey, lowVelocity, highVelocity,
                gain, value, loopEnabled, loopStartFrame, loopEndFrame, reverse);
    }

    public SampleRegion withReverse(boolean enabled) {
        return new SampleRegion(id, assetId, rootKey, lowKey, highKey, lowVelocity, highVelocity,
                gain, tuningCents, loopEnabled, loopStartFrame, loopEndFrame, enabled);
    }

    public SampleRegion withRootKey(int value) {
        return new SampleRegion(id, assetId, value, lowKey, highKey, lowVelocity, highVelocity,
                gain, tuningCents, loopEnabled, loopStartFrame, loopEndFrame, reverse);
    }

    public SampleRegion withLoop(boolean enabled, long startFrame, long endFrame) {
        return new SampleRegion(id, assetId, rootKey, lowKey, highKey, lowVelocity, highVelocity,
                gain, tuningCents, enabled, startFrame, endFrame, reverse);
    }
}
