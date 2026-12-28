package com.danikcely.mrs.audio;

import com.danikcely.mrs.core.midi.MidiPattern;
import com.danikcely.mrs.core.project.DawDocument;
import com.danikcely.mrs.core.sampler.PlaylistSamplerRenderer;
import com.danikcely.mrs.core.sampler.SampleAsset;
import com.danikcely.mrs.core.sampler.SamplePcmData;
import com.danikcely.mrs.core.sampler.SamplePcmLoader;
import com.danikcely.mrs.core.sampler.SamplerInstrument;
import com.danikcely.mrs.core.sampler.WavFileWriter;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Offline stereo WAV export for one playlist rendered through the selected sampler instrument. */
public final class DawAudioExporter {
    public static final int DEFAULT_SAMPLE_RATE = 44100;
    private static final int DEFAULT_MAX_VOICES = 64;

    private DawAudioExporter() {}

    public static Path exportPlaylist(DawDocument document, UUID playlistId, UUID instrumentId,
                                      Path projectDirectory, Path destination) throws IOException {
        Objects.requireNonNull(document, "document");
        Objects.requireNonNull(playlistId, "playlistId");
        Objects.requireNonNull(instrumentId, "instrumentId");
        Objects.requireNonNull(projectDirectory, "projectDirectory");
        Objects.requireNonNull(destination, "destination");

        SamplerInstrument instrument = document.sampleLibrary().instrument(instrumentId);
        Map<UUID, SamplePcmData> decoded = new HashMap<>();
        Path root = projectDirectory.toAbsolutePath().normalize();
        for (var region : instrument.regions()) {
            SampleAsset asset = document.sampleLibrary().asset(region.assetId());
            if (decoded.containsKey(asset.id())) continue;
            Path sample = root.resolve(asset.relativePath()).normalize();
            if (!sample.startsWith(root))
                throw new IOException("Sample path escapes the project directory: " + asset.name());
            if (!Files.isRegularFile(sample))
                throw new IOException("Missing sample file: " + asset.name());
            decoded.put(asset.id(), SamplePcmLoader.load(sample));
        }

        var playlist = document.playlist(playlistId);
        Map<UUID, MidiPattern> patterns = document.midiPatterns().stream()
                .collect(Collectors.toUnmodifiableMap(MidiPattern::id, Function.identity()));
        float[] rendered;
        try {
            rendered = PlaylistSamplerRenderer.render(playlist, patterns, instrument, decoded,
                    document.tempoMap(), DEFAULT_SAMPLE_RATE, DEFAULT_MAX_VOICES);
        } catch (IllegalArgumentException | ArithmeticException exception) {
            throw new IOException("Could not render playlist: " + exception.getMessage(), exception);
        }
        if (rendered.length == 0)
            throw new IOException("Playlist contains no audible MIDI notes to export.");

        Path output = destination.toAbsolutePath().normalize();
        WavFileWriter.writeFloat32(output, rendered, DEFAULT_SAMPLE_RATE, 2);
        return output;
    }
}
