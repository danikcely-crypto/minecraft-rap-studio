package com.danikcely.mrs.audio;

import com.danikcely.mrs.audio.api.AudioRenderSource;
import java.util.Objects;

/**
 * Fluent, ordered real-time stereo insert rack. Each added stage receives the
 * previous stage as its input, so parameter changes remain live while rendering.
 * Configure the returned stage before starting the audio worker.
 */
public final class StereoEffectRack implements AudioRenderSource {
    private AudioRenderSource chain;
    private int stageCount;

    public StereoEffectRack(AudioRenderSource source) {
        chain = Objects.requireNonNull(source, "source");
    }

    public StereoBiquadAudioRenderSource addBiquad(int sampleRate) {
        StereoBiquadAudioRenderSource stage = new StereoBiquadAudioRenderSource(chain, sampleRate);
        chain = stage;
        stageCount++;
        return stage;
    }

    public StereoDelayAudioRenderSource addDelay(int sampleRate, float maxDelayMs) {
        StereoDelayAudioRenderSource stage = new StereoDelayAudioRenderSource(chain, sampleRate, maxDelayMs);
        chain = stage;
        stageCount++;
        return stage;
    }

    public StereoChorusAudioRenderSource addChorus(int sampleRate) {
        StereoChorusAudioRenderSource stage = new StereoChorusAudioRenderSource(chain, sampleRate);
        chain = stage;
        stageCount++;
        return stage;
    }

    public StereoTremoloAudioRenderSource addTremolo(int sampleRate) {
        StereoTremoloAudioRenderSource stage = new StereoTremoloAudioRenderSource(chain, sampleRate);
        chain = stage;
        stageCount++;
        return stage;
    }

    public StereoAutoPanAudioRenderSource addAutoPan(int sampleRate) {
        StereoAutoPanAudioRenderSource stage = new StereoAutoPanAudioRenderSource(chain, sampleRate);
        chain = stage;
        stageCount++;
        return stage;
    }

    public StereoWidthAudioRenderSource addStereoWidth() {
        StereoWidthAudioRenderSource stage = new StereoWidthAudioRenderSource(chain);
        chain = stage;
        stageCount++;
        return stage;
    }

    public StereoBitCrusherAudioRenderSource addBitCrusher() {
        StereoBitCrusherAudioRenderSource stage = new StereoBitCrusherAudioRenderSource(chain);
        chain = stage;
        stageCount++;
        return stage;
    }

    public StereoCompressorAudioRenderSource addCompressor(int sampleRate) {
        StereoCompressorAudioRenderSource stage = new StereoCompressorAudioRenderSource(chain, sampleRate);
        chain = stage;
        stageCount++;
        return stage;
    }

    public StereoPeakLimiterAudioRenderSource addLimiter(int sampleRate) {
        StereoPeakLimiterAudioRenderSource stage = new StereoPeakLimiterAudioRenderSource(chain, sampleRate);
        chain = stage;
        stageCount++;
        return stage;
    }

    public StereoGateAudioRenderSource addGate(int sampleRate) {
        StereoGateAudioRenderSource stage = new StereoGateAudioRenderSource(chain, sampleRate);
        chain = stage;
        stageCount++;
        return stage;
    }

    public StereoDcBlockerAudioRenderSource addDcBlocker(int sampleRate) {
        StereoDcBlockerAudioRenderSource stage = new StereoDcBlockerAudioRenderSource(chain, sampleRate);
        chain = stage;
        stageCount++;
        return stage;
    }

    public StereoSaturationAudioRenderSource addSaturation() {
        StereoSaturationAudioRenderSource stage = new StereoSaturationAudioRenderSource(chain);
        chain = stage;
        stageCount++;
        return stage;
    }

    public int stageCount() {
        return stageCount;
    }

    @Override
    public void render(float[] interleavedOutput, int frameCount) {
        chain.render(interleavedOutput, frameCount);
    }

    @Override
    public boolean isFinished() {
        return chain.isFinished();
    }
}
