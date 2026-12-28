package com.danikcely.mrs.core.sampler;

import com.danikcely.mrs.core.midi.MidiNote;
import com.danikcely.mrs.core.midi.MidiPattern;
import com.danikcely.mrs.core.playlist.Playlist;
import com.danikcely.mrs.core.playlist.PlaylistClip;
import com.danikcely.mrs.core.time.TempoMap;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class PlaylistSamplerRendererTest {
    @Test void rendersClipsAtArrangementPositionsWithGainAndMute() {
        UUID asset = UUID.randomUUID();
        UUID patternId = UUID.randomUUID();
        var region = new SampleRegion(UUID.randomUUID(), asset, 60, 0, 127,
                1, 127, 1, 0, false, 0, 0, false);
        var instrument = new SamplerInstrument(UUID.randomUUID(), "Test", List.of(region),
                new AdsrEnvelope(0, 0, 1, 0));
        float[] pcm = new float[8000];
        java.util.Arrays.fill(pcm, 0.5f);
        var samples = Map.of(asset, new SamplePcmData(8000, 1, pcm));
        var note = new MidiNote(UUID.randomUUID(), 60, 127, 0, 0, 480);
        var pattern = new MidiPattern(patternId, "Beat", 960, List.of(note));
        var first = new PlaylistClip(UUID.randomUUID(), patternId, 0, 480, 0.5, false, 0);
        var second = new PlaylistClip(UUID.randomUUID(), patternId, 960, 480, 1.0, false, 0);
        var muted = new PlaylistClip(UUID.randomUUID(), patternId, 1920, 480, 1.0, true, 0);
        var playlist = new Playlist(UUID.randomUUID(), "Arrangement", List.of(first, second, muted));

        float[] output = PlaylistSamplerRenderer.render(playlist, Map.of(patternId, pattern),
                instrument, samples, TempoMap.constant(120), 8000, 8);

        assertEquals(6000 * 2, output.length);
        assertTrue(output[0] > 0.24f && output[0] < 0.26f);
        assertEquals(0, output[2000 * 2], 1.0e-6);
        assertTrue(output[4000 * 2] > 0.49f && output[4000 * 2] < 0.51f);
    }

    @Test void trimsNotesToClipSourceWindowAndOffsetsThem() {
        UUID asset = UUID.randomUUID();
        UUID patternId = UUID.randomUUID();
        var region = new SampleRegion(UUID.randomUUID(), asset, 60, 0, 127,
                1, 127, 1, 0, false, 0, 0, false);
        var instrument = new SamplerInstrument(UUID.randomUUID(), "Test", List.of(region),
                new AdsrEnvelope(0, 0, 1, 0));
        float[] pcm = new float[8000];
        java.util.Arrays.fill(pcm, 0.75f);
        var source = new MidiPattern(patternId, "Phrase", 1920, List.of(
                new MidiNote(UUID.randomUUID(), 60, 127, 0, 0, 960),
                new MidiNote(UUID.randomUUID(), 60, 127, 0, 960, 480)));
        var clip = new PlaylistClip(UUID.randomUUID(), patternId, 480, 480, 1, false, 480);
        float[] output = PlaylistSamplerRenderer.render(new Playlist(UUID.randomUUID(), "Trim", List.of(clip)),
                Map.of(patternId, source), instrument, Map.of(asset, new SamplePcmData(8000, 1, pcm)),
                TempoMap.constant(120), 8000, 4);

        assertEquals(4000 * 2, output.length);
        assertTrue(output[2000 * 2] > 0.74f);
        assertEquals(0, output[0], 1.0e-6);
    }

    @Test void rendersAudioAssetClipsAtOriginalSpeedWithTrimOffsetAndGain() {
        UUID audioId = UUID.randomUUID();
        var instrument = new SamplerInstrument(UUID.randomUUID(), "No MIDI regions", List.of());
        float[] pcm = new float[8000];
        java.util.Arrays.fill(pcm, 0.4f);
        var audio = new SamplePcmData(8000, 1, pcm);
        var clip = new PlaylistClip(UUID.randomUUID(), audioId, 960, 480, 0.5, false, 480);
        Playlist playlist = new Playlist(UUID.randomUUID(), "Vocal", List.of(clip));

        float[] output = PlaylistSamplerRenderer.render(playlist, Map.of(), instrument,
                Map.of(audioId, audio), java.util.Set.of(audioId), TempoMap.constant(120), 8000, 8);

        assertEquals(6000 * 2, output.length);
        assertEquals(0.0f, output[0], 1.0e-6f);
        assertEquals(0.0f, output[2000 * 2], 1.0e-6f);
        assertEquals(0.2f, output[4000 * 2], 1.0e-5f);
        assertEquals(0.2f, output[5999 * 2], 1.0e-5f);
    }

    @Test void appliesLinearFadeInAndFadeOutToAudioClips() {
        UUID audioId = UUID.randomUUID();
        float[] pcm = new float[8000];
        java.util.Arrays.fill(pcm, 0.4f);
        var audio = new SamplePcmData(8000, 1, pcm);
        var clip = new PlaylistClip(UUID.randomUUID(), audioId, 0, 960, 0.5, false, 0, 240, 240);
        float[] output = PlaylistSamplerRenderer.render(
                new Playlist(UUID.randomUUID(), "Faded vocal", List.of(clip)),
                Map.of(), null, Map.of(audioId, audio), java.util.Set.of(audioId),
                TempoMap.constant(120), 8000, 8);

        assertEquals(4000 * 2, output.length);
        assertEquals(0.0f, output[0], 1.0e-6f);
        assertEquals(0.1f, output[500 * 2], 1.0e-5f);
        assertEquals(0.2f, output[1000 * 2], 1.0e-5f);
        assertEquals(0.1f, output[3500 * 2], 1.0e-5f);
        assertEquals(0.0002f, output[3999 * 2], 1.0e-5f);
    }

    @Test void audioClipStopsAtEndOfSourceEvenWhenTimelineClipIsLonger() {
        UUID audioId = UUID.randomUUID();
        var instrument = new SamplerInstrument(UUID.randomUUID(), "No MIDI regions", List.of());
        var audio = new SamplePcmData(8000, 2, new float[]{0.3f, -0.3f, 0.2f, -0.2f});
        var clip = new PlaylistClip(UUID.randomUUID(), audioId, 0, 960, 1, false, 0);
        float[] output = PlaylistSamplerRenderer.render(new Playlist(UUID.randomUUID(), "Short audio", List.of(clip)),
                Map.of(), instrument, Map.of(audioId, audio), java.util.Set.of(audioId),
                TempoMap.constant(120), 8000, 4);
        assertEquals(4000 * 2, output.length);
        assertEquals(0.3f, output[0], 1.0e-6f);
        assertEquals(-0.3f, output[1], 1.0e-6f);
        assertEquals(0.0f, output[4], 1.0e-6f);
    }

    @Test void rejectsMissingPatternAndSourceOverflow() {
        UUID asset = UUID.randomUUID();
        UUID patternId = UUID.randomUUID();
        var instrument = new SamplerInstrument(UUID.randomUUID(), "Test", List.of(
                new SampleRegion(UUID.randomUUID(), asset, 60, 0, 127, 1, 127, 1, 0, false, 0, 0, false)));
        var samples = Map.of(asset, new SamplePcmData(8000, 1, new float[]{0.2f}));
        var missing = new PlaylistClip(UUID.randomUUID(), patternId, 0, 120, 1, false);
        assertThrows(IllegalArgumentException.class, () -> PlaylistSamplerRenderer.render(
                new Playlist(UUID.randomUUID(), "Missing", List.of(missing)), Map.of(), instrument,
                samples, TempoMap.constant(120), 8000, 4));
        var shortPattern = new MidiPattern(patternId, "Short", 120, List.of());
        var overflow = new PlaylistClip(UUID.randomUUID(), patternId, 0, 240, 1, false);
        assertThrows(IllegalArgumentException.class, () -> PlaylistSamplerRenderer.render(
                new Playlist(UUID.randomUUID(), "Overflow", List.of(overflow)), Map.of(patternId, shortPattern),
                instrument, samples, TempoMap.constant(120), 8000, 4));
    }
}
