package com.danikcely.mrs.core.project;

import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.UUID;
import com.danikcely.mrs.core.playlist.Playlist;
import com.danikcely.mrs.core.sampler.SampleAsset;
import com.danikcely.mrs.core.sampler.SampleFormat;
import static org.junit.jupiter.api.Assertions.*;

class DawDocumentTest {
    @Test void addsAudioAssetToPlaylistAndValidatesSourceDuration() {
        UUID playlistId = UUID.randomUUID();
        UUID assetId = UUID.randomUUID();
        SampleAsset asset = new SampleAsset(assetId, "Vocal take", "samples/vocal.wav",
                SampleFormat.WAV, 8000, 1, 4000, "a".repeat(64));
        DawDocument document = DawDocument.empty("Audio clip project")
                .addSampleAsset(asset)
                .addPlaylist(new Playlist(playlistId, "Vocals", List.of()));

        DawDocument withClip = document.addAudioClip(playlistId, assetId, 1920, 0, 960);
        var clip = withClip.playlist(playlistId).clips().getFirst();
        assertEquals(assetId, clip.sourceId());
        assertEquals(1920, clip.startTick());
        assertEquals(960, clip.lengthTicks());
        assertTrue(document.playlist(playlistId).clips().isEmpty());
        assertThrows(IllegalArgumentException.class,
                () -> document.addAudioClip(playlistId, assetId, 0, 0, 1200));
    }

    @Test void createsAnEmptyDocumentWithMatchingTempo() {
        var document = DawDocument.empty("New beat");
        assertEquals(140, document.project().bpm());
        assertEquals(140, document.tempoMap().bpmAt(0));
    }
}
