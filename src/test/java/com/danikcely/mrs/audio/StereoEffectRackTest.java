package com.danikcely.mrs.audio;

import com.danikcely.mrs.audio.api.AudioRenderSource;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class StereoEffectRackTest {
    @Test
    void appliesStagesInInsertionOrderAndPreservesSourceCompletion() {
        float[] input = {0.25f, 0.5f, -0.25f, -0.5f};
        AudioRenderSource source = new AudioRenderSource() {
            @Override public void render(float[] output, int frames) {
                System.arraycopy(input, 0, output, 0, frames * 2);
            }
            @Override public boolean isFinished() { return true; }
        };
        StereoEffectRack rack = new StereoEffectRack(source);
        StereoWidthAudioRenderSource width = rack.addStereoWidth();
        width.setWidth(0.0f);
        StereoBitCrusherAudioRenderSource crusher = rack.addBitCrusher();
        crusher.setMix(0.0f);

        float[] output = new float[4];
        rack.render(output, 2);

        assertEquals(2, rack.stageCount());
        assertEquals(0.375f, output[0], 1.0e-6f);
        assertEquals(0.375f, output[1], 1.0e-6f);
        assertEquals(-0.375f, output[2], 1.0e-6f);
        assertEquals(-0.375f, output[3], 1.0e-6f);
        assertTrue(rack.isFinished());
    }

    @Test
    void emptyRackPassesAudioThrough() {
        StereoEffectRack rack = new StereoEffectRack((output, frames) -> {
            output[0] = 0.2f;
            output[1] = -0.4f;
        });
        float[] output = new float[2];
        rack.render(output, 1);
        assertArrayEquals(new float[]{0.2f, -0.4f}, output);
        assertEquals(0, rack.stageCount());
    }

    @Test
    void validatesSource() {
        assertThrows(NullPointerException.class, () -> new StereoEffectRack(null));
    }

    @Test
    void addsTremoloAsAnOrderedRackStage() {
        AudioRenderSource source = new AudioRenderSource() {
            @Override public void render(float[] output, int frames) {
                java.util.Arrays.fill(output, 0, frames * 2, 1.0f);
            }
            @Override public boolean isFinished() { return false; }
        };
        StereoEffectRack rack = new StereoEffectRack(source);
        StereoTremoloAudioRenderSource tremolo = rack.addTremolo(8000);
        tremolo.setRateHz(4.0f);
        tremolo.setDepth(1.0f);

        float[] output = new float[4000 * 2];
        rack.render(output, 4000);

        assertEquals(1, rack.stageCount());
        assertTrue(java.util.Arrays.stream(toDouble(output)).anyMatch(value -> value < 0.01));
        assertTrue(java.util.Arrays.stream(toDouble(output)).anyMatch(value -> value > 0.99));
    }

    private static double[] toDouble(float[] values) {
        double[] converted = new double[values.length];
        for (int i = 0; i < values.length; i++) converted[i] = values[i];
        return converted;
    }

    @Test
    void addsFilterAndDelayStagesToTheSameOrderedChain() {
        AudioRenderSource source = (output, frames) -> {
            for (int i = 0; i < frames * 2; i++) output[i] = 0.0f;
        };
        StereoEffectRack rack = new StereoEffectRack(source);
        StereoBiquadAudioRenderSource filter = rack.addBiquad(48000);
        filter.setType(StereoBiquadAudioRenderSource.Type.HIGH_PASS);
        StereoDelayAudioRenderSource delay = rack.addDelay(48000, 1000.0f);
        delay.setDelayMs(125.0f);
        delay.setFeedback(0.4f);
        delay.setWet(0.5f);

        assertEquals(2, rack.stageCount());
        assertEquals(125.0f, delay.delayMs());
        assertEquals(0.4f, delay.feedback());
        assertEquals(StereoBiquadAudioRenderSource.Type.HIGH_PASS, filter.type());
    }
}
