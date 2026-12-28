package com.danikcely.mrs.audio;

import com.danikcely.mrs.core.midi.MidiPattern;
import com.danikcely.mrs.core.mixer.MixerGraphProcessor;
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
    public enum WavFormat { FLOAT32, PCM16, PCM24, PCM16_DITHERED, PCM24_DITHERED }

    public static final int DEFAULT_SAMPLE_RATE = 44100;
    private static final int DEFAULT_MAX_VOICES = 64;

    private DawAudioExporter() {}

    public static Path exportPlaylist(DawDocument document, UUID playlistId, UUID instrumentId,
                                      Path projectDirectory, Path destination) throws IOException {
        return exportPlaylist(document, playlistId, instrumentId, projectDirectory, destination, WavFormat.FLOAT32);
    }

    public static Path exportPlaylist(DawDocument document, UUID playlistId, UUID instrumentId,
                                      Path projectDirectory, Path destination, WavFormat format) throws IOException {
        Objects.requireNonNull(destination, "destination");
        Objects.requireNonNull(format, "format");
        var playlist = Objects.requireNonNull(document, "document").playlist(
                Objects.requireNonNull(playlistId, "playlistId"));
        float[] rendered = renderPlaylist(document, playlist, instrumentId, projectDirectory);
        if (rendered.length == 0)
            throw new IOException("Playlist contains no audible clips to export.");
        UUID channelId = playlist.mixerChannelId() == null
                ? document.mixerState().masterChannelId() : playlist.mixerChannelId();
        try {
            rendered = MixerGraphProcessor.mix(document.mixerState(), Map.of(channelId, rendered),
                    DEFAULT_SAMPLE_RATE, document.tempoMap(), document.automationLanes());
        } catch (IllegalArgumentException exception) {
            throw new IOException("Could not process mixer routing: " + exception.getMessage(), exception);
        }
        writeWav(destination, rendered, format);
        return destination.toAbsolutePath().normalize();
    }

    /** Renders all MIDI lanes, sums them, and applies the master bus once at the end. */
    public static Path exportMasterMix(DawDocument document, UUID fallbackInstrumentId,
                                       Path projectDirectory, Path destination) throws IOException {
        return exportMasterMix(document, fallbackInstrumentId, projectDirectory, destination, WavFormat.FLOAT32);
    }

    public static Path exportMasterMix(DawDocument document, UUID fallbackInstrumentId,
                                       Path projectDirectory, Path destination, WavFormat format) throws IOException {
        Objects.requireNonNull(document, "document");
        Objects.requireNonNull(projectDirectory, "projectDirectory");
        Objects.requireNonNull(destination, "destination");
        Objects.requireNonNull(format, "format");
        if (document.playlists().isEmpty())
            throw new IOException("Project has no arrangement lanes to mix.");

        Map<UUID, float[]> laneInputs = new HashMap<>();
        UUID masterId = document.mixerState().masterChannelId();
        int renderedLanes = 0;
        for (var playlist : document.playlists()) {
            UUID instrumentId = playlist.instrumentId() == null ? fallbackInstrumentId : playlist.instrumentId();
            float[] lane = renderPlaylist(document, playlist, instrumentId, projectDirectory);
            if (lane.length == 0) continue;
            UUID channelId = playlist.mixerChannelId() == null ? masterId : playlist.mixerChannelId();
            float[] channelInput = laneInputs.get(channelId);
            if (channelInput == null || channelInput.length < lane.length) {
                float[] expanded = new float[lane.length];
                if (channelInput != null) System.arraycopy(channelInput, 0, expanded, 0, channelInput.length);
                channelInput = expanded;
                laneInputs.put(channelId, channelInput);
            }
            for (int i = 0; i < lane.length; i++) channelInput[i] += lane[i];
            renderedLanes++;
        }
        if (renderedLanes == 0)
            throw new IOException("No audible arrangement clips found.");
        int maxLength = laneInputs.values().stream().mapToInt(samples -> samples.length).max().orElse(0);
        for (var entry : new java.util.ArrayList<>(laneInputs.entrySet())) {
            if (entry.getValue().length == maxLength) continue;
            laneInputs.put(entry.getKey(), java.util.Arrays.copyOf(entry.getValue(), maxLength));
        }
        float[] mix;
        try {
            mix = MixerGraphProcessor.mix(document.mixerState(), laneInputs, DEFAULT_SAMPLE_RATE,
                    document.tempoMap(), document.automationLanes());
        } catch (IllegalArgumentException exception) {
            throw new IOException("Could not process mixer routing: " + exception.getMessage(), exception);
        }
        writeWav(destination, mix, format);
        return destination.toAbsolutePath().normalize();
    }

    private static float[] renderPlaylist(DawDocument document, com.danikcely.mrs.core.playlist.Playlist playlist,
                                          UUID instrumentId, Path projectDirectory) throws IOException {
        Objects.requireNonNull(projectDirectory, "projectDirectory");
        Map<UUID, MidiPattern> patterns = document.midiPatterns().stream()
                .collect(Collectors.toUnmodifiableMap(MidiPattern::id, Function.identity()));
        boolean hasMidiClips = playlist.clips().stream().anyMatch(clip -> patterns.containsKey(clip.sourceId()));
        if (hasMidiClips && instrumentId == null)
            throw new IOException("MIDI clips require a sampler instrument.");
        SamplerInstrument instrument = hasMidiClips
                ? document.sampleLibrary().instrument(instrumentId) : null;
        Map<UUID, SamplePcmData> decoded = new HashMap<>();
        Path root = projectDirectory.toAbsolutePath().normalize();
        java.util.Set<UUID> assetIds = new java.util.HashSet<>();
        if (instrument != null)
            instrument.regions().forEach(region -> assetIds.add(region.assetId()));
        java.util.Set<UUID> audioAssetIds = document.sampleLibrary().assets().stream()
                .map(SampleAsset::id).collect(Collectors.toUnmodifiableSet());
        for (var clip : playlist.clips())
            if (audioAssetIds.contains(clip.sourceId())) assetIds.add(clip.sourceId());
        for (UUID assetId : assetIds) {
            SampleAsset asset = document.sampleLibrary().asset(assetId);
            Path sample = root.resolve(asset.relativePath()).normalize();
            if (!sample.startsWith(root))
                throw new IOException("Sample path escapes the project directory: " + asset.name());
            if (!Files.isRegularFile(sample))
                throw new IOException("Missing sample file: " + asset.name());
            decoded.put(asset.id(), SamplePcmLoader.load(sample));
        }
        try {
            return PlaylistSamplerRenderer.render(playlist, patterns, instrument, decoded, audioAssetIds,
                    document.tempoMap(), DEFAULT_SAMPLE_RATE, DEFAULT_MAX_VOICES);
        } catch (IllegalArgumentException | ArithmeticException exception) {
            throw new IOException("Could not render playlist: " + exception.getMessage(), exception);
        }
    }

    private static void writeWav(Path destination, float[] rendered, WavFormat format) throws IOException {
        Path output = destination.toAbsolutePath().normalize();
        switch (format) {
            case FLOAT32 -> WavFileWriter.writeFloat32(output, rendered, DEFAULT_SAMPLE_RATE, 2);
            case PCM16 -> WavFileWriter.writePcm16(output, rendered, DEFAULT_SAMPLE_RATE, 2);
            case PCM24 -> WavFileWriter.writePcm24(output, rendered, DEFAULT_SAMPLE_RATE, 2);
            case PCM16_DITHERED -> WavFileWriter.writePcm16Dithered(output, rendered, DEFAULT_SAMPLE_RATE, 2);
            case PCM24_DITHERED -> WavFileWriter.writePcm24Dithered(output, rendered, DEFAULT_SAMPLE_RATE, 2);
        }
    }

    /**
     * Exports every audible arrangement lane as an independent WAV stem using the
     * selected sampler instrument. Lane names are sanitized and collisions get a stable suffix.
     */
    public static java.util.List<Path> exportStems(DawDocument document, UUID instrumentId,
                                                   Path projectDirectory, Path destinationDirectory)
            throws IOException {
        return exportStems(document, instrumentId, projectDirectory, destinationDirectory, WavFormat.FLOAT32);
    }

    public static java.util.List<Path> exportStems(DawDocument document, UUID instrumentId,
                                                   Path projectDirectory, Path destinationDirectory,
                                                   WavFormat format) throws IOException {
        Objects.requireNonNull(document, "document");
        Objects.requireNonNull(projectDirectory, "projectDirectory");
        Objects.requireNonNull(destinationDirectory, "destinationDirectory");
        Objects.requireNonNull(format, "format");
        if (document.playlists().isEmpty())
            throw new IOException("Project has no arrangement lanes to export.");

        Map<UUID, MidiPattern> patterns = document.midiPatterns().stream()
                .collect(Collectors.toUnmodifiableMap(MidiPattern::id, Function.identity()));
        java.util.Set<String> usedNames = new java.util.HashSet<>();
        java.util.List<Path> exported = new java.util.ArrayList<>();
        StringBuilder manifest = new StringBuilder("lane,instrument,file,sample_rate,format\n");
        Path outputRoot = destinationDirectory.toAbsolutePath().normalize();
        Files.createDirectories(outputRoot);

        for (var playlist : document.playlists()) {
            boolean audible = playlist.clips().stream().filter(clip -> !clip.muted()).anyMatch(clip -> {
                MidiPattern pattern = patterns.get(clip.sourceId());
                if (pattern == null)
                    return document.sampleLibrary().assets().stream()
                            .anyMatch(asset -> asset.id().equals(clip.sourceId()));
                long sourceStart = clip.sourceOffsetTicks();
                long sourceEnd;
                try { sourceEnd = Math.addExact(sourceStart, clip.lengthTicks()); }
                catch (ArithmeticException ignored) { return false; }
                return pattern.notes().stream().anyMatch(note -> note.velocity() > 0
                        && Math.min(note.endTick(), sourceEnd) > Math.max(note.startTick(), sourceStart));
            });
            if (!audible) continue;
            UUID laneChannelId = playlist.mixerChannelId() == null
                    ? document.mixerState().masterChannelId() : playlist.mixerChannelId();
            if (document.mixerState().channel(document.mixerState().masterChannelId()).muted()
                    || !document.mixerState().isAudible(laneChannelId)) continue;

            String base = playlist.name().replaceAll("[^a-zA-Z0-9._-]", "_");
            if (base.isBlank() || base.equals(".") || base.equals("..")) base = "track";
            String filename = base;
            String key = filename.toLowerCase(java.util.Locale.ROOT);
            int suffix = 2;
            while (!usedNames.add(key)) {
                filename = base + "_" + playlist.id().toString().substring(0, 8)
                        + (suffix == 2 ? "" : "_" + suffix);
                key = filename.toLowerCase(java.util.Locale.ROOT);
                suffix++;
            }
            Path destination = outputRoot.resolve(filename + ".wav").normalize();
            if (!destination.startsWith(outputRoot))
                throw new IOException("Invalid stem filename for lane: " + playlist.name());
            UUID laneInstrumentId = playlist.instrumentId() == null ? instrumentId : playlist.instrumentId();
            Path stem = exportPlaylist(document, playlist.id(), laneInstrumentId, projectDirectory, destination, format);
            exported.add(stem);
            String instrumentName = laneInstrumentId == null ? "" : document.sampleLibrary().instrument(laneInstrumentId).name();
            manifest.append(csv(playlist.name())).append(',')
                    .append(csv(instrumentName)).append(',')
                    .append(csv(stem.getFileName().toString())).append(',')
                    .append(DEFAULT_SAMPLE_RATE).append(',')
                    .append(format.name()).append('\n');
        }
        if (exported.isEmpty())
            throw new IOException("No audible clips found in arrangement lanes.");
        Files.writeString(outputRoot.resolve("stems_manifest.csv"), manifest,
                java.nio.charset.StandardCharsets.UTF_8);
        return java.util.List.copyOf(exported);
    }

    private static String csv(String value) {
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }
}
