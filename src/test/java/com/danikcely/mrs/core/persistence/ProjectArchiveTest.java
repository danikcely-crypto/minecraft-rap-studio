package com.danikcely.mrs.core.persistence;

import com.danikcely.mrs.core.project.DawDocument;
import com.danikcely.mrs.core.sampler.SampleAsset;
import com.danikcely.mrs.core.sampler.SampleFormat;
import com.danikcely.mrs.core.sampler.SampleRegion;
import com.danikcely.mrs.core.sampler.SamplerInstrument;
import java.util.List;
import java.util.UUID;
import com.danikcely.mrs.core.mixer.MixerChannel;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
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
                false, true, List.of());
        original = original.withMixerState(original.mixerState().addChannel(channel));
        Path archive = tempDir.resolve("mixer.mcrap");

        ProjectArchive.save(archive, original);
        var loaded = ProjectArchive.load(archive);

        assertEquals(original.mixerState(), loaded.mixerState());
        assertEquals(channel, loaded.mixerState().channel(channel.id()));
    }

    @Test void savesAndLoadsSamplerLibrary() throws IOException {
        UUID assetId = UUID.randomUUID();
        var asset = new SampleAsset(assetId, "808", "samples/808.wav", SampleFormat.WAV,
                48000, 2, 96000,
                "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef");
        var region = new SampleRegion(UUID.randomUUID(), assetId, 36, 24, 48,
                1, 127, 0.85, 7, true, 100, 90000, false);
        var instrument = new SamplerInstrument(UUID.randomUUID(), "808 Bass", List.of(region));
        var original = DawDocument.empty("Sampler Project")
                .addSampleAsset(asset).addSamplerInstrument(instrument);
        Path archive = tempDir.resolve("sampler.mcrap");

        ProjectArchive.save(archive, original);
        var loaded = ProjectArchive.load(archive);

        assertEquals(original.sampleLibrary(), loaded.sampleLibrary());
        assertEquals(asset, loaded.sampleLibrary().asset(assetId));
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
