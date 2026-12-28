package com.danikcely.mrs.audio;

import com.danikcely.mrs.core.midi.MidiPattern;
import com.danikcely.mrs.core.project.DawDocument;
import com.danikcely.mrs.core.sampler.PlaylistSamplerRenderer;
import com.danikcely.mrs.core.sampler.SamplePcmData;
import com.danikcely.mrs.core.sampler.SamplerInstrument;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Connects the immutable DAW document model to the offline playlist renderer.
 * The caller supplies decoded sample PCM so file I/O stays outside the audio worker.
 */
public final class DawPlaybackRenderer {
    private DawPlaybackRenderer() {}

    public static PcmTransport renderPlaylist(DawDocument document, UUID playlistId,
                                              SamplerInstrument instrument,
                                              Map<UUID, SamplePcmData> decodedSamples,
                                              double sampleRate, int maxVoices) {
        Objects.requireNonNull(document, "document");
        Objects.requireNonNull(playlistId, "playlistId");
        Objects.requireNonNull(instrument, "instrument");
        Objects.requireNonNull(decodedSamples, "decodedSamples");

        var playlist = document.playlist(playlistId);
        Map<UUID, MidiPattern> patterns = document.midiPatterns().stream()
                .collect(Collectors.toUnmodifiableMap(MidiPattern::id, Function.identity()));
        float[] rendered = PlaylistSamplerRenderer.render(playlist, patterns, instrument,
                decodedSamples, document.tempoMap(), sampleRate, maxVoices);
        return new PcmTransport(rendered);
    }
}
