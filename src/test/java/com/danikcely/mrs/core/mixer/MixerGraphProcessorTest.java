package com.danikcely.mrs.core.mixer;

import com.danikcely.mrs.core.automation.AutomationLane;
import com.danikcely.mrs.core.automation.AutomationPoint;
import com.danikcely.mrs.core.automation.CurveType;
import com.danikcely.mrs.core.time.TempoMap;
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
    @Test void appliesVolumeAutomationAcrossTheRenderedTimeline() {
        UUID masterId = UUID.randomUUID();
        UUID insertId = UUID.randomUUID();
        MixerChannel master = new MixerChannel(masterId, "Master", 1, 0, false, false, List.of());
        MixerChannel insert = new MixerChannel(insertId, "Insert", 1, 0, false, false, List.of());
        MixerState state = new MixerState(List.of(master, insert), masterId);
        AutomationLane volume = new AutomationLane(UUID.randomUUID(), "Volume",
                MixerAutomation.targetKey(insertId, MixerAutomation.Parameter.VOLUME), CurveType.LINEAR,
                List.of(new AutomationPoint(0, 0), new AutomationPoint(1920, 1)));
        float[] input = new float[44100 * 2];
        java.util.Arrays.fill(input, 1.0f);

        float[] output = MixerGraphProcessor.mix(state, Map.of(insertId, input), 44100.0,
                TempoMap.constant(120), List.of(volume));

        assertEquals(0.0f, output[0], 0.0001f);
        assertEquals(0.5f, output[22050 * 2], 0.002f,
                "At half a second the linear ramp should reach half gain");
        assertEquals(1.0f, output[(44100 - 1) * 2], 0.002f);
    }

    @Test void automationTimelineFollowsTempoChangesInSeconds() {
        UUID masterId = UUID.randomUUID();
        UUID insertId = UUID.randomUUID();
        MixerChannel master = new MixerChannel(masterId, "Master", 1, 0, false, false, List.of());
        MixerChannel insert = new MixerChannel(insertId, "Insert", 1, 0, false, false, List.of());
        MixerState state = new MixerState(List.of(master, insert), masterId);
        AutomationLane volume = new AutomationLane(UUID.randomUUID(), "Tempo-aware volume",
                MixerAutomation.targetKey(insertId, MixerAutomation.Parameter.VOLUME), CurveType.LINEAR,
                List.of(new AutomationPoint(0, 0), new AutomationPoint(1440, 1)));
        float[] input = new float[44100 * 2];
        java.util.Arrays.fill(input, 1.0f);

        var tempo = new com.danikcely.mrs.core.time.TempoMap(List.of(
                new com.danikcely.mrs.core.time.TempoChange(0, 120),
                new com.danikcely.mrs.core.time.TempoChange(960, 60)));
        float[] output = MixerGraphProcessor.mix(state, Map.of(insertId, input), 44100.0,
                tempo, List.of(volume));

        assertEquals(2.0 / 3.0, output[22050 * 2], 0.003,
                "After 0.5 seconds the 120 BPM section should reach tick 960");
        assertEquals(1.0, output[(44100 - 1) * 2], 0.003,
                "After another 0.5 seconds at 60 BPM the timeline should reach tick 1440");
    }

    @Test void appliesPanAutomationAndClampsOutOfRangeValues() {
        UUID masterId = UUID.randomUUID();
        UUID insertId = UUID.randomUUID();
        MixerChannel master = new MixerChannel(masterId, "Master", 1, 0, false, false, List.of());
        MixerChannel insert = new MixerChannel(insertId, "Insert", 1, -1, false, false, List.of());
        MixerState state = new MixerState(List.of(master, insert), masterId);
        AutomationLane pan = new AutomationLane(UUID.randomUUID(), "Pan",
                MixerAutomation.targetKey(insertId, MixerAutomation.Parameter.PAN), CurveType.STEP,
                List.of(new AutomationPoint(0, 3)));
        float[] output = MixerGraphProcessor.mix(state, Map.of(insertId, new float[]{1, 1}), 44100.0,
                TempoMap.constant(120), List.of(pan));
        assertEquals(0.0f, output[0], 0.0001f, "Pan is clamped to full right");
        assertEquals(1.0f, output[1], 0.0001f);
    }

    @Test void rejectsDuplicateMixerAutomationTargets() {
        UUID masterId = UUID.randomUUID();
        String key = MixerAutomation.targetKey(masterId, MixerAutomation.Parameter.VOLUME);
        AutomationLane first = new AutomationLane(UUID.randomUUID(), "One", key, CurveType.LINEAR,
                List.of(new AutomationPoint(0, 0.5)));
        AutomationLane second = new AutomationLane(UUID.randomUUID(), "Two", key, CurveType.LINEAR,
                List.of(new AutomationPoint(0, 1.0)));
        MixerState state = MixerState.empty();
        assertThrows(IllegalArgumentException.class, () -> MixerGraphProcessor.mix(state,
                Map.of(masterId, new float[]{0, 0}), 44100.0, TempoMap.constant(120), List.of(first, second)));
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

    @Test void masterVolumeAutomationControlsTheFinalSummedSignal() {
        UUID masterId = UUID.randomUUID();
        UUID insertId = UUID.randomUUID();
        MixerChannel master = new MixerChannel(masterId, "Master", 1, 0, false, false, List.of());
        MixerChannel insert = new MixerChannel(insertId, "Insert", 1, 0, false, false, List.of());
        AutomationLane masterVolume = new AutomationLane(UUID.randomUUID(), "Master fade",
                MixerAutomation.targetKey(masterId, MixerAutomation.Parameter.VOLUME), CurveType.LINEAR,
                List.of(new AutomationPoint(0, 1), new AutomationPoint(1920, 0)));
        float[] input = new float[44100 * 2];
        java.util.Arrays.fill(input, 0.8f);

        float[] output = MixerGraphProcessor.mix(new MixerState(List.of(master, insert), masterId),
                Map.of(insertId, input), 44100.0, TempoMap.constant(120), List.of(masterVolume));

        assertEquals(0.8f, output[0], 0.0001f);
        assertEquals(0.4f, output[22050 * 2], 0.002f);
        assertEquals(0.0f, output[(44100 - 1) * 2], 0.002f);
    }

    @Test void preFaderSendIgnoresInsertVolumeAutomationWhilePostFaderSendFollowsIt() {
        UUID masterId = UUID.randomUUID();
        UUID sourceId = UUID.randomUUID();
        UUID preReturnId = UUID.randomUUID();
        UUID postReturnId = UUID.randomUUID();
        MixerChannel master = new MixerChannel(masterId, "Master", 1, 0, false, false, List.of());
        MixerChannel source = new MixerChannel(sourceId, "Source", 1, 0, false, false, List.of(
                new MixerSend(preReturnId, 1, true),
                new MixerSend(postReturnId, 1, false)));
        MixerChannel preReturn = new MixerChannel(preReturnId, "Pre return", 1, 0, false, false, List.of());
        MixerChannel postReturn = new MixerChannel(postReturnId, "Post return", 1, 0, false, false, List.of());
        AutomationLane fade = new AutomationLane(UUID.randomUUID(), "Source fade",
                MixerAutomation.targetKey(sourceId, MixerAutomation.Parameter.VOLUME), CurveType.STEP,
                List.of(new AutomationPoint(0, 0)));
        float[] output = MixerGraphProcessor.mix(
                new MixerState(List.of(master, source, preReturn, postReturn), masterId),
                Map.of(sourceId, new float[]{0.25f, 0.25f}), 44100.0,
                TempoMap.constant(120), List.of(fade));

        assertEquals(0.25f, output[0], 0.0001f,
                "Pre-fader send remains audible when the source fader is at zero");
        assertEquals(0.25f, output[1], 0.0001f);
    }

    @Test void preAndPostFaderSendsDivergeWhenSourceFaderIsAtZero() {
        UUID masterId = UUID.randomUUID(), sourceId = UUID.randomUUID();
        UUID preId = UUID.randomUUID(), postId = UUID.randomUUID();
        MixerChannel master = new MixerChannel(masterId, "Master", 1, 0, false, false, List.of());
        MixerChannel source = new MixerChannel(sourceId, "Source", 0, 0, false, false, List.of(
                new MixerSend(preId, 0.5, true), new MixerSend(postId, 0.5, false)));
        MixerState state = new MixerState(List.of(master, source,
                new MixerChannel(preId, "Pre", 1, 0, false, false, List.of()),
                new MixerChannel(postId, "Post", 1, 0, false, false, List.of())), masterId);
        float[] output = MixerGraphProcessor.mix(state, Map.of(sourceId, new float[]{0.8f, 0.8f}));
        assertEquals(0.4f, output[0], 0.0001f);
        assertEquals(0.4f, output[1], 0.0001f);
    }

    @Test void masterMuteSilencesDirectAndRoutedSignals() {
        UUID masterId = UUID.randomUUID(), insertId = UUID.randomUUID();
        MixerChannel master = new MixerChannel(masterId, "Master", 1, 0, true, false, List.of());
        MixerChannel insert = new MixerChannel(insertId, "Insert", 1, 0, false, false, List.of());
        float[] output = MixerGraphProcessor.mix(new MixerState(List.of(master, insert), masterId),
                Map.of(masterId, new float[]{0.7f, -0.7f}, insertId, new float[]{0.3f, -0.3f}));
        assertArrayEquals(new float[]{0.0f, 0.0f}, output);
    }

    @Test void centerPanPreservesUnityAndHardPanKeepsOnlyItsSide() {
        UUID masterId = UUID.randomUUID(), leftId = UUID.randomUUID(), rightId = UUID.randomUUID();
        MixerChannel master = new MixerChannel(masterId, "Master", 1, 0, false, false, List.of());
        MixerChannel left = new MixerChannel(leftId, "Left", 1, -1, false, false, List.of());
        MixerChannel right = new MixerChannel(rightId, "Right", 1, 1, false, false, List.of());
        float[] output = MixerGraphProcessor.mix(new MixerState(List.of(master, left, right), masterId),
                Map.of(leftId, new float[]{0.5f, 0.5f}, rightId, new float[]{0.5f, 0.5f}));
        assertEquals((float)(Math.sqrt(2.0) * 0.5), output[0], 0.0001f);
        assertEquals((float)(Math.sqrt(2.0) * 0.5), output[1], 0.0001f);
    }

    @Test void rejectsAutomationWithoutTempoMap() {
        UUID masterId = UUID.randomUUID();
        AutomationLane lane = new AutomationLane(UUID.randomUUID(), "Master volume",
                MixerAutomation.targetKey(masterId, MixerAutomation.Parameter.VOLUME), CurveType.STEP,
                List.of(new AutomationPoint(0, 0.5)));
        assertThrows(IllegalArgumentException.class, () -> MixerGraphProcessor.mix(MixerState.empty(),
                Map.of(masterId, new float[]{0.2f, 0.2f}), 44100.0, null, List.of(lane)));
    }

    @Test void ignoresAutomationForNonMixerTargets() {
        UUID masterId = UUID.randomUUID();
        AutomationLane lane = new AutomationLane(UUID.randomUUID(), "Clip gain", "clip:example:gain",
                CurveType.STEP, List.of(new AutomationPoint(0, 0.0)));
        MixerState state = MixerState.empty();
        float[] output = MixerGraphProcessor.mix(state, Map.of(state.masterChannelId(), new float[]{0.3f, -0.3f}),
                44100.0, TempoMap.constant(120), List.of(lane));
        assertArrayEquals(new float[]{0.3f, -0.3f}, output, 0.0001f);
    }

    @Test void sanitizesNonFiniteInputSamplesAtMasterOutput() {
        UUID masterId = UUID.randomUUID();
        MixerState state = MixerState.empty();
        float[] output = MixerGraphProcessor.mix(state,
                Map.of(state.masterChannelId(), new float[]{Float.NaN, Float.POSITIVE_INFINITY}));
        assertArrayEquals(new float[]{0.0f, 0.0f}, output);
    }

    @Test void rejectsInvalidSampleRates() {
        UUID masterId = UUID.randomUUID();
        assertThrows(IllegalArgumentException.class, () -> MixerGraphProcessor.mix(
                MixerState.empty(), Map.of(masterId, new float[]{0, 0}), 7999.0));
        assertThrows(IllegalArgumentException.class, () -> MixerGraphProcessor.mix(
                MixerState.empty(), Map.of(masterId, new float[]{0, 0}), Double.NaN));
    }

    @Test void mutedReturnChannelStopsIncomingSendAudio() {
        UUID masterId = UUID.randomUUID(), sourceId = UUID.randomUUID(), returnId = UUID.randomUUID();
        MixerChannel master = new MixerChannel(masterId, "Master", 1, 0, false, false, List.of());
        MixerChannel source = new MixerChannel(sourceId, "Source", 1, 0, false, false,
                List.of(new MixerSend(returnId, 1, true)));
        MixerChannel returned = new MixerChannel(returnId, "Return", 1, 0, true, false, List.of());
        float[] output = MixerGraphProcessor.mix(new MixerState(List.of(master, source, returned), masterId),
                Map.of(sourceId, new float[]{0.4f, 0.4f}));
        assertArrayEquals(new float[]{0.4f, 0.4f}, output, 0.0001f,
                "The source dry path remains while the muted return path is removed");
    }


    @Test void newModulationAndWidthEffectsRunThroughInsertAndMasterBuses() {
        UUID masterId = UUID.randomUUID();
        UUID insertId = UUID.randomUUID();
        MixerChannel master = new MixerChannel(masterId, "Master", 1, 0, false, false, List.of())
                .withEffect(MixerEffect.stereoWidth(0.0, 1.0));
        MixerChannel insert = new MixerChannel(insertId, "Insert", 1, 0, false, false, List.of())
                .withEffect(MixerEffect.tremolo(2.0, 0.8, 1.0))
                .withEffect(MixerEffect.chorus(0.8, 0.5, 0.2));
        float[] input = new float[8000 * 2];
        java.util.Arrays.fill(input, 0.5f);

        float[] output = MixerGraphProcessor.mix(new MixerState(List.of(master, insert), masterId),
                Map.of(insertId, input), 8000.0);

        for (float sample : output) assertTrue(Float.isFinite(sample));
        for (int frame = 0; frame < output.length / 2; frame++)
            assertEquals(output[frame * 2], output[frame * 2 + 1], 0.0001f,
                    "Master width at zero collapses the processed signal to mono");
        assertTrue(java.util.Arrays.stream(toDoubles(output, 0)).anyMatch(value -> value < 0.5));
    }

    @Test void dcBlockerRunsOnTheMasterBusInTheMixerGraph() {
        UUID masterId = UUID.randomUUID();
        MixerChannel master = new MixerChannel(masterId, "Master", 1, 0, false, false, List.of())
                .withEffect(MixerEffect.dcBlocker(20.0, 1.0));
        float[] input = new float[44100 * 2];
        java.util.Arrays.fill(input, 0.25f);
        float[] output = MixerGraphProcessor.mix(new MixerState(List.of(master), masterId),
                Map.of(masterId, input), 44100.0);
        assertTrue(Math.abs(output[output.length - 2]) < 0.0001f);
        assertTrue(Math.abs(output[output.length - 1]) < 0.0001f);
    }

    @Test void masterLimiterRunsInTheMixerGraphBeforeMasterOutput() {
        UUID masterId = UUID.randomUUID();
        MixerChannel master = new MixerChannel(masterId, "Master", 1, 0, false, false, List.of())
                .withEffect(MixerEffect.limiter(-3.0, 60.0, 1.0));
        float[] input = {1.5f, -1.2f, 0.8f, -0.9f, 1.3f, -1.4f};
        float[] output = MixerGraphProcessor.mix(new MixerState(List.of(master), masterId),
                Map.of(masterId, input), 44100.0);
        double ceiling = Math.pow(10.0, -3.0 / 20.0);
        for (float sample : output) assertTrue(Math.abs(sample) <= ceiling + 0.00001);
    }

    @Test void highPassProcessesAudioOnTheMasterBusInTheMixerGraph() {
        UUID masterId = UUID.randomUUID();
        MixerChannel master = new MixerChannel(masterId, "Master", 1, 0, false, false, List.of())
                .withEffect(MixerEffect.highPass(100.0, 1.0));
        int sampleRate = 8000;
        int frames = 8000;
        float[] input = new float[frames * 2];
        for (int frame = 0; frame < frames; frame++) {
            float sample = (float) (0.5 * Math.sin(2.0 * Math.PI * 30.0 * frame / sampleRate));
            input[frame * 2] = input[frame * 2 + 1] = sample;
        }
        float[] output = MixerGraphProcessor.mix(new MixerState(List.of(master), masterId),
                Map.of(masterId, input), sampleRate);
        assertTrue(java.util.Arrays.stream(toDoubles(output, 0)).skip(frames / 2)
                .map(value -> value * value).average().orElse(1.0) < 0.0025);
    }

    @Test void gateSaturationAndBitCrusherRunAcrossInsertAndMasterBuses() {
        UUID masterId = UUID.randomUUID();
        UUID insertId = UUID.randomUUID();
        MixerChannel master = new MixerChannel(masterId, "Master", 1, 0, false, false, List.of())
                .withEffect(MixerEffect.bitCrusher(8, 2, 0.0, 1.0));
        MixerChannel insert = new MixerChannel(insertId, "Vocal", 1, 0, false, false, List.of())
                .withEffect(MixerEffect.saturation(12.0, 0.0, 0.0, 1.0))
                .withEffect(MixerEffect.gate(-40.0, 6.0, 0.1, 120.0, 1.0));
        float[] input = new float[128 * 2];
        for (int frame = 0; frame < 128; frame++) {
            float sample = frame % 2 == 0 ? 0.35f : 0.65f;
            input[frame * 2] = sample;
            input[frame * 2 + 1] = sample;
        }

        float[] output = MixerGraphProcessor.mix(new MixerState(List.of(master, insert), masterId),
                Map.of(insertId, input), 8000.0);

        for (float sample : output) assertTrue(Float.isFinite(sample));
        assertTrue(output[0] > 0.0f);
        assertEquals(output[0], output[2], 0.000001f,
                "The Master bit-crusher should hold its quantized sample for two frames");
        assertEquals(output[0], output[1], 0.000001f,
                "Stereo-linked insert effects should preserve a centered source");
    }

    private static double[] toDoubles(float[] samples, int channel) {
        double[] result = new double[samples.length / 2];
        for (int frame = 0; frame < result.length; frame++) result[frame] = samples[frame * 2 + channel];
        return result;
    }
}
