package com.danikcely.mrs.core.sampler;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class SampleLibraryTest {
    private static SampleAsset asset(UUID id, String path) {
        return new SampleAsset(id, "Kick", path, SampleFormat.WAV, 48000, 2, 48000,
                "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef");
    }

    @Test void validatesSampleMetadataAndSafeRelativePaths() {
        assertEquals(1.0, asset(UUID.randomUUID(), "samples/kick.wav").durationSeconds(), 1.0e-9);
        assertThrows(IllegalArgumentException.class, () -> asset(UUID.randomUUID(), "../kick.wav"));
        assertThrows(IllegalArgumentException.class, () -> asset(UUID.randomUUID(), "C:/samples/kick.wav"));
        assertThrows(IllegalArgumentException.class, () -> new SampleAsset(UUID.randomUUID(), "Bad", "samples/a.wav",
                SampleFormat.WAV, 48000, 2, 100, "not-a-hash"));
    }

    @Test void validatesSamplerRegionsAgainstKnownAssets() {
        UUID assetId = UUID.randomUUID();
        UUID instrumentId = UUID.randomUUID();
        var sample = asset(assetId, "samples/snare.wav");
        var region = new SampleRegion(UUID.randomUUID(), assetId, 60, 48, 72,
                1, 127, 0.9, -12, true, 100, 40000, false);
        var instrument = new SamplerInstrument(instrumentId, "Snare", List.of(region));
        var library = SampleLibrary.empty().addAsset(sample).addInstrument(instrument);

        assertEquals(sample, library.asset(assetId));
        assertEquals(instrument, library.instrument(instrumentId));
        assertThrows(IllegalArgumentException.class, () -> new SampleLibrary(List.of(sample),
                List.of(new SamplerInstrument(UUID.randomUUID(), "Invalid",
                        List.of(new SampleRegion(UUID.randomUUID(), assetId, 60, 60, 60,
                                1, 127, 1, 0, true, 0, 48001, false))))));
    }

    @Test void protectsReferencedAssetsAndSupportsImmutableRegionEdits() {
        UUID assetId = UUID.randomUUID();
        var sample = asset(assetId, "samples/808.wav");
        var region = new SampleRegion(UUID.randomUUID(), assetId, 36, 24, 48,
                1, 127, 1.0, 0, false, 0, 0, false);
        var instrument = new SamplerInstrument(UUID.randomUUID(), "808", List.of(region));
        var library = SampleLibrary.empty().addAsset(sample).addInstrument(instrument);

        assertThrows(IllegalStateException.class, () -> library.removeAsset(assetId));
        var changed = library.replaceInstrument(instrument.replaceRegion(region.withLoop(true, 200, 2000)));
        assertTrue(changed.instrument(instrument.id()).regions().getFirst().loopEnabled());
        assertFalse(library.instrument(instrument.id()).regions().getFirst().loopEnabled());
        var withoutRegion = changed.replaceInstrument(changed.instrument(instrument.id()).withoutRegion(region.id()));
        assertTrue(withoutRegion.removeAsset(assetId).assets().isEmpty());
    }

    @Test void supportsImmutableRegionParameterEdits() {
        UUID assetId = UUID.randomUUID();
        var original = new SampleRegion(UUID.randomUUID(), assetId, 60, 48, 72,
                1, 127, 1, 0, false, 0, 0, false);
        var changed = original.withKeyRange(50, 70).withVelocityRange(20, 110)
                .withGain(0.75).withTuningCents(25).withReverse(true).withRootKey(60);
        assertEquals(50, changed.lowKey());
        assertEquals(70, changed.highKey());
        assertEquals(20, changed.lowVelocity());
        assertEquals(110, changed.highVelocity());
        assertEquals(0.75, changed.gain());
        assertEquals(25, changed.tuningCents());
        assertTrue(changed.reverse());
        assertEquals(48, original.lowKey());
        assertFalse(original.reverse());
        assertThrows(IllegalArgumentException.class, () -> original.withKeyRange(70, 50));
        assertThrows(IllegalArgumentException.class, () -> original.withGain(5));
    }

    @Test void rejectsDuplicateAssetAndInstrumentIds() {
        var sample = asset(UUID.randomUUID(), "samples/hihat.wav");
        var library = SampleLibrary.empty().addAsset(sample);
        assertThrows(IllegalArgumentException.class, () -> library.addAsset(sample));
        var instrument = new SamplerInstrument(UUID.randomUUID(), "Empty", List.of());
        var withInstrument = library.addInstrument(instrument);
        assertThrows(IllegalArgumentException.class, () -> withInstrument.addInstrument(instrument));
    }
}
