package com.danikcely.mrs.core.sampler;

import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class PolyphonicSamplerTest {
    private static SamplePcmData pcm(float value) {
        return new SamplePcmData(48000, 1, new float[]{value, value, value, value, value, value, value, value});
    }

    private static SampleRegion region(UUID assetId, int lowKey, int highKey, int lowVelocity, int highVelocity) {
        int root = Math.max(lowKey, Math.min(highKey, 60));
        return new SampleRegion(UUID.randomUUID(), assetId, root, lowKey, highKey,
                lowVelocity, highVelocity, 1, 0, false, 0, 0, false);
    }

    @Test void playsMultipleNotesAtOnceAndAppliesVelocity() {
        UUID assetId = UUID.randomUUID();
        var instrument = new SamplerInstrument(UUID.randomUUID(), "Poly", 
                java.util.List.of(region(assetId, 0, 127, 1, 127)));
        var sampler = new PolyphonicSampler(instrument, Map.of(assetId, pcm(0.5f)),
                48000, 8, new AdsrEnvelope(0, 0, 1, 0));
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();

        assertTrue(sampler.noteOn(first, 60, 127));
        assertTrue(sampler.noteOn(second, 64, 64));
        float[] output = new float[8];
        sampler.render(output, 4);

        assertEquals(2, sampler.activeVoiceCount());
        assertTrue(output[0] > 0.74f && output[0] < 0.76f);
        assertTrue(output[1] > 0.74f && output[1] < 0.76f);
    }

    @Test void selectsRegionsByKeyAndVelocity() {
        UUID quietAsset = UUID.randomUUID();
        UUID loudAsset = UUID.randomUUID();
        var instrument = new SamplerInstrument(UUID.randomUUID(), "Zones", java.util.List.of(
                region(quietAsset, 48, 72, 1, 63),
                region(loudAsset, 48, 72, 64, 127)));
        var sampler = new PolyphonicSampler(instrument,
                Map.of(quietAsset, pcm(0.2f), loudAsset, pcm(0.8f)),
                48000, 8, new AdsrEnvelope(0, 0, 1, 0));

        UUID quietNote = UUID.randomUUID();
        assertTrue(sampler.noteOn(quietNote, 60, 32));
        float[] output = new float[4];
        sampler.render(output, 0, 1);
        assertTrue(output[0] > 0.049f && output[0] < 0.052f);

        sampler.noteOff(quietNote);
        assertTrue(sampler.noteOn(UUID.randomUUID(), 60, 100));
        sampler.render(output, 1, 1);
        assertTrue(output[2] > 0.62f && output[2] < 0.64f);
        assertEquals(1, sampler.activeVoiceCount());
    }

    @Test void ignoresNotesOutsideAllZonesAndEnforcesVoiceLimit() {
        UUID assetId = UUID.randomUUID();
        var instrument = new SamplerInstrument(UUID.randomUUID(), "Limited",
                java.util.List.of(region(assetId, 48, 72, 1, 127)));
        var sampler = new PolyphonicSampler(instrument, Map.of(assetId, pcm(0.5f)),
                48000, 1, new AdsrEnvelope(0, 0, 1, 0));

        assertFalse(sampler.noteOn(UUID.randomUUID(), 90, 100));
        assertTrue(sampler.noteOn(UUID.randomUUID(), 60, 100));
        assertTrue(sampler.noteOn(UUID.randomUUID(), 61, 100));
        assertEquals(1, sampler.activeVoiceCount());
    }

    @Test void noteOffRunsReleaseAndRemovesFinishedVoice() {
        UUID assetId = UUID.randomUUID();
        var instrument = new SamplerInstrument(UUID.randomUUID(), "Release",
                java.util.List.of(region(assetId, 0, 127, 1, 127)));
        var sampler = new PolyphonicSampler(instrument, Map.of(assetId, pcm(1)),
                48000, 4, new AdsrEnvelope(0, 0, 1, 4.0 / 48000.0));
        UUID note = UUID.randomUUID();
        sampler.noteOn(note, 60, 127);
        float[] attack = new float[2];
        sampler.render(attack, 1);
        assertEquals(1, sampler.activeVoiceCount());

        sampler.noteOff(note);
        float[] release = new float[8];
        sampler.render(release, 4);
        assertEquals(0, sampler.activeVoiceCount());
        assertTrue(release[0] > release[6]);
        assertEquals(0, release[6], 1.0e-6);
    }

    @Test void rejectsInvalidOutputAndMissingSampleData() {
        UUID assetId = UUID.randomUUID();
        var instrument = new SamplerInstrument(UUID.randomUUID(), "Missing",
                java.util.List.of(region(assetId, 0, 127, 1, 127)));
        assertThrows(IllegalArgumentException.class, () -> new PolyphonicSampler(
                instrument, Map.of(), 48000, 8, AdsrEnvelope.DEFAULT));
        var sampler = new PolyphonicSampler(instrument, Map.of(assetId, pcm(0.2f)),
                48000, 8, AdsrEnvelope.DEFAULT);
        assertThrows(IllegalArgumentException.class, () -> sampler.render(new float[1], 1));
        assertThrows(IllegalArgumentException.class, () -> sampler.noteOn(UUID.randomUUID(), 128, 100));
    }

    @Test void instrumentKeepsEnvelopeWhenRegionsChange() {
        var instrument = new SamplerInstrument(UUID.randomUUID(), "Envelope", java.util.List.of());
        var envelope = new AdsrEnvelope(0.01, 0.2, 0.65, 0.4);
        var changed = instrument.withEnvelope(envelope);
        assertEquals(envelope, changed.envelope());
        assertEquals(envelope, changed.withRegion(region(UUID.randomUUID(), 0, 127, 1, 127)).envelope());
    }

    @Test void pcmDataDefensivelyCopiesSamples() {
        float[] input = {0.25f, -0.25f};
        var data = new SamplePcmData(48000, 1, input);
        input[0] = 0;
        float[] returned = data.samples();
        returned[0] = 0;
        assertEquals(0.25f, data.samples()[0]);
    }
}
