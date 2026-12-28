package com.danikcely.mrs.core.sampler;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class SamplerInstrumentTest {
    @Test void oldInstrumentJsonDefaultsMissingEnvelope() throws Exception {
        String json = """
                {"id":"00000000-0000-0000-0000-000000000001","name":"Legacy","regions":[]}
                """;
        SamplerInstrument instrument = new ObjectMapper().readValue(json, SamplerInstrument.class);
        assertEquals(AdsrEnvelope.DEFAULT, instrument.envelope());
    }

    @Test void envelopeSurvivesRegionEdits() {
        var envelope = new AdsrEnvelope(0.1, 0.2, 0.3, 0.4);
        var instrument = new SamplerInstrument(UUID.randomUUID(), "Test", List.of(), envelope);
        var region = new SampleRegion(UUID.randomUUID(), UUID.randomUUID(), 60, 48, 72,
                1, 127, 1, 0, false, 0, 0, false);
        var withRegion = instrument.withRegion(region);
        assertEquals(envelope, withRegion.envelope());
        assertEquals(envelope, withRegion.withoutRegion(region.id()).envelope());
    }
}
