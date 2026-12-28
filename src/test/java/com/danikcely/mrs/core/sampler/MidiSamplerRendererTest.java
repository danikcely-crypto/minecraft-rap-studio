package com.danikcely.mrs.core.sampler;

import com.danikcely.mrs.core.midi.MidiNote;
import com.danikcely.mrs.core.midi.MidiPattern;
import com.danikcely.mrs.core.time.TempoChange;
import com.danikcely.mrs.core.time.TempoMap;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class MidiSamplerRendererTest {
    @Test void rendersMidiNotesAndHonorsTempoChanges() {
        UUID assetId = UUID.randomUUID();
        var region = new SampleRegion(UUID.randomUUID(), assetId, 60, 0, 127,
                1, 127, 1, 0, false, 0, 0, false);
        var instrument = new SamplerInstrument(UUID.randomUUID(), "Render", List.of(region),
                new AdsrEnvelope(0, 0, 1, 0));
        float[] source = new float[48000];
        java.util.Arrays.fill(source, 1);
        var sampler = new PolyphonicSampler(instrument,
                Map.of(assetId, new SamplePcmData(48000, 1, source)), 48000, 8);
        var note = new MidiNote(UUID.randomUUID(), 60, 127, 0, 0, 960);
        var pattern = new MidiPattern(UUID.randomUUID(), "One bar", 1920, List.of(note));
        var tempo = new TempoMap(List.of(new TempoChange(0, 120), new TempoChange(480, 60)));

        float[] rendered = MidiSamplerRenderer.render(pattern, tempo, sampler, 48000);

        assertEquals(84000 * 2, rendered.length);
        assertTrue(rendered[0] > 0.99f);
        assertTrue(rendered[23999 * 2] > 0.99f);
        assertEquals(0, rendered[48000 * 2], 1.0e-6);
    }

    @Test void rejectsExcessivelyLongPatterns() {
        UUID assetId = UUID.randomUUID();
        var region = new SampleRegion(UUID.randomUUID(), assetId, 60, 0, 127,
                1, 127, 1, 0, false, 0, 0, false);
        var instrument = new SamplerInstrument(UUID.randomUUID(), "Long", List.of(region));
        var sampler = new PolyphonicSampler(instrument,
                Map.of(assetId, new SamplePcmData(48000, 1, new float[]{0.1f})), 48000, 8);
        var pattern = new MidiPattern(UUID.randomUUID(), "Too long", 960 * 1200, List.of());
        assertThrows(IllegalArgumentException.class, () -> MidiSamplerRenderer.render(
                pattern, TempoMap.constant(20), sampler, 48000));
    }
}
