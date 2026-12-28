package com.danikcely.mrs.core.sampler;

/** Peak-normalization gain analysis for interleaved normalized PCM. Does not modify source samples. */
public final class AudioPeakNormalizer {
    private AudioPeakNormalizer() {}

    /**
     * Returns the linear gain required to reach a target peak in dBFS over a frame range.
     * Silence returns unity gain. The source buffer is never modified.
     */
    public static double gainForTarget(float[] interleaved, int channels,
                                       int startFrame, int endFrame, double targetDbfs) {
        if (interleaved == null || interleaved.length == 0)
            throw new IllegalArgumentException("PCM samples cannot be empty.");
        if (channels < 1 || channels > 2 || interleaved.length % channels != 0)
            throw new IllegalArgumentException("PCM channel count or frame alignment is invalid.");
        int frames = interleaved.length / channels;
        if (startFrame < 0 || endFrame <= startFrame || endFrame > frames)
            throw new IllegalArgumentException("Normalization frame range is invalid.");
        if (!Double.isFinite(targetDbfs) || targetDbfs > 0.0 || targetDbfs < -24.0)
            throw new IllegalArgumentException("Target peak must be between -24 and 0 dBFS.");

        double peak = 0.0;
        for (int frame = startFrame; frame < endFrame; frame++) {
            for (int channel = 0; channel < channels; channel++) {
                float sample = interleaved[frame * channels + channel];
                if (!Float.isFinite(sample) || sample < -1.0f || sample > 1.0f)
                    throw new IllegalArgumentException("PCM samples must be finite and normalized.");
                peak = Math.max(peak, Math.abs((double) sample));
            }
        }
        if (peak == 0.0) return 1.0;
        return Math.pow(10.0, targetDbfs / 20.0) / peak;
    }
}
