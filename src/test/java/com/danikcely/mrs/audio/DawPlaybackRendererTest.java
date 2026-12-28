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

    @Test void singlePlaylistPlaybackAppliesItsAssignedMixerChannel() {
        UUID assetId = UUID.randomUUID();
        UUID instrumentId = UUID.randomUUID();
        UUID patternId = UUID.randomUUID();
        UUID playlistId = UUID.randomUUID();
        UUID insertId = UUID.randomUUID();
        var asset = new com.danikcely.mrs.core.sampler.SampleAsset(assetId, "Tone", "samples/tone.wav",
                com.danikcely.mrs.core.sampler.SampleFormat.WAV, 8000, 1, 4000, "0".repeat(64));
        var region = new com.danikcely.mrs.core.sampler.SampleRegion(UUID.randomUUID(), assetId,
                60, 0, 127, 1, 127, 1.0, 0, false, 0, 0, false);
        var instrument = new SamplerInstrument(instrumentId, "Tone", List.of(region));
        var pattern = new com.danikcely.mrs.core.midi.MidiPattern(patternId, "Note", 960, List.of(
                new com.danikcely.mrs.core.midi.MidiNote(UUID.randomUUID(), 60, 110, 0, 0, 960)));
        var playlist = new Playlist(playlistId, "Muted insert lane", List.of(
                new com.danikcely.mrs.core.playlist.PlaylistClip(UUID.randomUUID(), patternId, 0, 960, 1.0, false)))
                .withInstrument(instrumentId).withMixerChannel(insertId);
        var insert = new com.danikcely.mrs.core.mixer.MixerChannel(insertId, "Muted Insert",
                1.0, 0.0, true, false, List.of());
        var mixer = DawDocument.empty("Mixer base").mixerState().addChannel(insert);
        DawDocument document = DawDocument.empty("Single lane routing").withMixerState(mixer)
                .addSampleAsset(asset).addSamplerInstrument(instrument).addMidiPattern(pattern)
                .addPlaylist(playlist);
        float[] sample = new float[4000];
        java.util.Arrays.fill(sample, 0.25f);
        PcmTransport transport = DawPlaybackRenderer.renderPlaylist(document, playlistId, instrument,
                Map.of(assetId, new com.danikcely.mrs.core.sampler.SamplePcmData(8000, 1, sample)), 8000, 8);
        assertTrue(transport.frameCount() > 0);
        transport.play();
        float[] rendered = new float[Math.toIntExact(transport.frameCount() * 2)];
        transport.render(rendered, Math.toIntExact(transport.frameCount()));
        assertTrue(java.util.Arrays.stream(toDoubles(rendered)).allMatch(value -> value == 0.0),
                "A muted assigned insert must silence single-playlist playback");
    }

    private static double[] toDoubles(float[] values) {
        double[] result = new double[values.length];
        for (int i = 0; i < values.length; i++) result[i] = values[i];
        return result;
    }
    @Test void rendersAudioOnlyPlaylistWithoutSamplerInstrument() {
        UUID playlistId = UUID.randomUUID();
        UUID assetId = UUID.randomUUID();
        var asset = new com.danikcely.mrs.core.sampler.SampleAsset(assetId, "Vocal", "samples/vocal.wav",
                com.danikcely.mrs.core.sampler.SampleFormat.WAV, 8000, 1, 4000, "b".repeat(64));
        DawDocument document = DawDocument.empty("Audio only")
                .addSampleAsset(asset)
                .addPlaylist(new Playlist(playlistId, "Vocals", List.of()))
                .addAudioClip(playlistId, assetId, 0, 0, 1120);
        float[] source = new float[4000];
        java.util.Arrays.fill(source, 0.25f);
        var decoded = Map.of(assetId, new com.danikcely.mrs.core.sampler.SamplePcmData(8000, 1, source));

        PcmTransport lane = DawPlaybackRenderer.renderPlaylist(document, playlistId, null, decoded, 8000, 8);
        PcmTransport master = DawPlaybackRenderer.renderMasterMix(document, null, decoded, 8000, 8);

        assertEquals(4000, lane.frameCount());
        assertEquals(4000, master.frameCount());
        lane.play();
        float[] output = new float[8000];
        lane.render(output, 4000);
        assertEquals(0.25f, output[0], 1.0e-5f);
        assertEquals(0.25f, output[1], 1.0e-5f);
    }

    @Test void rejectsUnknownPlaylist() {
        DawDocument document = DawDocument.empty("Playback test");
        assertThrows(IllegalArgumentException.class, () -> DawPlaybackRenderer.renderPlaylist(
                document, UUID.randomUUID(),
                new SamplerInstrument(UUID.randomUUID(), "Empty instrument", List.of()),
                Map.of(), 44100, 8));
    }
}
