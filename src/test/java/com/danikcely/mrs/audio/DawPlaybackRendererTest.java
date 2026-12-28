package com.danikcely.mrs.audio;

import com.danikcely.mrs.core.project.DawDocument;
import com.danikcely.mrs.core.sampler.SamplerInstrument;
import com.danikcely.mrs.core.playlist.Playlist;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class DawPlaybackRendererTest {
    @Test void rendersSelectedDocumentPlaylistIntoControllableTransport() {
        DawDocument document = DawDocument.empty("Playback test");
        Playlist playlist = new Playlist(UUID.randomUUID(), "Empty arrangement", List.of());
        document = document.addPlaylist(playlist);

        PcmTransport transport = DawPlaybackRenderer.renderPlaylist(document, playlist.id(),
                new SamplerInstrument(UUID.randomUUID(), "Empty instrument", List.of()),
                Map.of(), 44100, 8);

        assertEquals(0, transport.frameCount());
        assertFalse(transport.isPlaying());
        transport.play();
        assertTrue(transport.isFinished());
    }

    @Test void rendersAllAssignedPlaylistLanesIntoMasterTransport() {
        DawDocument document = DawDocument.empty("Master playback test");
        UUID instrumentId = UUID.randomUUID();
        SamplerInstrument instrument = new SamplerInstrument(instrumentId, "Empty instrument", List.of());
        document = document.addSamplerInstrument(instrument);
        document = document.addPlaylist(new Playlist(UUID.randomUUID(), "Drums", List.of())
                .withInstrument(instrumentId));
        document = document.addPlaylist(new Playlist(UUID.randomUUID(), "Bass", List.of())
                .withInstrument(instrumentId));

        PcmTransport transport = DawPlaybackRenderer.renderMasterMix(document, instrumentId,
                Map.of(), 44100, 8);

        assertEquals(0, transport.frameCount());
        assertFalse(transport.isPlaying());
        transport.play();
        assertTrue(transport.isFinished());
    }

    @Test void rejectsUnknownPlaylist() {
        DawDocument document = DawDocument.empty("Playback test");
        assertThrows(IllegalArgumentException.class, () -> DawPlaybackRenderer.renderPlaylist(
                document, UUID.randomUUID(),
                new SamplerInstrument(UUID.randomUUID(), "Empty instrument", List.of()),
                Map.of(), 44100, 8));
    }
}
