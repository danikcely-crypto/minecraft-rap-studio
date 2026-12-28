package com.danikcely.mrs.core.mixer;

import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class MixerGraphProcessorTest {
    @Test void sumsInsertOutputIntoMasterAndAppliesMasterGainOnce() {
        UUID masterId = UUID.randomUUID();
        UUID insertId = UUID.randomUUID();
        MixerChannel master = new MixerChannel(masterId, "Master", 0.5, 0, false, false, List.of());
        MixerChannel insert = new MixerChannel(insertId, "Insert", 0.5, 0, false, false, List.of());
        float[] output = MixerGraphProcessor.mix(new MixerState(List.of(master, insert), masterId),
                Map.of(insertId, new float[]{0.8f, -0.8f}, masterId, new float[]{0.2f, -0.2f}));
        assertArrayEquals(new float[]{0.3f, -0.3f}, output, 0.0001f);
    }

    @Test void executesPreAndPostFaderSends() {
        UUID masterId = UUID.randomUUID();
        UUID sourceId = UUID.randomUUID();
        UUID returnId = UUID.randomUUID();
        MixerChannel master = new MixerChannel(masterId, "Master", 1, 0, false, false, List.of());
        MixerChannel source = new MixerChannel(sourceId, "Source", 0.5, 0, false, false,
                List.of(new MixerSend(returnId, 0.5, true)));
        MixerChannel returned = new MixerChannel(returnId, "Return", 1, 0, false, false, List.of());
        MixerState state = new MixerState(List.of(master, source, returned), masterId);
        float[] output = MixerGraphProcessor.mix(state, Map.of(sourceId, new float[]{0.4f, 0.4f}));
        // Dry source is 0.2; pre-fader send is 0.2 and returns at unity.
        assertArrayEquals(new float[]{0.4f, 0.4f}, output, 0.0001f);
    }

    @Test void postFaderSendUsesProcessedLevelAndPan() {
        UUID masterId = UUID.randomUUID();
        UUID sourceId = UUID.randomUUID();
        UUID returnId = UUID.randomUUID();
        MixerChannel master = new MixerChannel(masterId, "Master", 1, 0, false, false, List.of());
        MixerChannel source = new MixerChannel(sourceId, "Source", 0.5, 0, false, false,
                List.of(new MixerSend(returnId, 0.5, false)));
        MixerChannel returned = new MixerChannel(returnId, "Return", 1, 0, false, false, List.of());
        MixerState state = new MixerState(List.of(master, source, returned), masterId);
        float[] output = MixerGraphProcessor.mix(state, Map.of(sourceId, new float[]{0.4f, 0.4f}));
        assertArrayEquals(new float[]{0.3f, 0.3f}, output, 0.0001f);
    }

    @Test void soloFiltersLocalLaneButKeepsIncomingSendAudio() {
        UUID masterId = UUID.randomUUID();
        UUID sourceId = UUID.randomUUID();
        UUID returnId = UUID.randomUUID();
        MixerChannel master = new MixerChannel(masterId, "Master", 1, 0, false, false, List.of());
        MixerChannel source = new MixerChannel(sourceId, "Source", 1, 0, false, true,
                List.of(new MixerSend(returnId, 1, true)));
        MixerChannel returned = new MixerChannel(returnId, "Return", 1, 0, false, false, List.of());
        MixerState state = new MixerState(List.of(master, source, returned), masterId);
        float[] output = MixerGraphProcessor.mix(state, Map.of(
                sourceId, new float[]{0.5f, 0.5f}, returnId, new float[]{0.7f, 0.7f}));
        assertArrayEquals(new float[]{1.0f, 1.0f}, output, 0.0001f,
                "The solo source and its send return both reach Master");
    }

    @Test void mutedSourceStopsItsDryAndSendPathsWithoutMutatingInputs() {
        UUID masterId = UUID.randomUUID();
        UUID sourceId = UUID.randomUUID();
        UUID returnId = UUID.randomUUID();
        MixerChannel master = new MixerChannel(masterId, "Master", 1, 0, false, false, List.of());
        MixerChannel source = new MixerChannel(sourceId, "Source", 1, 0, true, false,
                List.of(new MixerSend(returnId, 1, true)));
        MixerChannel returned = new MixerChannel(returnId, "Return", 1, 0, false, false, List.of());
        MixerState state = new MixerState(List.of(master, source, returned), masterId);
        float[] original = {0.6f, -0.6f};
        float[] output = MixerGraphProcessor.mix(state, Map.of(sourceId, original));
        assertArrayEquals(new float[]{0, 0}, output);
        assertArrayEquals(new float[]{0.6f, -0.6f}, original,
                "The graph renderer must not mutate caller-owned lane buffers");
    }

    @Test void processesInsertEffectChainBeforeFaderAndMaster() {
        UUID masterId = UUID.randomUUID();
        UUID insertId = UUID.randomUUID();
        MixerChannel master = new MixerChannel(masterId, "Master", 1, 0, false, false, List.of());
        MixerChannel insert = new MixerChannel(insertId, "Insert", 0.5, 0, false, false, List.of())
                .withEffect(MixerEffect.delay(10.0, 0.0, 1.0));
        float[] input = new float[82 * 2];
        input[0] = 1.0f;
        float[] output = MixerGraphProcessor.mix(new MixerState(List.of(master, insert), masterId),
                Map.of(insertId, input), 8000.0);
        assertEquals(0.0f, output[0], 0.0001f);
        assertEquals(0.5f, output[80 * 2], 0.0001f,
                "The wet insert effect is processed before the channel fader");
    }

    @Test void processesMasterEffectChainAfterSummingInsertSignals() {
        UUID masterId = UUID.randomUUID();
        UUID insertId = UUID.randomUUID();
        MixerChannel master = new MixerChannel(masterId, "Master", 1, 0, false, false, List.of())
                .withEffect(MixerEffect.delay(10.0, 0.0, 1.0));
        MixerChannel insert = new MixerChannel(insertId, "Insert", 1, 0, false, false, List.of());
        float[] input = new float[82 * 2];
        input[0] = 1.0f;
        float[] output = MixerGraphProcessor.mix(new MixerState(List.of(master, insert), masterId),
                Map.of(insertId, input), 8000.0);
        assertEquals(0.0f, output[0], 0.0001f);
        assertEquals(1.0f, output[80 * 2], 0.0001f,
                "Master effects run after insert signals are summed");
    }

    @Test void effectDelayUsesTheRequestedRenderSampleRate() {
        UUID masterId = UUID.randomUUID();
        UUID insertId = UUID.randomUUID();
        MixerChannel master = new MixerChannel(masterId, "Master", 1, 0, false, false, List.of());
        MixerChannel insert = new MixerChannel(insertId, "Insert", 1, 0, false, false, List.of())
                .withEffect(MixerEffect.delay(10.0, 0.0, 1.0));
        MixerState state = new MixerState(List.of(master, insert), masterId);
        float[] input = new float[322 * 2];
        input[0] = 1.0f;
        float[] output = MixerGraphProcessor.mix(state, Map.of(insertId, input), 16000.0);
        assertEquals(1.0f, output[160 * 2], 0.0001f, "10 ms at 16 kHz is 160 frames");
        assertEquals(0.0f, output[80 * 2], 0.0001f);
    }
    @Test void rejectsMismatchedBuffersAndMasterOutgoingSends() {
        UUID masterId = UUID.randomUUID();
        UUID insertId = UUID.randomUUID();
        MixerChannel master = new MixerChannel(masterId, "Master", 1, 0, false, false,
                List.of(new MixerSend(insertId, 0.5, false)));
        MixerChannel insert = new MixerChannel(insertId, "Insert", 1, 0, false, false, List.of());
        MixerState state = new MixerState(List.of(master, insert), masterId);
        assertThrows(IllegalArgumentException.class,
                () -> MixerGraphProcessor.mix(state, Map.of(masterId, new float[]{0, 0}, insertId, new float[]{0})));
        assertThrows(IllegalArgumentException.class,
                () -> MixerGraphProcessor.mix(state, Map.of(masterId, new float[]{0, 0})));
    }
}
