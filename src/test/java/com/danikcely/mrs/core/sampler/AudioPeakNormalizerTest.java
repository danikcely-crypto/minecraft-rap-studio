package com.danikcely.mrs.core.sampler;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AudioPeakNormalizerTest {
    @Test void calculatesGainToTargetPeakWithoutChangingSource() {
        float[] pcm = {0.25f, -0.5f, 0.1f, 0.2f};
        float[] original = pcm.clone();
        double gain = AudioPeakNormalizer.gainForTarget(pcm, 2, 0, 2, -1.0);
        assertEquals(Math.pow(10.0, -1.0 / 20.0) / 0.5, gain, 1.0e-9);
        assertArrayEquals(original, pcm);
    }

    @Test void analyzesOnlySelectedTrimmedFrameRange() {
        float[] pcm = {1.0f, 0.8f, 0.2f, -0.1f};
        double gain = AudioPeakNormalizer.gainForTarget(pcm, 1, 2, 4, -1.0);
        assertEquals(Math.pow(10.0, -1.0 / 20.0) / (double) 0.2f, gain, 1.0e-9);
    }

    @Test void silenceReturnsUnityGain() {
        assertEquals(1.0, AudioPeakNormalizer.gainForTarget(new float[]{0, 0}, 1, 0, 2, -1.0));
    }

    @Test void rejectsInvalidRangesAndTargets() {
        assertThrows(IllegalArgumentException.class,
                () -> AudioPeakNormalizer.gainForTarget(new float[]{0.2f}, 1, 1, 1, -1));
        assertThrows(IllegalArgumentException.class,
                () -> AudioPeakNormalizer.gainForTarget(new float[]{0.2f}, 1, 0, 1, 1));
    }
}
