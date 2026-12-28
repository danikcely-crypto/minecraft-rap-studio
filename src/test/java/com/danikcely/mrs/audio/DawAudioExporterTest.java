package com.danikcely.mrs.audio;

import com.danikcely.mrs.core.playlist.Playlist;
import com.danikcely.mrs.core.project.DawDocument;
import com.danikcely.mrs.core.sampler.SamplerInstrument;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class DawAudioExporterTest {
    @TempDir Path directory;

    @Test void refusesToCreateAnEmptyWaveForAnEmptyPlaylist() {
        UUID playlistId = UUID.randomUUID();
        UUID instrumentId = UUID.randomUUID();
        DawDocument document = DawDocument.empty("Export test")
                .addPlaylist(new Playlist(playlistId, "Main", List.of()))
                .addSamplerInstrument(new SamplerInstrument(instrumentId, "Default", List.of()));

        IOException error = assertThrows(IOException.class, () -> DawAudioExporter.exportPlaylist(
                document, playlistId, instrumentId, directory.resolve("project"), directory.resolve("out.wav")));
        assertTrue(error.getMessage().contains("no audible MIDI notes"));
        assertFalse(directory.resolve("out.wav").toFile().exists());
    }

    @Test void rejectsUnknownPlaylist() {
        UUID instrumentId = UUID.randomUUID();
        DawDocument document = DawDocument.empty("Export test")
                .addSamplerInstrument(new SamplerInstrument(instrumentId, "Default", List.of()));
        assertThrows(IllegalArgumentException.class, () -> DawAudioExporter.exportPlaylist(
                document, UUID.randomUUID(), instrumentId, directory, directory.resolve("out.wav")));
    }
}
