package com.danikcely.mrs.audio;

import com.danikcely.mrs.core.midi.MidiPattern;
import com.danikcely.mrs.core.project.DawDocument;
import com.danikcely.mrs.core.mixer.MixerGraphProcessor;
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

    /**
     * Renders every arrangement lane with its assigned sampler instrument and
     * processes the project's mixer graph into one transport buffer.
     */
    public static PcmTransport renderMasterMix(DawDocument document, UUID fallbackInstrumentId,
                                               Map<UUID, SamplePcmData> decodedSamples,
                                               double sampleRate, int maxVoices) {
        Objects.requireNonNull(document, "document");
        Objects.requireNonNull(decodedSamples, "decodedSamples");
        Map<UUID, MidiPattern> patterns = document.midiPatterns().stream()
                .collect(Collectors.toUnmodifiableMap(MidiPattern::id, Function.identity()));
        java.util.Set<UUID> audioAssetIds = document.sampleLibrary().assets().stream()
                .map(com.danikcely.mrs.core.sampler.SampleAsset::id)
                .collect(Collectors.toUnmodifiableSet());
        Map<UUID, float[]> laneInputs = new java.util.HashMap<>();
        UUID masterId = document.mixerState().masterChannelId();
        for (var playlist : document.playlists()) {
            boolean hasMidiClips = playlist.clips().stream().anyMatch(clip -> patterns.containsKey(clip.sourceId()));
            SamplerInstrument instrument = null;
            if (hasMidiClips) {
                UUID instrumentId = playlist.instrumentId() == null ? fallbackInstrumentId : playlist.instrumentId();
                if (instrumentId == null)
                    throw new IllegalArgumentException("A sampler instrument is required for MIDI playlist clips.");
                instrument = document.sampleLibrary().instrument(instrumentId);
            }
            float[] lane = PlaylistSamplerRenderer.render(playlist, patterns, instrument,
                    decodedSamples, audioAssetIds, document.tempoMap(), sampleRate, maxVoices);
            if (lane.length == 0) continue;
            UUID channelId = playlist.mixerChannelId() == null ? masterId : playlist.mixerChannelId();
            float[] current = laneInputs.get(channelId);
            if (current == null || current.length < lane.length) {
                float[] expanded = new float[lane.length];
                if (current != null) System.arraycopy(current, 0, expanded, 0, current.length);
                current = expanded;
                laneInputs.put(channelId, current);
            }
            for (int i = 0; i < lane.length; i++) current[i] += lane[i];
        }
        if (laneInputs.isEmpty()) return new PcmTransport(new float[0], (int) Math.round(sampleRate));
        int frameBufferLength = laneInputs.values().stream().mapToInt(samples -> samples.length).max().orElse(0);
        for (var entry : new java.util.ArrayList<>(laneInputs.entrySet())) {
            if (entry.getValue().length != frameBufferLength)
                laneInputs.put(entry.getKey(), java.util.Arrays.copyOf(entry.getValue(), frameBufferLength));
        }
        return new PcmTransport(MixerGraphProcessor.mix(document.mixerState(), laneInputs, sampleRate,
                document.tempoMap(), document.automationLanes()), (int) Math.round(sampleRate));
    }

    public static PcmTransport renderPlaylist(DawDocument document, UUID playlistId,
                                              SamplerInstrument instrument,
                                              Map<UUID, SamplePcmData> decodedSamples,
                                              double sampleRate, int maxVoices) {
        Objects.requireNonNull(document, "document");
        Objects.requireNonNull(playlistId, "playlistId");
        Objects.requireNonNull(decodedSamples, "decodedSamples");

        var playlist = document.playlist(playlistId);
        Map<UUID, MidiPattern> patterns = document.midiPatterns().stream()
                .collect(Collectors.toUnmodifiableMap(MidiPattern::id, Function.identity()));
        java.util.Set<UUID> audioAssetIds = document.sampleLibrary().assets().stream()
                .map(com.danikcely.mrs.core.sampler.SampleAsset::id)
                .collect(Collectors.toUnmodifiableSet());
        float[] rendered = PlaylistSamplerRenderer.render(playlist, patterns, instrument,
                decodedSamples, audioAssetIds, document.tempoMap(), sampleRate, maxVoices);
        if (rendered.length == 0) return new PcmTransport(rendered, (int) Math.round(sampleRate));
        UUID channelId = playlist.mixerChannelId() == null
                ? document.mixerState().masterChannelId() : playlist.mixerChannelId();
        float[] mixed = MixerGraphProcessor.mix(document.mixerState(), Map.of(channelId, rendered), sampleRate,
                document.tempoMap(), document.automationLanes());
        return new PcmTransport(mixed, (int) Math.round(sampleRate));
    }
}
