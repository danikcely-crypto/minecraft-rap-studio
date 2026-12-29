package com.danikcely.mrs.audio;

import com.danikcely.mrs.audio.api.AudioRenderSource;
import java.util.Objects;

/** First-order stereo DC blocker for removing microphone/interface offset. */
public final class StereoDcBlockerAudioRenderSource implements AudioRenderSource {
    private final AudioRenderSource source;
    private final int sampleRate;
    private volatile float cutoffHz = 10.0f;
    private volatile float coefficient;
    private float previousInputLeft, previousInputRight;
    private float previousOutputLeft, previousOutputRight;

    public StereoDcBlockerAudioRenderSource(AudioRenderSource source, int sampleRate) {
        this.source = Objects.requireNonNull(source, "source");
        if (sampleRate < 8000 || sampleRate > 192000) {
            throw new IllegalArgumentException("Sample rate must be between 8 and 192 kHz.");
        }
        this.sampleRate = sampleRate;
        recalculate();
    }

    public synchronized void setCutoffHz(float value) {
        if (!Float.isFinite(value) || value < 1.0f || value > Math.min(40.0f, sampleRate * 0.1f)) {
            throw new IllegalArgumentException("Cutoff must be between 1 Hz and the lower of 40 Hz or 10% of sample rate.");
        }
        cutoffHz = value;
        recalculate();
    }

    public float cutoffHz() { return cutoffHz; }

    @Override
    public void render(float[] output, int frameCount) {
        Objects.requireNonNull(output, "output");
        if (frameCount < 0 || (long) frameCount * 2 > output.length) {
            throw new IllegalArgumentException("Output buffer is too small for stereo frames.");
        }
        source.render(output, frameCount);
        float r = coefficient;
        float xL = previousInputLeft, xR = previousInputRight;
        float yL = previousOutputLeft, yR = previousOutputRight;
        for (int i = 0; i < frameCount; i++) {
            int index = i * 2;
            float inputL = finiteOrZero(output[index]);
            float inputR = finiteOrZero(output[index + 1]);
            float outputL = inputL - xL + r * yL;
            float outputR = inputR - xR + r * yR;
            xL = inputL; xR = inputR;
            yL = finiteOrZero(outputL); yR = finiteOrZero(outputR);
            output[index] = yL;
            output[index + 1] = yR;
        }
        previousInputLeft = xL; previousInputRight = xR;
        previousOutputLeft = yL; previousOutputRight = yR;
    }

    private synchronized void recalculate() {
        coefficient = (float) Math.exp(-2.0 * Math.PI * cutoffHz / sampleRate);
    }

    private static float finiteOrZero(float value) {
        return Float.isFinite(value) ? value : 0.0f;
    }

    @Override public boolean isFinished() { return source.isFinished(); }
}
