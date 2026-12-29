package com.danikcely.mrs.core.persistence;

import com.danikcely.mrs.core.mixer.MixerChannel;
import com.danikcely.mrs.core.mixer.MixerEffect;
import com.danikcely.mrs.core.project.DawDocument;
import com.danikcely.mrs.core.playlist.Playlist;
import com.danikcely.mrs.core.sampler.AdsrEnvelope;
import com.danikcely.mrs.core.sampler.SampleAsset;
import com.danikcely.mrs.core.sampler.SampleFormat;
import com.danikcely.mrs.core.sampler.SampleRegion;
import com.danikcely.mrs.core.sampler.SamplerInstrument;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class ProjectArchiveTest {
    @TempDir Path tempDir;

    @Test void savesAndLoadsDocument() throws IOException {
        var original = DawDocument.empty("Test Beat");
        Path archive = tempDir.resolve("test.mcrap");
        ProjectArchive.save(archive, original);
        var loaded = ProjectArchive.load(archive);
        assertEquals(original.project().id(), loaded.project().id());
        assertEquals(original.project().name(), loaded.project().name());
        assertEquals(original.project().bpm(), loaded.project().bpm());
        assertEquals(original.tempoMap(), loaded.tempoMap());
    }

    @Test void savesAndLoadsMixerChannels() throws IOException {
        var original = DawDocument.empty("Mixer Beat");
        var channel = new MixerChannel(UUID.randomUUID(), "Lead", 0.75, -0.3,
                false, true, List.of())
                .withEffect(MixerEffect.eq(1800.0, 3.0, 1.35, 0.8))
                .withEffect(MixerEffect.delay(240.0, 0.35, 0.2));
        original = original.withMixerState(original.mixerState().addChannel(channel));
        var lane = new Playlist(UUID.randomUUID(), "Lead", List.of()).withMixerChannel(channel.id());
        original = original.addPlaylist(lane);
        Path archive = tempDir.resolve("mixer.mcrap");
        ProjectArchive.save(archive, original);
        var loaded = ProjectArchive.load(archive);
        assertEquals(original.mixerState(), loaded.mixerState());
        assertEquals(channel, loaded.mixerState().channel(channel.id()));
        assertEquals(1.35, loaded.mixerState().channel(channel.id()).effects().get(0).eqQ(), 0.000001);
        assertEquals(channel.id(), loaded.playlist(lane.id()).mixerChannelId());
    }

    @Test void savesAndLoadsAdvancedMixerEffectParametersWithoutLoss() throws IOException {
        var channel = new MixerChannel(UUID.randomUUID(), "Vocal FX", 1.0, 0.0,
                false, false, List.of()).withEffects(List.of(
                MixerEffect.compressor(-12.0, 4.0, 25.0, 120.0, 0.85),
                MixerEffect.gate(-38.0, 9.0, 12.0, 240.0, 1.0),
                MixerEffect.saturation(14.0, 0.2, -2.0, 0.75),
                MixerEffect.bitCrusher(16, 8, -3.0, 0.6),
                MixerEffect.deEsser(7100.0, -34.0, 10.0, 90.0, 0.7),
                MixerEffect.highPass(85.0, 0.9),
                MixerEffect.limiter(-2.0, 120.0, 3.0, 1.0),
                MixerEffect.lowShelf(160.0, -3.0, 0.65, 0.8),
                MixerEffect.highShelf(9000.0, 2.0, 0.9, 0.7)));
        var original = DawDocument.empty("Effect Persistence")
                .withMixerState(DawDocument.empty("Effect Persistence").mixerState().addChannel(channel));
        Path archive = tempDir.resolve("advanced-effects.mcrap");

        ProjectArchive.save(archive, original);
        var loaded = ProjectArchive.load(archive);
        var restored = loaded.mixerState().channel(channel.id());

        assertEquals(channel, restored);
        assertEquals(25.0, restored.effects().get(0).compressorAttackMs(), 0.0001);
        assertEquals(-38.0, restored.effects().get(1).gateThresholdDb(), 0.0001);
        assertEquals(9.0, restored.effects().get(1).gateHysteresisDb(), 0.0001);
        assertEquals(12.0, restored.effects().get(1).gateAttackMs(), 0.0001);
        assertEquals(240.0, restored.effects().get(1).gateReleaseMs(), 0.0001);
        assertEquals(0.2, restored.effects().get(2).saturationBias(), 0.0001);
        assertEquals(16, restored.effects().get(3).bitCrusherBitDepth());
        assertEquals(8, restored.effects().get(3).bitCrusherDownsampleFactor());
        assertEquals(7100.0, restored.effects().get(4).frequencyHz(), 0.0001);
        assertEquals(-34.0, restored.effects().get(4).deEsserThresholdDb(), 0.0001);
        assertEquals(10.0, restored.effects().get(4).deEsserReductionDb(), 0.0001);
        assertEquals(90.0, restored.effects().get(4).deEsserReleaseMs(), 0.0001);
        assertEquals(85.0, restored.effects().get(5).frequencyHz(), 0.0001);
        assertEquals(3.0, restored.effects().get(6).limiterLookAheadMs(), 0.0001);
        assertEquals(0.65, restored.effects().get(7).shelfSlope(), 0.0001);
        assertEquals(0.9, restored.effects().get(8).shelfSlope(), 0.0001);
    }

    @Test void embedsAndRestoresSamplerAssets() throws Exception {
        UUID assetId = UUID.randomUUID();
        byte[] sampleBytes = "embedded sample bytes".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        String checksum = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(sampleBytes));
        Path samplePath = tempDir.resolve("samples/808.wav");
        Files.createDirectories(samplePath.getParent());
        Files.write(samplePath, sampleBytes);
        var asset = new SampleAsset(assetId, "808", "samples/808.wav", SampleFormat.WAV,
                48000, 2, 96000, checksum);
        var region = new SampleRegion(UUID.randomUUID(), assetId, 36, 24, 48,
                1, 127, 0.85, 7, true, 100, 90000, false);
        var instrument = new SamplerInstrument(UUID.randomUUID(), "808 Bass", List.of(region),
                new AdsrEnvelope(0.02, 0.3, 0.7, 0.5));
        var original = DawDocument.empty("Sampler Project").addSampleAsset(asset).addSamplerInstrument(instrument);
        Path archive = tempDir.resolve("sampler.mcrap");

        ProjectArchive.save(archive, original);
        Files.delete(samplePath);
        var loaded = ProjectArchive.load(archive);

        assertEquals(original.sampleLibrary(), loaded.sampleLibrary());
        assertArrayEquals(sampleBytes, Files.readAllBytes(samplePath));
    }



    @Test void savesAndLoadsPlaylistFadeEnvelopes() throws IOException {
        UUID patternId = UUID.randomUUID();
        UUID laneId = UUID.randomUUID();
        var pattern = new com.danikcely.mrs.core.midi.MidiPattern(patternId, "Phrase", 960, List.of());
        var clip = new com.danikcely.mrs.core.playlist.PlaylistClip(
                UUID.randomUUID(), patternId, 0, 960, 1.0, false, 0, 120, 240);
        var lane = new Playlist(laneId, "Vocal", List.of(clip));
        var original = DawDocument.empty("Fades").addMidiPattern(pattern).addPlaylist(lane);
        Path archive = tempDir.resolve("fades.mcrap");

        ProjectArchive.save(archive, original);
        var loaded = ProjectArchive.load(archive);

        var restored = loaded.playlist(laneId).clips().getFirst();
        assertEquals(120, restored.fadeInTicks());
        assertEquals(240, restored.fadeOutTicks());
    }

    @Test void rejectsPlaylistAssignmentToUnknownInstrument() {
        var lane = new Playlist(UUID.randomUUID(), "Broken lane", List.of())
                .withInstrument(UUID.randomUUID());
        assertThrows(IllegalArgumentException.class, () -> DawDocument.empty("Invalid routing").addPlaylist(lane));
    }

    @Test void rejectsPlaylistAssignmentToUnknownMixerChannel() {
        var lane = new Playlist(UUID.randomUUID(), "Broken lane", List.of())
                .withMixerChannel(UUID.randomUUID());
        assertThrows(IllegalArgumentException.class,
                () -> DawDocument.empty("Invalid mixer routing").addPlaylist(lane));
    }

    @Test void savesAndLoadsPerPlaylistInstrumentAssignments() throws IOException {
        UUID instrumentId = UUID.randomUUID();
        var instrument = new SamplerInstrument(instrumentId, "808", List.of());
        var lane = new Playlist(UUID.randomUUID(), "Bass", List.of()).withInstrument(instrumentId);
        var original = DawDocument.empty("Routing")
                .addSamplerInstrument(instrument)
                .addPlaylist(lane);
        Path archive = tempDir.resolve("routing.mcrap");
        ProjectArchive.save(archive, original);
        var loaded = ProjectArchive.load(archive);
        assertEquals(instrumentId, loaded.playlist(lane.id()).instrumentId());
    }

    @Test void rejectsPathTraversalEntries() throws IOException {
        Path archive = tempDir.resolve("unsafe.mcrap");
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(archive))) {
            zip.putNextEntry(new ZipEntry("../outside.txt"));
            zip.write("nope".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        assertThrows(IOException.class, () -> ProjectArchive.load(archive));
    }

    @Test void rejectsUnsupportedFormatVersion() throws IOException {
        Path archive = tempDir.resolve("wrong-version.mcrap");
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(archive))) {
            zip.putNextEntry(new ZipEntry("manifest.json"));
            zip.write("{\"formatVersion\":99,\"projectId\":\"x\",\"projectName\":\"x\"}"
                    .getBytes(java.nio.charset.StandardCharsets.UTF_8));
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("project.json"));
            zip.write("{}".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        assertThrows(IOException.class, () -> ProjectArchive.load(archive));
    }
}
