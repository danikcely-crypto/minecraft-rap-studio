package com.danikcely.mrs.client;

import com.danikcely.mrs.audio.DawAudioSession;
import com.danikcely.mrs.audio.MicrophoneRecorder;
import com.danikcely.mrs.audio.DawAudioExporter;
import com.danikcely.mrs.audio.DawPlaybackController;
import com.danikcely.mrs.core.persistence.ProjectArchive;
import com.danikcely.mrs.core.project.DawDocument;
import com.danikcely.mrs.core.playlist.Playlist;
import com.danikcely.mrs.core.sampler.SampleAsset;
import com.danikcely.mrs.core.sampler.SampleImporter;
import com.danikcely.mrs.core.midi.MidiFileIO;
import com.danikcely.mrs.core.midi.MidiPattern;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public final class StudioScreen extends Screen {
    private DawDocument document = DawDocument.empty("Untitled Beat");
    private String status = "Ready";
    private DawPlaybackController playbackController;
    private long lastMetricsPollMillis;
    private MicrophoneRecorder microphoneRecorder;
    private boolean microphoneOperationPending;
    private long microphoneStartTick;

    public StudioScreen() {
        super(Component.literal("Minecraft Rap Studio"));
    }

    @Override
    protected void init() {
        if (playbackController == null) createPlaybackController();
        int left = Math.max(12, this.width / 2 - 190);
        this.addRenderableWidget(Button.builder(Component.literal("NEW PROJECT"), button -> {
            resetPlaybackController();
            this.document = DawDocument.empty("Untitled Beat");
            this.status = "New project created";
        }).bounds(left, 52, 112, 20).build());

        this.addRenderableWidget(Button.builder(Component.literal("SAVE PROJECT"), button -> saveProject())
                .bounds(left + 120, 52, 112, 20).build());

        this.addRenderableWidget(Button.builder(Component.literal("PLAY MIX"), button -> startPlayback())
                .bounds(left + 240, 52, 58, 20).build());
        this.addRenderableWidget(Button.builder(Component.literal("PAUSE"), button -> {
            if (playbackController != null) playbackController.pause();
        }).bounds(left + 302, 52, 58, 20).build());
        this.addRenderableWidget(Button.builder(Component.literal("STOP"), button -> {
            if (playbackController != null) playbackController.stop();
        }).bounds(left + 364, 52, 58, 20).build());

        this.addRenderableWidget(Button.builder(Component.literal("LOOP"), button -> {
            if (playbackController == null) return;
            DawPlaybackController.Metrics metrics = playbackController.metrics();
            if (metrics.frameCount() <= 0) {
                status = "Start PLAY MIX before enabling loop";
            } else if (metrics.loopEnabled()) {
                playbackController.clearLoopRegion();
                status = "Loop disabled";
            } else {
                playbackController.setLoopRegion(0, metrics.frameCount());
                status = "Looping full arrangement";
            }
        }).bounds(left + 426, 52, 58, 20).build());

        this.addRenderableWidget(Button.builder(Component.literal("OPEN PIANO ROLL"), button ->
                this.minecraft.gui.setScreen(new PianoRollScreen(this, document, updated -> document = updated)))
                .bounds(left + 240, 80, 132, 20).build());

        this.addRenderableWidget(Button.builder(Component.literal("OPEN LATEST PROJECT"), button -> loadLatestProject())
                .bounds(left, 80, 160, 20).build());

        this.addRenderableWidget(Button.builder(Component.literal("OPEN PLAYLIST"), button ->
                this.minecraft.gui.setScreen(new PlaylistScreen(this, document, updated -> document = updated,
                        () -> {
                            if (playbackController == null) return -1L;
                            playbackController.refreshMetrics();
                            long frames = playbackController.metrics().positionFrames();
                            return document.tempoMap().tickAtSeconds(frames / (double) DawAudioSession.DEFAULT_SAMPLE_RATE);
                        })))
                .bounds(left + 170, 80, 132, 20).build());

        this.addRenderableWidget(Button.builder(Component.literal("STEP SEQUENCER"), button ->
                this.minecraft.gui.setScreen(new StepSequencerScreen(this, document, updated -> document = updated)))
                .bounds(left + 310, 80, 132, 20).build());

        this.addRenderableWidget(Button.builder(Component.literal("RECORD MIC"), button ->
                toggleMicrophoneRecording()).bounds(left, 108, 150, 20).build());

        this.addRenderableWidget(Button.builder(Component.literal("MIXER"), button ->
                this.minecraft.gui.setScreen(new MixerScreen(this, document, updated -> document = updated)))
                .bounds(left + 170, 108, 132, 20).build());

        this.addRenderableWidget(Button.builder(Component.literal("SAMPLER"), button ->
                this.minecraft.gui.setScreen(new SamplerScreen(this, document, updated -> document = updated,
                        this.minecraft.gameDirectory.toPath().resolve("mrs").resolve("projects"))))
                .bounds(left + 310, 108, 132, 20).build());

        this.addRenderableWidget(Button.builder(Component.literal("EXPORT WAV"), button -> exportWav())
                .bounds(left, 130, 112, 20).build());

        this.addRenderableWidget(Button.builder(Component.literal("EXPORT MIDI"), button -> exportMidi())
                .bounds(left + 120, 130, 112, 20).build());

        this.addRenderableWidget(Button.builder(Component.literal("EXPORT STEMS"), button -> exportStems())
                .bounds(left + 240, 130, 112, 20).build());

        this.addRenderableWidget(Button.builder(Component.literal("EXPORT MIX"), button -> exportMasterMix())
                .bounds(left + 360, 130, 112, 20).build());

        this.addRenderableWidget(Button.builder(Component.literal("CLOSE"), button -> this.onClose())
                .bounds(this.width - 92, this.height - 30, 80, 20).build());
    }

    private void createPlaybackController() {
        playbackController = new DawPlaybackController(this.minecraft::execute, state ->
                this.status = "Audio: " + state.name().toLowerCase(java.util.Locale.ROOT));
    }

    private void resetPlaybackController() {
        if (playbackController != null) playbackController.close();
        createPlaybackController();
    }

    private void startPlayback() {
        if (document.playlists().isEmpty()) {
            status = "Add arrangement lanes before playback";
            return;
        }
        DawDocument snapshot = document;
        var midiPatternIds = snapshot.midiPatterns().stream()
                .map(com.danikcely.mrs.core.midi.MidiPattern::id).collect(java.util.stream.Collectors.toSet());
        boolean hasMidiClips = snapshot.playlists().stream().flatMap(lane -> lane.clips().stream())
                .anyMatch(clip -> midiPatternIds.contains(clip.sourceId()));
        if (hasMidiClips && snapshot.sampleLibrary().instruments().isEmpty()) {
            status = "MIDI clips need a sampler instrument; audio-only clips can play without one";
            return;
        }
        if (playbackController == null) createPlaybackController();
        var fallbackInstrumentId = snapshot.sampleLibrary().instruments().isEmpty()
                ? null : snapshot.sampleLibrary().instruments().getFirst().id();
        var projectDirectory = this.minecraft.gameDirectory.toPath().resolve("mrs").resolve("projects");
        if (playbackController.state() == DawPlaybackController.State.IDLE
                || playbackController.state() == DawPlaybackController.State.FAILED) {
            playbackController.open(() ->
                    DawAudioSession.openMasterMix(snapshot, fallbackInstrumentId, projectDirectory));
        }
        playbackController.play();
    }

    private void exportWav() {
        if (document.playlists().isEmpty()) {
            status = "Add a playlist before exporting";
            return;
        }
        DawDocument snapshot = document;
        var playlist = snapshot.playlists().getFirst();
        var selectedLane = snapshot.playlist(playlist.id());
        var midiPatternIds = snapshot.midiPatterns().stream()
                .map(com.danikcely.mrs.core.midi.MidiPattern::id).collect(java.util.stream.Collectors.toSet());
        boolean hasMidiClips = selectedLane.clips().stream().anyMatch(clip -> midiPatternIds.contains(clip.sourceId()));
        UUID instrumentId = selectedLane.instrumentId() != null ? selectedLane.instrumentId()
                : snapshot.sampleLibrary().instruments().isEmpty() ? null
                : snapshot.sampleLibrary().instruments().getFirst().id();
        if (hasMidiClips && instrumentId == null) {
            status = "Selected lane has MIDI clips but no sampler instrument";
            return;
        }
        Path gameDirectory = this.minecraft.gameDirectory.toPath();
        Path projectDirectory = gameDirectory.resolve("mrs").resolve("projects");
        String safeProject = snapshot.project().name().replaceAll("[^a-zA-Z0-9._-]", "_");
        String safePlaylist = playlist.name().replaceAll("[^a-zA-Z0-9._-]", "_");
        Path destination = gameDirectory.resolve("mrs").resolve("exports")
                .resolve(safeProject + "_" + safePlaylist + ".wav");
        var client = this.minecraft;
        status = "Exporting WAV...";
        CompletableFuture.supplyAsync(() -> {
            try {
                return DawAudioExporter.exportPlaylist(snapshot, playlist.id(), instrumentId,
                        projectDirectory, destination);
            } catch (IOException exception) {
                throw new java.util.concurrent.CompletionException(exception);
            }
        }).whenComplete((file, failure) -> client.execute(() -> {
            if (failure == null) {
                status = "WAV exported: " + file.getFileName();
            } else {
                Throwable cause = failure.getCause() == null ? failure : failure.getCause();
                status = "Export failed: " + cause.getMessage();
            }
        }));
    }


    private void exportStems() {
        if (document.playlists().isEmpty()) {
            status = "Add arrangement lanes before exporting stems";
            return;
        }
        DawDocument snapshot = document;
        UUID instrumentId = snapshot.sampleLibrary().instruments().isEmpty()
                ? null : snapshot.sampleLibrary().instruments().getFirst().id();
        var midiPatternIds = snapshot.midiPatterns().stream()
                .map(com.danikcely.mrs.core.midi.MidiPattern::id).collect(java.util.stream.Collectors.toSet());
        boolean needsFallback = snapshot.playlists().stream()
                .filter(lane -> lane.instrumentId() == null)
                .flatMap(lane -> lane.clips().stream())
                .anyMatch(clip -> midiPatternIds.contains(clip.sourceId()));
        if (needsFallback && instrumentId == null) {
            status = "MIDI lanes need a sampler instrument before stem export";
            return;
        }
        Path gameDirectory = this.minecraft.gameDirectory.toPath();
        Path projectDirectory = gameDirectory.resolve("mrs").resolve("projects");
        String safeProject = snapshot.project().name().replaceAll("[^a-zA-Z0-9._-]", "_");
        Path destination = gameDirectory.resolve("mrs").resolve("exports")
                .resolve(safeProject + "_stems");
        var client = this.minecraft;
        status = "Exporting arrangement stems...";
        CompletableFuture.supplyAsync(() -> {
            try {
                return DawAudioExporter.exportStems(snapshot, instrumentId, projectDirectory, destination);
            } catch (IOException exception) {
                throw new java.util.concurrent.CompletionException(exception);
            }
        }).whenComplete((files, failure) -> client.execute(() -> {
            if (failure == null) {
                status = "Exported " + files.size() + " WAV stems + manifest to " + destination.getFileName();
            } else {
                Throwable cause = failure.getCause() == null ? failure : failure.getCause();
                status = "Stem export failed: " + cause.getMessage();
            }
        }));
    }

    private void exportMasterMix() {
        if (document.playlists().isEmpty()) {
            status = "Add arrangement lanes before exporting the master mix";
            return;
        }
        DawDocument snapshot = document;
        UUID fallbackInstrumentId = snapshot.sampleLibrary().instruments().isEmpty()
                ? null : snapshot.sampleLibrary().instruments().getFirst().id();
        var midiPatternIds = snapshot.midiPatterns().stream()
                .map(com.danikcely.mrs.core.midi.MidiPattern::id).collect(java.util.stream.Collectors.toSet());
        boolean needsFallback = snapshot.playlists().stream()
                .filter(lane -> lane.instrumentId() == null)
                .flatMap(lane -> lane.clips().stream())
                .anyMatch(clip -> midiPatternIds.contains(clip.sourceId()));
        if (needsFallback && fallbackInstrumentId == null) {
            status = "Unassigned MIDI lanes need a sampler instrument before master export";
            return;
        }
        Path gameDirectory = this.minecraft.gameDirectory.toPath();
        Path projectDirectory = gameDirectory.resolve("mrs").resolve("projects");
        String safeProject = snapshot.project().name().replaceAll("[^a-zA-Z0-9._-]", "_");
        Path destination = gameDirectory.resolve("mrs").resolve("exports")
                .resolve(safeProject + "_master.wav");
        var client = this.minecraft;
        status = "Rendering summed master mix...";
        CompletableFuture.supplyAsync(() -> {
            try {
                return DawAudioExporter.exportMasterMix(snapshot, fallbackInstrumentId,
                        projectDirectory, destination);
            } catch (IOException exception) {
                throw new java.util.concurrent.CompletionException(exception);
            }
        }).whenComplete((file, failure) -> client.execute(() -> {
            if (failure == null) {
                status = "Master mix exported: " + file.getFileName();
            } else {
                Throwable cause = failure.getCause() == null ? failure : failure.getCause();
                status = "Master mix export failed: " + cause.getMessage();
            }
        }));
    }

    private void exportMidi() {
        if (document.playlists().isEmpty()) {
            status = "Add a playlist before exporting MIDI";
            return;
        }
        DawDocument snapshot = document;
        Path destination = this.minecraft.gameDirectory.toPath().resolve("mrs").resolve("exports")
                .resolve(snapshot.project().name().replaceAll("[^a-zA-Z0-9._-]", "_") + "_full_session.mid");
        var patterns = snapshot.midiPatterns().stream()
                .collect(java.util.stream.Collectors.toUnmodifiableMap(MidiPattern::id,
                        java.util.function.Function.identity()));
        var client = this.minecraft;
        status = "Exporting all MIDI tracks...";
        CompletableFuture.runAsync(() -> {
            try {
                MidiFileIO.writePlaylists(destination, snapshot.playlists(), patterns, snapshot.tempoMap(),
                        snapshot.project().timeSignatureNumerator(),
                        snapshot.project().timeSignatureDenominator());
            } catch (IOException | javax.sound.midi.InvalidMidiDataException exception) {
                throw new java.util.concurrent.CompletionException(exception);
            }
        }).whenComplete((ignored, failure) -> client.execute(() -> {
            if (failure == null) {
                status = "MIDI session exported: " + destination.getFileName();
            } else {
                Throwable cause = failure.getCause() == null ? failure : failure.getCause();
                status = "MIDI export failed: " + cause.getMessage();
            }
        }));
    }

    private void loadLatestProject() {
        Path directory = this.minecraft.gameDirectory.toPath().resolve("mrs").resolve("projects");
        try (var files = Files.list(directory)) {
            Path latest = files.filter(path -> path.getFileName().toString().endsWith(".mcrap"))
                    .filter(Files::isRegularFile)
                    .max(Comparator.comparingLong(path -> path.toFile().lastModified()))
                    .orElse(null);
            if (latest == null) {
                status = "No saved .mcrap projects found";
                return;
            }
            resetPlaybackController();
            document = ProjectArchive.load(latest);
            status = "Opened: " + latest.getFileName();
        } catch (IOException exception) {
            status = "Open failed: " + exception.getMessage();
        }
    }

    private void saveProject() {
        String safeName = document.project().name().replaceAll("[^a-zA-Z0-9._-]", "_");
        Path destination = this.minecraft.gameDirectory.toPath()
                .resolve("mrs")
                .resolve("projects")
                .resolve(safeName + ".mcrap");
        try {
            ProjectArchive.save(destination, document);
            status = "Saved: " + destination.getFileName();
        } catch (IOException exception) {
            status = "Save failed: " + exception.getMessage();
        }
    }

    private void toggleMicrophoneRecording() {
        if (microphoneOperationPending) return;
        var client = this.minecraft;
        if (microphoneRecorder != null && microphoneRecorder.isRecording()) {
            MicrophoneRecorder active = microphoneRecorder;
            microphoneOperationPending = true;
            status = "Finalizing microphone WAV...";
            CompletableFuture.supplyAsync(() -> {
                try { return active.stop(); }
                catch (IOException exception) { throw new java.util.concurrent.CompletionException(exception); }
            }).whenComplete((recording, failure) -> client.execute(() -> {
                microphoneOperationPending = false;
                microphoneRecorder = null;
                if (failure == null) {
                    status = "Recorded " + recording.file().getFileName() + " — importing take into Playlist...";
                    Path projectDirectory = client.gameDirectory.toPath().resolve("mrs").resolve("projects");
                    CompletableFuture.supplyAsync(() -> {
                        try {
                            return SampleImporter.importFile(recording.file(), projectDirectory,
                                    "Vocal Take " + System.currentTimeMillis());
                        } catch (IOException exception) {
                            throw new java.util.concurrent.CompletionException(exception);
                        }
                    }).whenComplete((asset, importFailure) -> client.execute(() -> {
                        if (importFailure != null) {
                            Throwable cause = importFailure.getCause() == null ? importFailure : importFailure.getCause();
                            status = "Take recorded, but Playlist import failed: " + cause.getMessage()
                                    + " — original WAV remains in mrs/recordings";
                            return;
                        }
                        try {
                            long durationSecondsFrames = recording.frames();
                            double durationSeconds = durationSecondsFrames / (double) recording.sampleRate();
                            long lengthTicks = ticksForDuration(document, durationSeconds);
                            int takeNumber = (int) document.playlists().stream()
                                    .filter(lane -> lane.name().startsWith("Vocal Take ")).count() + 1;
                            Playlist lane = new Playlist(UUID.randomUUID(), "Vocal Take " + takeNumber,
                                    java.util.List.of());
                            document = document.addSampleAsset(asset).addPlaylist(lane)
                                    .addAudioClip(lane.id(), asset.id(), microphoneStartTick, 0, lengthTicks);
                            status = "Vocal take imported as Playlist lane: " + lane.name();
                        } catch (RuntimeException exception) {
                            status = "Take recorded, but arrangement insertion failed: " + exception.getMessage()
                                    + " — WAV remains in mrs/recordings";
                        }
                    }));
                } else {
                    Throwable cause = failure.getCause() == null ? failure : failure.getCause();
                    status = "Microphone recording failed: " + cause.getMessage();
                }
            }));
            return;
        }

        if (playbackController != null) {
            playbackController.refreshMetrics();
            microphoneStartTick = document.tempoMap().tickAtSeconds(
                    playbackController.metrics().positionFrames() / (double) DawAudioSession.DEFAULT_SAMPLE_RATE);
        } else {
            microphoneStartTick = 0;
        }
        Path directory = client.gameDirectory.toPath().resolve("mrs").resolve("recordings");
        Path destination = directory.resolve("take_" + System.currentTimeMillis() + ".wav");
        MicrophoneRecorder recorder = new MicrophoneRecorder();
        microphoneRecorder = recorder;
        microphoneOperationPending = true;
        status = "Opening microphone...";
        CompletableFuture.runAsync(() -> {
            try { recorder.start(destination, 44100, 1); }
            catch (IOException exception) { throw new java.util.concurrent.CompletionException(exception); }
        }).whenComplete((ignored, failure) -> client.execute(() -> {
            microphoneOperationPending = false;
            if (failure == null) {
                status = "Recording microphone to " + destination.getFileName() + " — press RECORD MIC to stop";
            } else {
                microphoneRecorder = null;
                Throwable cause = failure.getCause() == null ? failure : failure.getCause();
                status = "Microphone unavailable: " + cause.getMessage();
            }
        }));
    }

    private long ticksForDuration(DawDocument source, double seconds) {
        long ticks = source.tempoMap().tickAtSeconds(seconds);
        if (ticks < 1 || ticks > 10_000_000)
            throw new IllegalArgumentException("Recording duration is outside the supported arrangement range.");
        return ticks;
    }

    private void drawTransportMetrics(GuiGraphicsExtractor graphics) {
        if (playbackController == null) return;
        long now = System.currentTimeMillis();
        if (now - lastMetricsPollMillis >= 100) {
            playbackController.refreshMetrics();
            lastMetricsPollMillis = now;
        }
        DawPlaybackController.Metrics metrics = playbackController.metrics();
        String position = formatTime(metrics.positionFrames() / 44100.0);
        String duration = formatTime(metrics.frameCount() / 44100.0);
        graphics.text(this.font, "PLAYHEAD  " + position + " / " + duration,
                18, 157, 0xFFB8BBC5, false);

        int barLeft = 18, barRight = this.width - 18;
        graphics.fill(barLeft, 171, barRight, 175, 0xFF30343E);
        if (metrics.frameCount() > 0) {
            double progress = Math.min(1.0, (double) metrics.positionFrames() / metrics.frameCount());
            int progressRight = barLeft + (int) ((barRight - barLeft) * progress);
            graphics.fill(barLeft, 171, progressRight, 175, 0xFFFF812B);
        }

        var levels = metrics.levels();
        int meterLeft = Math.max(180, this.width - 190);
        int meterRight = this.width - 18;
        graphics.fill(meterLeft, 155, meterRight, 158, 0xFF30343E);
        graphics.fill(meterLeft, 159, meterRight, 162, 0xFF30343E);
        graphics.fill(meterLeft, 164, meterRight, 167, 0xFF30343E);
        graphics.fill(meterLeft, 168, meterRight, 171, 0xFF30343E);
        int available = meterRight - meterLeft;
        int leftPeakWidth = (int) (available * Math.min(1.0, levels.leftPeak()));
        int leftRmsWidth = (int) (available * Math.min(1.0, levels.leftRms()));
        int rightPeakWidth = (int) (available * Math.min(1.0, levels.rightPeak()));
        int rightRmsWidth = (int) (available * Math.min(1.0, levels.rightRms()));
        int meterColor = levels.clipping() ? 0xFFE34D4D : 0xFFFF963F;
        graphics.fill(meterLeft, 155, meterLeft + leftPeakWidth, 158, meterColor);
        graphics.fill(meterLeft, 159, meterLeft + leftRmsWidth, 162, 0xFFB9682B);
        graphics.fill(meterLeft, 164, meterLeft + rightPeakWidth, 167, meterColor);
        graphics.fill(meterLeft, 168, meterLeft + rightRmsWidth, 171, 0xFFB9682B);
        int leftHold = meterLeft + (int) (available * Math.min(1.0, levels.leftPeakHold()));
        int rightHold = meterLeft + (int) (available * Math.min(1.0, levels.rightPeakHold()));
        graphics.fill(leftHold, 154, leftHold + 1, 159, 0xFFFFFFFF);
        graphics.fill(rightHold, 163, rightHold + 1, 168, 0xFFFFFFFF);
    }

    private String formatTime(double seconds) {
        long totalSeconds = Math.max(0, (long) seconds);
        return String.format("%02d:%02d", totalSeconds / 60, totalSeconds % 60);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        graphics.fill(0, 0, this.width, this.height, 0xFF101116);
        graphics.fill(0, 0, this.width, 42, 0xFF1A1C22);
        graphics.fill(0, 41, this.width, 43, 0xFFFF7A18);
        super.extractRenderState(graphics);

        graphics.text(this.font, "MRS  /  MINECRAFT RAP STUDIO", 18, 15, 0xFFFF8A2A, true);
        drawTransportMetrics(graphics);
        graphics.text(this.font, "STUDIO", 18, 88, 0xFFFFFFFF, true);
        graphics.text(this.font, "PROJECT: " + document.project().name(), 18, 108, 0xFFB8BBC5, false);
        graphics.text(this.font, "BPM: " + document.project().bpm() + "     TIME: "
                + document.project().timeSignatureNumerator() + "/" + document.project().timeSignatureDenominator(),
                18, 124, 0xFFB8BBC5, false);

        int panelTop = 182;
        int panelBottom = Math.max(panelTop + 100, this.height - 54);
        int gap = 10;
        int usableWidth = this.width - 36 - gap * 2;
        int panelWidth = Math.max(100, usableWidth / 3);
        drawPanel(graphics, 18, panelTop, panelWidth, panelBottom, "PLAYLIST",
                "Arrangement timeline", "MIDI / Audio clips");
        drawPanel(graphics, 18 + panelWidth + gap, panelTop, panelWidth, panelBottom, "PIANO ROLL",
                "MIDI note editor", "Velocity and note tools");
        drawPanel(graphics, 18 + (panelWidth + gap) * 2, panelTop, panelWidth, panelBottom, "MIXER",
                "Channels and routing", "Effects and automation");

        graphics.text(this.font, status, 18, this.height - 24, 0xFFFFA45C, false);
        graphics.text(this.font, "Desktop audio backend  •  PLAY / PAUSE / STOP",
                18, this.height - 40, 0xFF777B86, false);
    }

    private void drawPanel(GuiGraphicsExtractor graphics, int x, int top, int width, int bottom,
                           String heading, String lineOne, String lineTwo) {
        graphics.fill(x, top, x + width, bottom, 0xFF1A1C23);
        graphics.outline(x, top, width, bottom - top, 0xFF3B3E49);
        graphics.fill(x, top, x + width, top + 3, 0xFFFF7A18);
        graphics.text(this.font, heading, x + 12, top + 16, 0xFFFF9A45, true);
        graphics.text(this.font, lineOne, x + 12, top + 42, 0xFFB8BBC5, false);
        graphics.text(this.font, lineTwo, x + 12, top + 58, 0xFF858A96, false);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == 0 && event.y() >= 170 && event.y() <= 176
                && event.x() >= 18 && event.x() <= this.width - 18 && playbackController != null) {
            DawPlaybackController.Metrics metrics = playbackController.metrics();
            if (metrics.frameCount() > 0) {
                double fraction = (event.x() - 18.0) / (this.width - 36.0);
                long targetFrame = Math.round(metrics.frameCount() * Math.max(0.0, Math.min(1.0, fraction)));
                playbackController.seek(targetFrame);
                status = "Seeking to " + formatTime(targetFrame / 44100.0);
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public void onClose() {
        if (microphoneRecorder != null) {
            MicrophoneRecorder activeRecorder = microphoneRecorder;
            microphoneRecorder = null;
            CompletableFuture.runAsync(activeRecorder::close);
        }
        if (playbackController != null) {
            playbackController.close();
            playbackController = null;
        }
        this.minecraft.gui.setScreen(null);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
