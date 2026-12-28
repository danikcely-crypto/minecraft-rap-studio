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
import java.util.HashMap;
import java.util.Map;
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
        Objects.requireNonNull(instrumentId, "instrumentId");
        Objects.requireNonNull(projectDirectory, "projectDirectory");
        Objects.requireNonNull(engine, "engine");

        SamplerInstrument instrument = document.sampleLibrary().instrument(instrumentId);
        Map<UUID, SamplePcmData> decoded = new HashMap<>();
        for (var region : instrument.regions()) {
            SampleAsset asset = document.sampleLibrary().asset(region.assetId());
            if (!decoded.containsKey(asset.id())) {
                Path root = projectDirectory.toAbsolutePath().normalize();
                Path sample = root.resolve(asset.relativePath()).normalize();
                if (!sample.startsWith(root)) throw new IOException("Sample path escapes the project directory.");
                decoded.put(asset.id(), SamplePcmLoader.load(sample));
            }
        }

        PcmTransport transport = DawPlaybackRenderer.renderPlaylist(document, playlistId,
                instrument, decoded, DEFAULT_SAMPLE_RATE, 64);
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
        transport.seek(frame);
        engine.stop();
    }

    public long positionFrames() { return transport.positionFrames(); }
    public long frameCount() { return transport.frameCount(); }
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
