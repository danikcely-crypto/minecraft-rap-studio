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
import net.minecraft.client.input.KeyEvent;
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
    private String status = tr("ui.mrs.studio.status.ready");
    private DawPlaybackController playbackController;
    private long lastMetricsPollMillis;
    private MicrophoneRecorder microphoneRecorder;
    private boolean microphoneOperationPending;
    private Button microphoneButton;
    private long microphoneStartTick;

    private static String tr(String key, Object... args) {
        return Component.translatable(key, args).getString();
    }

    public StudioScreen() {
        super(Component.translatable("ui.mrs.studio.title"));
    }

    @Override
    protected void init() {
        if (playbackController == null) createPlaybackController();
        int margin = 18;
        int gap = 8;
        int columns = 3;
        int buttonWidth = Math.max(72, (this.width - margin * 2 - gap * (columns - 1)) / columns);
        int buttonHeight = 20;
        addStudioButton("NEW PROJECT", 0, 0, buttonWidth, buttonHeight, button -> {
            resetPlaybackController();
            document = DawDocument.empty("Untitled Beat");
            status = tr("ui.mrs.studio.status.new_project");
        });
        addStudioButton("SAVE PROJECT", 1, 0, buttonWidth, buttonHeight, button -> saveProject());
        addStudioButton("PLAY MIX", 2, 0, buttonWidth, buttonHeight, button -> startPlayback());
        addStudioButton("PAUSE", 0, 1, buttonWidth, buttonHeight, button -> {
            if (playbackController != null) playbackController.pause();
        });
        addStudioButton("STOP", 1, 1, buttonWidth, buttonHeight, button -> {
            if (playbackController != null) playbackController.stop();
        });
        addStudioButton("LOOP", 2, 1, buttonWidth, buttonHeight, button -> {
            if (playbackController == null) return;
            DawPlaybackController.Metrics metrics = playbackController.metrics();
            if (metrics.frameCount() <= 0) status = tr("ui.mrs.studio.status.start_before_loop");
            else if (metrics.loopEnabled()) {
                playbackController.clearLoopRegion();
                status = tr("ui.mrs.studio.status.loop_disabled");
            } else {
                playbackController.setLoopRegion(0, metrics.frameCount());
                status = tr("ui.mrs.studio.status.loop_enabled");
            }
        });
        addStudioButton("OPEN LATEST PROJECT", 0, 2, buttonWidth, buttonHeight, button -> loadLatestProject());
        addStudioButton("OPEN PLAYLIST", 1, 2, buttonWidth, buttonHeight, button ->
                this.minecraft.gui.setScreen(new PlaylistScreen(this, document, updated -> document = updated,
                        () -> {
                            if (playbackController == null) return -1L;
                            playbackController.refreshMetrics();
                            long frames = playbackController.metrics().positionFrames();
                            return document.tempoMap().tickAtSeconds(frames / (double) DawAudioSession.DEFAULT_SAMPLE_RATE);
                        })));
        addStudioButton("OPEN PIANO ROLL", 2, 2, buttonWidth, buttonHeight, button ->
                this.minecraft.gui.setScreen(new PianoRollScreen(this, document, updated -> document = updated)));
        addStudioButton("STEP SEQUENCER", 0, 3, buttonWidth, buttonHeight, button ->
                this.minecraft.gui.setScreen(new StepSequencerScreen(this, document, updated -> document = updated)));
        microphoneButton = addStudioButton("RECORD MIC", 1, 3, buttonWidth, buttonHeight, button -> toggleMicrophoneRecording());
        addStudioButton("MIXER", 2, 3, buttonWidth, buttonHeight, button ->
                this.minecraft.gui.setScreen(new MixerScreen(this, document, updated -> document = updated)));
        addStudioButton("SAMPLER", 0, 4, buttonWidth, buttonHeight, button ->
                this.minecraft.gui.setScreen(new SamplerScreen(this, document, updated -> document = updated,
                        this.minecraft.gameDirectory.toPath().resolve("mrs").resolve("projects"))));
        addStudioButton("EXPORT WAV", 1, 4, buttonWidth, buttonHeight, button -> exportWav());
        addStudioButton("EXPORT MIDI", 2, 4, buttonWidth, buttonHeight, button -> exportMidi());
        addStudioButton("EXPORT STEMS", 0, 5, buttonWidth, buttonHeight, button -> exportStems());
        addStudioButton("EXPORT MIX", 1, 5, buttonWidth, buttonHeight, button -> exportMasterMix());
        addRenderableWidget(Button.builder(Component.translatable("ui.mrs.button.close"), button -> onClose())
                .bounds(this.width - 92, this.height - 30, 80, 20).build());
    }

    private Button addStudioButton(String label, int column, int row, int buttonWidth, int buttonHeight,
                                 java.util.function.Consumer<Button> action) {
        int gap = 8;
        int x = 18 + column * (buttonWidth + gap);
        int groupOffset = (row / 2) * 16;
        int y = 52 + row * (buttonHeight + 4) + groupOffset;
        Button control = Button.builder(Component.translatable("ui.mrs.button." + label.toLowerCase(java.util.Locale.ROOT).replace(' ', '_')), action::accept)
                .bounds(x, y, buttonWidth, buttonHeight).build();
        addRenderableWidget(control);
        return control;
    }

    private void createPlaybackController() {
        playbackController = new DawPlaybackController(this.minecraft::execute, state ->
                this.status = tr("ui.mrs.studio.status.audio_state", state.name().toLowerCase(java.util.Locale.ROOT)));
    }

    private void resetPlaybackController() {
        if (playbackController != null) playbackController.close();
        createPlaybackController();
    }

    private void startPlayback() {
        if (document.playlists().isEmpty()) {
            status = tr("ui.mrs.studio.status.need_lanes_playback");
            return;
        }
        DawDocument snapshot = document;
        var midiPatternIds = snapshot.midiPatterns().stream()
                .map(com.danikcely.mrs.core.midi.MidiPattern::id).collect(java.util.stream.Collectors.toSet());
        boolean hasMidiClips = snapshot.playlists().stream().flatMap(lane -> lane.clips().stream())
                .anyMatch(clip -> midiPatternIds.contains(clip.sourceId()));
        if (hasMidiClips && snapshot.sampleLibrary().instruments().isEmpty()) {
            status = tr("ui.mrs.studio.status.midi_needs_instrument");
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
            status = tr("ui.mrs.studio.status.need_playlist_export");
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
            status = tr("ui.mrs.studio.status.lane_needs_instrument");
            return;
        }
        Path gameDirectory = this.minecraft.gameDirectory.toPath();
        Path projectDirectory = gameDirectory.resolve("mrs").resolve("projects");
        String safeProject = snapshot.project().name().replaceAll("[^a-zA-Z0-9._-]", "_");
        String safePlaylist = playlist.name().replaceAll("[^a-zA-Z0-9._-]", "_");
        Path destination = gameDirectory.resolve("mrs").resolve("exports")
                .resolve(safeProject + "_" + safePlaylist + ".wav");
        var client = this.minecraft;
        status = tr("ui.mrs.studio.status.exporting_wav");
        CompletableFuture.supplyAsync(() -> {
            try {
                return DawAudioExporter.exportPlaylist(snapshot, playlist.id(), instrumentId,
                        projectDirectory, destination);
            } catch (IOException exception) {
                throw new java.util.concurrent.CompletionException(exception);
            }
        }).whenComplete((file, failure) -> client.execute(() -> {
            if (failure == null) {
                status = tr("ui.mrs.studio.status.wav_exported", file.getFileName());
            } else {
                Throwable cause = failure.getCause() == null ? failure : failure.getCause();
                status = tr("ui.mrs.studio.status.export_failed", cause.getMessage());
            }
        }));
    }


    private void exportStems() {
        if (document.playlists().isEmpty()) {
            status = tr("ui.mrs.studio.status.need_lanes_stems");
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
            status = tr("ui.mrs.studio.status.midi_needs_instrument_stems");
            return;
        }
        Path gameDirectory = this.minecraft.gameDirectory.toPath();
        Path projectDirectory = gameDirectory.resolve("mrs").resolve("projects");
        String safeProject = snapshot.project().name().replaceAll("[^a-zA-Z0-9._-]", "_");
        Path destination = gameDirectory.resolve("mrs").resolve("exports")
                .resolve(safeProject + "_stems");
        var client = this.minecraft;
        status = tr("ui.mrs.studio.status.exporting_stems");
        CompletableFuture.supplyAsync(() -> {
            try {
                return DawAudioExporter.exportStems(snapshot, instrumentId, projectDirectory, destination);
            } catch (IOException exception) {
                throw new java.util.concurrent.CompletionException(exception);
            }
        }).whenComplete((files, failure) -> client.execute(() -> {
            if (failure == null) {
                status = tr("ui.mrs.studio.status.stems_exported", files.size(), destination.getFileName());
            } else {
                Throwable cause = failure.getCause() == null ? failure : failure.getCause();
                status = tr("ui.mrs.studio.status.stems_failed", cause.getMessage());
            }
        }));
    }

    private void exportMasterMix() {
        if (document.playlists().isEmpty()) {
            status = tr("ui.mrs.studio.status.need_lanes_master");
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
            status = tr("ui.mrs.studio.status.midi_needs_instrument_master");
            return;
        }
        Path gameDirectory = this.minecraft.gameDirectory.toPath();
        Path projectDirectory = gameDirectory.resolve("mrs").resolve("projects");
        String safeProject = snapshot.project().name().replaceAll("[^a-zA-Z0-9._-]", "_");
        Path destination = gameDirectory.resolve("mrs").resolve("exports")
                .resolve(safeProject + "_master.wav");
        var client = this.minecraft;
        status = tr("ui.mrs.studio.status.rendering_master");
        CompletableFuture.supplyAsync(() -> {
            try {
                return DawAudioExporter.exportMasterMix(snapshot, fallbackInstrumentId,
                        projectDirectory, destination);
            } catch (IOException exception) {
                throw new java.util.concurrent.CompletionException(exception);
            }
        }).whenComplete((file, failure) -> client.execute(() -> {
            if (failure == null) {
                status = tr("ui.mrs.studio.status.master_exported", file.getFileName());
            } else {
                Throwable cause = failure.getCause() == null ? failure : failure.getCause();
                status = tr("ui.mrs.studio.status.master_failed", cause.getMessage());
            }
        }));
    }

    private void exportMidi() {
        if (document.playlists().isEmpty()) {
            status = tr("ui.mrs.studio.status.need_playlist_midi");
            return;
        }
        DawDocument snapshot = document;
        Path destination = this.minecraft.gameDirectory.toPath().resolve("mrs").resolve("exports")
                .resolve(snapshot.project().name().replaceAll("[^a-zA-Z0-9._-]", "_") + "_full_session.mid");
        var patterns = snapshot.midiPatterns().stream()
                .collect(java.util.stream.Collectors.toUnmodifiableMap(MidiPattern::id,
                        java.util.function.Function.identity()));
        var client = this.minecraft;
        status = tr("ui.mrs.studio.status.exporting_midi");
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
                status = tr("ui.mrs.studio.status.midi_exported", destination.getFileName());
            } else {
                Throwable cause = failure.getCause() == null ? failure : failure.getCause();
                status = tr("ui.mrs.studio.status.midi_failed", cause.getMessage());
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
                status = tr("ui.mrs.studio.status.no_projects");
                return;
            }
            resetPlaybackController();
            document = ProjectArchive.load(latest);
            status = tr("ui.mrs.studio.status.project_opened", latest.getFileName());
        } catch (IOException exception) {
            status = tr("ui.mrs.studio.status.open_failed", exception.getMessage());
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
            status = tr("ui.mrs.studio.status.project_saved", destination.getFileName());
        } catch (IOException exception) {
            status = tr("ui.mrs.studio.status.save_failed", exception.getMessage());
        }
    }

    private void toggleMicrophoneRecording() {
        if (microphoneOperationPending) return;
        var client = this.minecraft;
        if (microphoneRecorder != null && microphoneRecorder.isRecording()) {
            MicrophoneRecorder active = microphoneRecorder;
            int takeNumber = nextVocalTakeNumber();
            microphoneOperationPending = true;
            if (microphoneButton != null) microphoneButton.setMessage(Component.translatable("ui.mrs.button.finalizing"));
            status = tr("ui.mrs.studio.status.finalizing_mic");
            CompletableFuture.supplyAsync(() -> {
                try { return active.stop(); }
                catch (IOException exception) { throw new java.util.concurrent.CompletionException(exception); }
            }).whenComplete((recording, failure) -> client.execute(() -> {
                microphoneRecorder = null;
                if (failure == null) {
                    if (microphoneButton != null) microphoneButton.setMessage(Component.translatable("ui.mrs.button.importing_take"));
                    status = tr("ui.mrs.studio.status.importing_take", recording.file().getFileName());
                    Path projectDirectory = client.gameDirectory.toPath().resolve("mrs").resolve("projects");
                    CompletableFuture.supplyAsync(() -> {
                        try {
                            return SampleImporter.importFile(recording.file(), projectDirectory,
                                    "Vocal Take " + takeNumber);
                        } catch (IOException exception) {
                            throw new java.util.concurrent.CompletionException(exception);
                        }
                    }).whenComplete((asset, importFailure) -> client.execute(() -> {
                        if (importFailure != null) {
                            microphoneOperationPending = false;
                            if (microphoneButton != null) microphoneButton.setMessage(Component.translatable("ui.mrs.button.record_mic"));
                            Throwable cause = importFailure.getCause() == null ? importFailure : importFailure.getCause();
                            status = tr("ui.mrs.studio.status.take_import_failed", cause.getMessage());
                            return;
                        }
                        try {
                            long durationSecondsFrames = recording.frames();
                            double durationSeconds = durationSecondsFrames / (double) recording.sampleRate();
                            long lengthTicks = ticksForDuration(document, durationSeconds);
                            Playlist lane = new Playlist(UUID.randomUUID(), "Vocal Take " + takeNumber,
                                    java.util.List.of());
                            document = document.addSampleAsset(asset).addPlaylist(lane)
                                    .addAudioClip(lane.id(), asset.id(), microphoneStartTick, 0, lengthTicks);
                            status = tr("ui.mrs.studio.status.take_imported", lane.name());
                        } catch (RuntimeException exception) {
                            status = tr("ui.mrs.studio.status.take_insert_failed", exception.getMessage());
                        } finally {
                            microphoneOperationPending = false;
                            if (microphoneButton != null) microphoneButton.setMessage(Component.translatable("ui.mrs.button.record_mic"));
                        }
                    }));
                } else {
                    microphoneOperationPending = false;
                    if (microphoneButton != null) microphoneButton.setMessage(Component.translatable("ui.mrs.button.record_mic"));
                    Throwable cause = failure.getCause() == null ? failure : failure.getCause();
                    status = tr("ui.mrs.studio.status.mic_failed", cause.getMessage());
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
        status = tr("ui.mrs.studio.status.opening_mic");
        CompletableFuture.runAsync(() -> {
            try { recorder.start(destination, 44100, 1); }
            catch (IOException exception) { throw new java.util.concurrent.CompletionException(exception); }
        }).whenComplete((ignored, failure) -> client.execute(() -> {
            microphoneOperationPending = false;
            if (failure == null) {
                if (microphoneButton != null) microphoneButton.setMessage(Component.translatable("ui.mrs.button.stop_recording"));
                status = tr("ui.mrs.studio.status.recording_mic", destination.getFileName());
            } else {
                microphoneRecorder = null;
                if (microphoneButton != null) microphoneButton.setMessage(Component.translatable("ui.mrs.button.record_mic"));
                Throwable cause = failure.getCause() == null ? failure : failure.getCause();
                status = tr("ui.mrs.studio.status.mic_unavailable", cause.getMessage());
            }
        }));
    }

    private int nextVocalTakeNumber() {
        return document.playlists().stream()
                .map(Playlist::name)
                .filter(name -> name.startsWith("Vocal Take "))
                .map(name -> name.substring("Vocal Take ".length()))
                .mapToInt(suffix -> {
                    try { return Integer.parseInt(suffix); }
                    catch (NumberFormatException ignored) { return 0; }
                })
                .max()
                .orElse(0) + 1;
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
        graphics.text(this.font, Component.translatable("ui.mrs.studio.playhead", position, duration),
                18, 230, 0xFFB8BBC5, false);

        int barLeft = 18, barRight = this.width - 18;
        graphics.fill(barLeft, 244, barRight, 248, 0xFF30343E);
        if (metrics.frameCount() > 0) {
            double progress = Math.min(1.0, (double) metrics.positionFrames() / metrics.frameCount());
            int progressRight = barLeft + (int) ((barRight - barLeft) * progress);
            graphics.fill(barLeft, 244, progressRight, 248, 0xFFFF812B);
        }

        var levels = metrics.levels();
        int meterLeft = Math.max(180, this.width - 190);
        int meterRight = this.width - 18;
        graphics.fill(meterLeft, 228, meterRight, 231, 0xFF30343E);
        graphics.fill(meterLeft, 232, meterRight, 235, 0xFF30343E);
        graphics.fill(meterLeft, 237, meterRight, 240, 0xFF30343E);
        graphics.fill(meterLeft, 241, meterRight, 244, 0xFF30343E);
        int available = meterRight - meterLeft;
        int leftPeakWidth = (int) (available * Math.min(1.0, levels.leftPeak()));
        int leftRmsWidth = (int) (available * Math.min(1.0, levels.leftRms()));
        int rightPeakWidth = (int) (available * Math.min(1.0, levels.rightPeak()));
        int rightRmsWidth = (int) (available * Math.min(1.0, levels.rightRms()));
        int meterColor = levels.clipping() ? 0xFFE34D4D : 0xFFFF963F;
        graphics.fill(meterLeft, 228, meterLeft + leftPeakWidth, 231, meterColor);
        graphics.fill(meterLeft, 232, meterLeft + leftRmsWidth, 235, 0xFFB9682B);
        graphics.fill(meterLeft, 237, meterLeft + rightPeakWidth, 240, meterColor);
        graphics.fill(meterLeft, 241, meterLeft + rightRmsWidth, 244, 0xFFB9682B);
        int leftHold = meterLeft + (int) (available * Math.min(1.0, levels.leftPeakHold()));
        int rightHold = meterLeft + (int) (available * Math.min(1.0, levels.rightPeakHold()));
        graphics.fill(leftHold, 227, leftHold + 1, 232, 0xFFFFFFFF);
        graphics.fill(rightHold, 236, rightHold + 1, 241, 0xFFFFFFFF);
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

        graphics.text(this.font, "MRS", 18, 15, 0xFFFF8A2A, true);
        graphics.text(this.font, Component.translatable("ui.mrs.studio.workspace"), 49, 15, 0xFFE0E2E8, true);
        graphics.text(this.font, document.project().name(), Math.max(220, this.width - 300), 15,
                0xFFB8BBC5, false);
        graphics.text(this.font, document.project().bpm() + " BPM  •  "
                + document.project().timeSignatureNumerator() + "/" + document.project().timeSignatureDenominator(),
                Math.max(220, this.width - 300), 28, 0xFF858A96, false);

        drawWorkspaceGroup(graphics, 18, 44, this.width - 36, 56, tr("ui.mrs.studio.group.project_transport"));
        drawWorkspaceGroup(graphics, 18, 108, this.width - 36, 56, tr("ui.mrs.studio.group.arrangement_editors"));
        drawWorkspaceGroup(graphics, 18, 172, this.width - 36, 56, tr("ui.mrs.studio.group.instruments_export"));
        drawTransportMetrics(graphics);

        int panelTop = 258;
        int panelBottom = Math.max(panelTop + 100, this.height - 54);
        int gap = 10;
        int usableWidth = this.width - 36 - gap * 2;
        int panelWidth = Math.max(100, usableWidth / 3);
        drawPanel(graphics, 18, panelTop, panelWidth, panelBottom, tr("ui.mrs.studio.panel.playlist"),
                tr("ui.mrs.studio.panel.playlist.line1"), tr("ui.mrs.studio.panel.playlist.line2"));
        drawPanel(graphics, 18 + panelWidth + gap, panelTop, panelWidth, panelBottom, tr("ui.mrs.studio.panel.piano"),
                tr("ui.mrs.studio.panel.piano.line1"), tr("ui.mrs.studio.panel.piano.line2"));
        drawPanel(graphics, 18 + (panelWidth + gap) * 2, panelTop, panelWidth, panelBottom, tr("ui.mrs.studio.panel.mixer"),
                tr("ui.mrs.studio.panel.mixer.line1"), tr("ui.mrs.studio.panel.mixer.line2"));

        graphics.text(this.font, status, 18, this.height - 24, 0xFFFFA45C, false);
        graphics.text(this.font, Component.translatable("ui.mrs.studio.shortcuts"),
                Math.max(18, this.width - 360), this.height - 40, 0xFF777B86, false);
        graphics.text(this.font, Component.translatable("ui.mrs.studio.audio_backend"),
                18, this.height - 40, 0xFF777B86, false);
    }

    private void drawWorkspaceGroup(GuiGraphicsExtractor graphics, int x, int top, int width, int height,
                                    String heading) {
        graphics.fill(x, top, x + width, top + height, 0xFF17191F);
        graphics.outline(x, top, width, height, 0xFF343843);
        graphics.fill(x, top, x + 3, top + height, 0xFFFF7A18);
        graphics.text(this.font, heading, x + 9, top + 3, 0xFF9A9EAA, true);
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
        if (event.button() == 0 && event.y() >= 244 && event.y() <= 252
                && event.x() >= 18 && event.x() <= this.width - 18 && playbackController != null) {
            DawPlaybackController.Metrics metrics = playbackController.metrics();
            if (metrics.frameCount() > 0) {
                double fraction = (event.x() - 18.0) / (this.width - 36.0);
                long targetFrame = Math.round(metrics.frameCount() * Math.max(0.0, Math.min(1.0, fraction)));
                playbackController.seek(targetFrame);
                status = tr("ui.mrs.studio.status.seeking", formatTime(targetFrame / 44100.0));
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        int modifiers = event.modifiers();
        boolean control = (modifiers & 2) != 0;

        if (key == 32 && !control) {
            if (playbackController != null && playbackController.state() == DawPlaybackController.State.PLAYING) {
                playbackController.pause();
                status = tr("ui.mrs.studio.status.paused");
            } else {
                startPlayback();
            }
            return true;
        }
        if (control && (key == 83 || key == 79)) {
            if (key == 83) saveProject();
            else loadLatestProject();
            return true;
        }
        if (control && key >= 49 && key <= 52) {
            switch (key) {
                case 49 -> this.minecraft.gui.setScreen(new PlaylistScreen(this, document,
                        updated -> document = updated, () -> {
                            if (playbackController == null) return -1L;
                            playbackController.refreshMetrics();
                            long frames = playbackController.metrics().positionFrames();
                            return document.tempoMap().tickAtSeconds(frames / (double) DawAudioSession.DEFAULT_SAMPLE_RATE);
                        }));
                case 50 -> this.minecraft.gui.setScreen(new PianoRollScreen(this, document, updated -> document = updated));
                case 51 -> this.minecraft.gui.setScreen(new MixerScreen(this, document, updated -> document = updated));
                case 52 -> this.minecraft.gui.setScreen(new StepSequencerScreen(this, document, updated -> document = updated));
                default -> { return super.keyPressed(event); }
            }
            return true;
        }
        return super.keyPressed(event);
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
