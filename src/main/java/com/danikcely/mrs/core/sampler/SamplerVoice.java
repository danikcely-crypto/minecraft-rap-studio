package com.danikcely.mrs.core.sampler;

import java.util.Objects;
import java.util.UUID;

/** A single polyphonic sampler voice with linear interpolation and ADSR shaping. */
final class SamplerVoice {
    private enum Stage { ATTACK, DECAY, SUSTAIN, RELEASE, DONE }
    private final UUID noteId;
    private final int pitch;
    private final int velocity;
    private final SampleRegion region;
    private final SamplePcmData sample;
    private final double outputRate;
    private final AdsrEnvelope envelope;
    private final double increment;
    private double position;
    private double level;
    private double releaseStart;
    private long stageFrame;
    private Stage stage = Stage.ATTACK;
    private boolean released;

    SamplerVoice(UUID noteId, int pitch, int velocity, SampleRegion region,
                 SamplePcmData sample, double outputRate, AdsrEnvelope envelope) {
        this.noteId = Objects.requireNonNull(noteId);
        this.pitch = pitch;
        this.velocity = velocity;
        this.region = Objects.requireNonNull(region);
        this.sample = Objects.requireNonNull(sample);
        this.outputRate = outputRate;
        this.envelope = Objects.requireNonNull(envelope);
        double semitones = pitch - region.rootKey() + region.tuningCents() / 100.0;
        this.increment = sample.sampleRate() / outputRate * Math.pow(2.0, semitones / 12.0);
        this.position = region.reverse() ? sample.frameCount() - 1.0 : 0.0;
    }

    UUID noteId() { return noteId; }
    int pitch() { return pitch; }
    boolean isDone() { return stage == Stage.DONE; }

    void noteOff() {
        if (released || stage == Stage.DONE) return;
        released = true;
        releaseStart = level;
        stage = Stage.RELEASE;
        stageFrame = 0;
    }

    void render(float[] output, int offset, int frames) {
        int sampleFrames = sample.frameCount();
        int loopStart = (int) Math.min(sampleFrames - 1L, region.loopStartFrame());
        int loopEnd = region.loopEnabled()
                ? (int) Math.min(sampleFrames, region.loopEndFrame()) : sampleFrames;
        if (region.loopEnabled() && loopEnd <= loopStart) {
            stage = Stage.DONE;
            return;
        }
        float velocityGain = velocity / 127.0f;
        for (int frame = 0; frame < frames && stage != Stage.DONE; frame++) {
            if (position < 0 || position >= sampleFrames) {
                if (region.loopEnabled()) position = region.reverse() ? loopEnd - 1.0 : loopStart;
                else { stage = Stage.DONE; break; }
            }
            int first = Math.max(0, Math.min(sampleFrames - 1, (int) position));
            int second = Math.min(sampleFrames - 1, first + 1);
            double fraction = position - first;
            float left = interpolate(sample.sampleAt(first, 0), sample.sampleAt(second, 0), fraction);
            float right = sample.channels() == 1 ? left
                    : interpolate(sample.sampleAt(first, 1), sample.sampleAt(second, 1), fraction);
            float gain = (float) (region.gain() * velocityGain * nextEnvelopeLevel());
            output[(offset + frame) * 2] += left * gain;
            output[(offset + frame) * 2 + 1] += right * gain;
            position += region.reverse() ? -increment : increment;
            if (region.loopEnabled() && !released) {
                if (!region.reverse() && position >= loopEnd) position = loopStart + (position - loopEnd);
                else if (region.reverse() && position < loopStart) position = loopEnd - (loopStart - position);
            }
        }
    }

    private double nextEnvelopeLevel() {
        double value;
        switch (stage) {
            case ATTACK -> {
                long length = durationFrames(envelope.attackSeconds());
                if (length == 0) { level = 1; stage = Stage.DECAY; stageFrame = 0; return nextEnvelopeLevel(); }
                level = Math.min(1, (double) ++stageFrame / length);
                if (stageFrame >= length) { stage = Stage.DECAY; stageFrame = 0; }
                value = level;
            }
            case DECAY -> {
                long length = durationFrames(envelope.decaySeconds());
                if (length == 0) { level = envelope.sustainLevel(); stage = Stage.SUSTAIN; return level; }
                double progress = Math.min(1, (double) ++stageFrame / length);
                level = 1 + (envelope.sustainLevel() - 1) * progress;
                if (stageFrame >= length) { stage = Stage.SUSTAIN; stageFrame = 0; }
                value = level;
            }
            case SUSTAIN -> value = level = envelope.sustainLevel();
            case RELEASE -> {
                long length = durationFrames(envelope.releaseSeconds());
                if (length == 0) { stage = Stage.DONE; level = 0; return 0; }
                double progress = (double) ++stageFrame / length;
                if (progress >= 1) { stage = Stage.DONE; level = 0; return 0; }
                value = level = releaseStart * (1 - progress);
            }
            default -> { return 0; }
        }
        return value;
    }

    private long durationFrames(double seconds) {
        return Math.max(0, Math.round(seconds * outputRate));
    }

    private static float interpolate(float a, float b, double fraction) {
        return (float) (a + (b - a) * fraction);
    }
}
