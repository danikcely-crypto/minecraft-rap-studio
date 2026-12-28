package com.danikcely.mrs.audio;

import com.danikcely.mrs.audio.api.AudioDeviceInfo;
import com.danikcely.mrs.audio.api.AudioFormatSpec;
import com.danikcely.mrs.core.project.DawDocument;
import com.danikcely.mrs.core.sampler.SamplePcmData;
import com.danikcely.mrs.core.sampler.SamplePcmLoader;
import com.danikcely.mrs.core.sampler.SampleAsset;
import com.danikcely.mrs.core.sampler.SamplerInstrument;

import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Owns one desktop playback lifecycle: sample decoding, arrangement render and output device.
 * Construct/open this on a worker thread; sample decoding and arrangement rendering are synchronous.
 */
public final class DawAudioSession implements DawPlaybackController.Session {
    public static final int DEFAULT_SAMPLE_RATE = 44100;
    private static final AudioFormatSpec DEFAULT_FORMAT = new AudioFormatSpec(44100, 2, 16, 256);

    private final JavaSoundAudioEngine engine;
    private final PcmTransport transport;
    private boolean closed;

    private DawAudioSession(JavaSoundAudioEngine engine, PcmTransport transport) {
        this.engine = engine;
        this.transport = transport;
    }

    public static DawAudioSession open(DawDocument document, UUID playlistId, UUID instrumentId,
                                       Path projectDirectory) throws IOException {
        return open(document, playlistId, instrumentId, projectDirectory, new JavaSoundAudioEngine());
    }

    static DawAudioSession open(DawDocument document, UUID playlistId, UUID instrumentId,
                                Path projectDirectory, JavaSoundAudioEngine engine) throws IOException {
        Objects.requireNonNull(document, "document");
        Objects.requireNonNull(playlistId, "playlistId");
        Objects.requireNonNull(projectDirectory, "projectDirectory");
        Objects.requireNonNull(engine, "engine");

        var playlist = document.playlist(playlistId);
        Set<UUID> midiPatternIds = document.midiPatterns().stream()
                .map(com.danikcely.mrs.core.midi.MidiPattern::id).collect(java.util.stream.Collectors.toSet());
        boolean hasMidiClips = playlist.clips().stream().anyMatch(clip -> midiPatternIds.contains(clip.sourceId()));
        if (hasMidiClips && instrumentId == null)
            throw new IllegalArgumentException("MIDI clips require a sampler instrument.");
        SamplerInstrument instrument = hasMidiClips ? document.sampleLibrary().instrument(instrumentId) : null;
        Map<UUID, SamplePcmData> decoded = loadSamples(document,
                hasMidiClips ? Set.of(instrumentId) : Set.of(), projectDirectory);
        PcmTransport transport = DawPlaybackRenderer.renderPlaylist(document, playlistId,
                instrument, decoded, DEFAULT_SAMPLE_RATE, 64);
        return openTransport(transport, engine);
    }

    /** Opens playback for the complete arrangement, honoring per-lane instruments and mixer routing. */
    public static DawAudioSession openMasterMix(DawDocument document, UUID fallbackInstrumentId,
                                                Path projectDirectory) throws IOException {
        return openMasterMix(document, fallbackInstrumentId, projectDirectory, new JavaSoundAudioEngine());
    }

    static DawAudioSession openMasterMix(DawDocument document, UUID fallbackInstrumentId,
                                         Path projectDirectory, JavaSoundAudioEngine engine) throws IOException {
        Objects.requireNonNull(document, "document");
        Objects.requireNonNull(projectDirectory, "projectDirectory");
        Objects.requireNonNull(engine, "engine");
        Set<UUID> instrumentIds = new HashSet<>();
        Set<UUID> midiPatternIds = document.midiPatterns().stream()
                .map(com.danikcely.mrs.core.midi.MidiPattern::id).collect(java.util.stream.Collectors.toSet());
        for (var playlist : document.playlists()) {
            boolean hasMidiClips = playlist.clips().stream().anyMatch(clip -> midiPatternIds.contains(clip.sourceId()));
            if (hasMidiClips) {
                UUID instrumentId = playlist.instrumentId() == null ? fallbackInstrumentId : playlist.instrumentId();
                if (instrumentId == null)
                    throw new IllegalArgumentException("MIDI clips require a sampler instrument.");
                instrumentIds.add(instrumentId);
            }
        }
        Map<UUID, SamplePcmData> decoded = loadSamples(document, instrumentIds, projectDirectory);
        PcmTransport transport = DawPlaybackRenderer.renderMasterMix(document, fallbackInstrumentId,
                decoded, DEFAULT_SAMPLE_RATE, 64);
        return openTransport(transport, engine);
    }

    private static Map<UUID, SamplePcmData> loadSamples(DawDocument document, Set<UUID> instrumentIds,
                                                        Path projectDirectory) throws IOException {
        Map<UUID, SamplePcmData> decoded = new HashMap<>();
        Path root = projectDirectory.toAbsolutePath().normalize();
        for (UUID instrumentId : instrumentIds) {
            SamplerInstrument instrument = document.sampleLibrary().instrument(instrumentId);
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
        }
        Set<UUID> audioClipAssets = new HashSet<>();
        for (var playlist : document.playlists()) {
            for (var clip : playlist.clips()) {
                if (document.sampleLibrary().assets().stream().anyMatch(asset -> asset.id().equals(clip.sourceId())))
                    audioClipAssets.add(clip.sourceId());
            }
        }
        for (UUID assetId : audioClipAssets) {
            if (decoded.containsKey(assetId)) continue;
            SampleAsset asset = document.sampleLibrary().asset(assetId);
            Path sample = root.resolve(asset.relativePath()).normalize();
            if (!sample.startsWith(root))
                throw new IOException("Audio clip path escapes the project directory: " + asset.name());
            if (!Files.isRegularFile(sample))
                throw new IOException("Missing audio clip file: " + asset.name());
            decoded.put(asset.id(), SamplePcmLoader.load(sample));
        }
        return Map.copyOf(decoded);
    }

    private static DawAudioSession openTransport(PcmTransport transport, JavaSoundAudioEngine engine)
            throws IOException {
        var outputs = engine.devices().stream()
                .filter(device -> device.direction() != AudioDeviceInfo.Direction.INPUT && device.maxChannels() >= 2)
                .toList();
        if (outputs.isEmpty()) throw new IOException("No stereo audio output device is available.");

        boolean opened = false;
        try {
            engine.setRenderSource(transport);
            engine.open(outputs.getFirst(), DEFAULT_FORMAT);
            opened = true;
            return new DawAudioSession(engine, transport);
        } finally {
            if (!opened) engine.close();
        }
    }

    public synchronized void play() {
        ensureOpen();
        transport.play();
        if (!engine.isRunning()) engine.start();
    }

    public synchronized void pause() {
        ensureOpen();
        transport.pause();
        engine.stop();
    }

    public synchronized void stop() {
        ensureOpen();
        transport.stop();
        engine.stop();
    }

    @Override
    public synchronized void seek(long frame) {
        ensureOpen();
        transport.pause();
        transport.seek(frame);
        engine.stop();
    }

    public long positionFrames() { return transport.positionFrames(); }
    public long frameCount() { return transport.frameCount(); }
    public StereoLevelMeter.Snapshot levels() { return transport.levels(); }
    public boolean isLoopEnabled() { return transport.isLoopEnabled(); }
    public long loopStartFrame() { return transport.loopStartFrame(); }
    public long loopEndFrame() { return transport.loopEndFrame(); }
    public void setLoopRegion(long startFrame, long endFrame) { transport.setLoopRegion(startFrame, endFrame); }
    public void clearLoopRegion() { transport.clearLoopRegion(); }
    public boolean isPlaying() { return transport.isPlaying(); }
    public synchronized boolean isOutputRunning() { return engine.isRunning(); }

    private void ensureOpen() {
        if (closed) throw new IllegalStateException("Audio session is closed.");
    }

    @Override
    public synchronized void close() {
        if (closed) return;
        closed = true;
        engine.close();
        transport.stop();
    }
}
