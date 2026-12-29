package com.danikcely.mrs.client;

import com.danikcely.mrs.core.history.CommandHistory;
import com.danikcely.mrs.core.history.DawDocumentEditCommand;
import com.danikcely.mrs.core.history.DawDocumentState;
import com.danikcely.mrs.core.midi.MidiPattern;
import com.danikcely.mrs.core.sampler.SampleAsset;
import com.danikcely.mrs.core.sampler.AudioPeakNormalizer;
import com.danikcely.mrs.core.sampler.SamplePcmLoader;
import com.danikcely.mrs.core.sampler.SampleImporter;
import com.danikcely.mrs.core.sampler.SampleWaveformAnalyzer;
import com.danikcely.mrs.core.playlist.Playlist;
import com.danikcely.mrs.core.playlist.PlaylistClip;
import com.danikcely.mrs.core.playlist.VocalComping;
import com.danikcely.mrs.core.project.DawDocument;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.UUID;
import java.awt.FileDialog;
import java.awt.Frame;
import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/** Multi-track arrangement editor for MIDI patterns and imported audio clips. */
public final class PlaylistScreen extends Screen {
    private static final int HEADER = 126;
    private static final int LABEL_WIDTH = 160;
    private static final int LANE_HEIGHT = 58;
    private long snapTicks = 120;

    private final DawDocumentState state;
    private UUID playlistId;
    private final UUID sourcePatternId;
    private final Screen parent;
    private final Consumer<DawDocument> onClose;
    private final CommandHistory history = new CommandHistory();
    private UUID activeClip;
    private final Set<UUID> selectedClips = new LinkedHashSet<>();
    private List<PlaylistClip> clipClipboard = List.of();
    private long viewStartTick;
    private long editCursorTick;
    private long transportPlayheadTick = -1;
    private final LongSupplier transportTickSupplier;
    private double pixelsPerTick = 0.035;
    private long dragOriginTick;
    private long originalStart;
    private Playlist dragPreview;
    private DragMode dragMode = DragMode.MOVE;
    private final Map<UUID, float[]> audioWaveforms = new HashMap<>();
    private EditBox renameField;
    private boolean renameDialogOpen;
    private final List<VocalComping.Region> compRegions = new java.util.ArrayList<>();
    private long compRangeStartTick = -1;
    private long compRangeEndTick = -1;
    private boolean marqueeSelecting;
    private double marqueeStartX;
    private double marqueeStartY;
    private double marqueeCurrentX;
    private double marqueeCurrentY;

    private enum DragMode { MOVE, TRIM_LEFT, TRIM_RIGHT }
    private String status = Component.translatable("ui.mrs.playlist.status.hint").getString();

    public PlaylistScreen(Screen parent, DawDocument initial, Consumer<DawDocument> onClose) {
        this(parent, initial, onClose, () -> -1L);
    }

    public PlaylistScreen(Screen parent, DawDocument initial, Consumer<DawDocument> onClose,
                          LongSupplier transportTickSupplier) {
        super(Component.translatable("ui.mrs.playlist.title"));
        this.transportTickSupplier = transportTickSupplier == null ? () -> -1L : transportTickSupplier;
        DawDocument document = initial;
        if (document.midiPatterns().isEmpty()) {
            document = document.addMidiPattern(new MidiPattern(UUID.randomUUID(), "Pattern 1", 30_720, List.of()));
        }
        if (document.playlists().isEmpty()) {
            document = document.addPlaylist(new Playlist(UUID.randomUUID(), "Arrangement", List.of()));
        }
        this.state = new DawDocumentState(document);
        this.playlistId = document.playlists().getFirst().id();
        this.sourcePatternId = document.midiPatterns().getFirst().id();
        this.parent = parent;
        this.onClose = onClose;
    }

    @Override
    protected void init() {
        addRenderableWidget(Button.builder(Component.translatable("ui.mrs.playlist.fit"), button -> fitArrangement())
                .bounds(width - 486, 8, 58, 24).build());
        addRenderableWidget(Button.builder(Component.translatable("ui.mrs.playlist.rename"), button -> openRenameDialog())
                .bounds(width - 422, 8, 92, 24).build());
        addRenderableWidget(Button.builder(Component.translatable("ui.mrs.playlist.add_track"), button -> addTrack())
                .bounds(width - 326, 8, 92, 24).build());
        addRenderableWidget(Button.builder(Component.translatable("ui.mrs.playlist.import_audio"), button -> importAudio())
                .bounds(width - 230, 8, 126, 24).build());
        loadExistingWaveforms();
    }

    private void openRenameDialog() {
        if (renameDialogOpen) return;
        renameDialogOpen = true;
        renameField = new EditBox(font, width / 2 - 110, height / 2 - 12, 220, 20, Component.translatable("ui.mrs.playlist.track_name"));
        renameField.setMaxLength(48);
        renameField.setValue(state.get().playlist(playlistId).name());
        addRenderableWidget(renameField);
        setInitialFocus(renameField);
        addRenderableWidget(Button.builder(Component.translatable("ui.mrs.button.save_project"), button -> commitRename()).bounds(width / 2 - 110, height / 2 + 14, 104, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("ui.mrs.button.cancel"), button -> closeRenameDialog()).bounds(width / 2 + 2, height / 2 + 14, 108, 20).build());
        status = Component.translatable("ui.mrs.playlist.status.enter_lane_name").getString();
    }

    private void commitRename() {
        if (!renameDialogOpen || renameField == null) return;
        String replacement = renameField.getValue().trim();
        if (replacement.isEmpty()) { status = Component.translatable("ui.mrs.playlist.status.empty_lane_name").getString(); return; }
        history.execute(DawDocumentEditCommand.renamePlaylist(state, playlistId, replacement));
        closeRenameDialog();
        status = Component.translatable("ui.mrs.playlist.status.renamed", replacement).getString();
    }

    private void closeRenameDialog() {
        renameDialogOpen = false;
        renameField = null;
        rebuildWidgets();
        setInitialFocus(null);
    }

    private void addTrack() {
        DawDocument before = state.get();
        Playlist lane = new Playlist(UUID.randomUUID(), "Track " + (before.playlists().size() + 1), List.of());
        DawDocument after = before.addPlaylist(lane);
        history.execute(new DawDocumentEditCommand("Add Playlist track", state, before, after));
        playlistId = lane.id();
        activeClip = null;
        status = Component.translatable("ui.mrs.playlist.status.added_lane", lane.name()).getString();
    }

    private Playlist playlist() {
        return dragPreview != null ? dragPreview : state.get().playlist(playlistId);
    }

    private void loadExistingWaveforms() {
        Path projectDirectory = minecraft.gameDirectory.toPath().resolve("mrs").resolve("projects");
        var usedAssets = state.get().playlists().stream().flatMap(lane -> lane.clips().stream())
                .map(PlaylistClip::sourceId).collect(java.util.stream.Collectors.toSet());
        for (SampleAsset asset : state.get().sampleLibrary().assets()) {
            if (!usedAssets.contains(asset.id()) || audioWaveforms.containsKey(asset.id())) continue;
            Path file = projectDirectory.resolve(asset.relativePath()).normalize();
            CompletableFuture.supplyAsync(() -> {
                try { return SampleWaveformAnalyzer.analyze(file, 256).peaks(); }
                catch (IOException exception) { return null; }
            }).thenAccept(peaks -> minecraft.execute(() -> {
                if (peaks != null) audioWaveforms.put(asset.id(), peaks);
            }));
        }
    }

    private void importAudio() {
        try {
            FileDialog dialog = new FileDialog((Frame) null, "Import audio clip into Playlist", FileDialog.LOAD);
            dialog.setFilenameFilter((directory, name) -> {
                String lower = name.toLowerCase(java.util.Locale.ROOT);
                return lower.endsWith(".wav") || lower.endsWith(".wave") || lower.endsWith(".flac")
                        || lower.endsWith(".mp3") || lower.endsWith(".ogg") || lower.endsWith(".aiff")
                        || lower.endsWith(".aif") || lower.endsWith(".m4a") || lower.endsWith(".aac")
                        || lower.endsWith(".opus") || lower.endsWith(".wma");
            });
            dialog.setVisible(true);
            String filename = dialog.getFile();
            if (filename == null) return;
            File directory = dialog.getDirectory() == null ? new File(".") : new File(dialog.getDirectory());
            Path source = new File(directory, filename).toPath();
            Path projectDirectory = minecraft.gameDirectory.toPath().resolve("mrs").resolve("projects");
            SampleAsset asset = SampleImporter.importFile(source, projectDirectory,
                    source.getFileName().toString().replaceFirst("\\.[^.]+$", ""));
            DawDocument before = state.get();
            DawDocument after = before.addSampleAsset(asset);
            long lengthTicks = ticksForDuration(after, asset.durationSeconds());
            after = after.addAudioClip(playlistId, asset.id(), snap(viewStartTick), 0, lengthTicks);
            history.execute(new DawDocumentEditCommand("Import audio clip", state, before, after));
            activeClip = state.get().playlist(playlistId).clips().stream()
                    .filter(clip -> clip.sourceId().equals(asset.id())).reduce((a, b) -> b).orElseThrow().id();
            status = Component.translatable("ui.mrs.playlist.status.importing_audio", asset.name()).getString();
            Path imported = projectDirectory.resolve(asset.relativePath()).normalize();
            CompletableFuture.supplyAsync(() -> {
                try { return SampleWaveformAnalyzer.analyze(imported, 256).peaks(); }
                catch (IOException exception) { throw new java.util.concurrent.CompletionException(exception); }
            }).whenComplete((peaks, failure) -> minecraft.execute(() -> {
                if (failure == null) {
                    audioWaveforms.put(asset.id(), peaks);
                    status = Component.translatable("ui.mrs.playlist.status.audio_ready", asset.name()).getString();
                } else {
                    status = Component.translatable("ui.mrs.playlist.status.waveform_unavailable", failure.getCause().getMessage()).getString();
                }
            }));
        } catch (IOException | RuntimeException exception) {
            status = Component.translatable("ui.mrs.playlist.status.audio_import_failed", exception.getMessage()).getString();
        }
    }

    private void normalizeSelectedAudioClip() {
        if (activeClip == null) { status = Component.translatable("ui.mrs.playlist.status.select_audio_clip").getString(); return; }
        Playlist lane = state.get().playlist(playlistId);
        PlaylistClip selected = lane.clips().stream().filter(clip -> clip.id().equals(activeClip))
                .findFirst().orElse(null);
        if (selected == null) { status = Component.translatable("ui.mrs.playlist.status.clip_missing").getString(); return; }
        SampleAsset asset = state.get().sampleLibrary().assets().stream()
                .filter(item -> item.id().equals(selected.sourceId())).findFirst().orElse(null);
        if (asset == null) { status = Component.translatable("ui.mrs.playlist.status.normalize_audio_only").getString(); return; }
        UUID laneId = playlistId;
        UUID clipId = selected.id();
        Path projectDirectory = minecraft.gameDirectory.toPath().resolve("mrs").resolve("projects");
        Path file = projectDirectory.resolve(asset.relativePath()).normalize();
        status = Component.translatable("ui.mrs.playlist.status.normalizing").getString();
        CompletableFuture.supplyAsync(() -> {
            try {
                var pcm = SamplePcmLoader.load(file);
                long start = Math.round(state.get().tempoMap().secondsBetween(0, selected.sourceOffsetTicks()) * pcm.sampleRate());
                long end = Math.round(state.get().tempoMap().secondsBetween(0,
                        selected.sourceOffsetTicks() + selected.lengthTicks()) * pcm.sampleRate());
                int firstFrame = (int) Math.max(0, Math.min(pcm.frameCount(), start));
                int endFrame = (int) Math.max(firstFrame, Math.min(pcm.frameCount(), end));
                return AudioPeakNormalizer.gainForTarget(pcm.samples(), pcm.channels(),
                        firstFrame, endFrame, -1.0);
            } catch (IOException exception) {
                throw new java.util.concurrent.CompletionException(exception);
            }
        }).whenComplete((normalizationGain, failure) -> minecraft.execute(() -> {
            if (failure != null) {
                status = Component.translatable("ui.mrs.playlist.status.normalize_failed", failure.getCause().getMessage()).getString();
                return;
            }
            Playlist currentLane = state.get().playlist(laneId);
            PlaylistClip currentClip = currentLane.clips().stream()
                    .filter(clip -> clip.id().equals(clipId)).findFirst().orElse(null);
            if (currentClip == null) { status = Component.translatable("ui.mrs.playlist.status.clip_changed").getString(); return; }
            double requested = normalizationGain;
            double applied = Math.max(0.0, Math.min(4.0, requested));
            DawDocument before = state.get();
            history.execute(DawDocumentEditCommand.setPlaylistClipGain(state, laneId, clipId, applied));
            status = Component.translatable(normalizationGain == 1.0 ? "ui.mrs.playlist.status.normalize_noop"
                    : requested > 4.0 ? "ui.mrs.playlist.status.normalize_done_limited"
                    : "ui.mrs.playlist.status.normalize_done").getString();
        }));
    }

    private long ticksForDuration(DawDocument document, double seconds) {
        long ticks = document.tempoMap().tickAtSeconds(seconds);
        if (ticks < 1 || ticks > 10_000_000)
            throw new IllegalArgumentException("Audio duration is outside the supported arrangement range.");
        return ticks;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        super.extractRenderState(g);
        long liveTick = transportTickSupplier.getAsLong();
        if (liveTick >= 0) transportPlayheadTick = liveTick;
        g.fill(0, 0, width, height, 0xFF101116);
        g.fill(0, 0, width, 38, 0xFF20232B);
        g.fill(0, 37, width, 39, 0xFFFF7A18);
        g.text(font, "MRS", 14, 13, 0xFFFF963F, true);
        g.text(font, Component.translatable("ui.mrs.playlist.title"), 54, 13, 0xFFE6E8ED, true);
        g.text(font, playlist().name() + "   •   " + state.get().project().bpm() + " BPM"
                + "   •   SNAP " + snapTicks + "   •   " + String.format("%.3f", pixelsPerTick) + " px/tick",
                16, 52, 0xFFE0E2E8, true);
        String selectedClipInfo = "No clip selected";
        if (activeClip != null) {
            PlaylistClip selected = state.get().playlists().stream().flatMap(lane -> lane.clips().stream())
                    .filter(clip -> clip.id().equals(activeClip)).findFirst().orElse(null);
            if (selected != null) selectedClipInfo = "CLIP  •  " + clipDisplayName(selected)
                    + "  •  " + (selected.lengthTicks() / 960.0) + " beats"
                    + (selected.muted() ? "  •  MUTED" : "");
        }
        g.text(font, Component.translatable("ui.mrs.playlist.help.edit"),
                16, 72, 0xFF9DA5B3, false);
        g.text(font, Component.translatable("ui.mrs.playlist.help.shortcuts"),
                16, 88, 0xFF9DA5B3, false);
        g.text(font, selectedClipInfo + "    •    " + status, 16, 105, 0xFFFFB66C, false);

        int bottom = height - 34;
        if (renameDialogOpen) {
            g.fill(width / 2 - 132, height / 2 - 42, width / 2 + 132, height / 2 + 48, 0xFF252832);
            g.fill(width / 2 - 132, height / 2 - 42, width / 2 + 132, height / 2 - 40, 0xFFFF7A18);
            g.text(font, Component.translatable("ui.mrs.playlist.rename_title"), width / 2 - 116, height / 2 - 31, 0xFFFFA45C, true);
        }
        g.fill(0, HEADER - 18, LABEL_WIDTH, bottom, 0xFF20232B);
        g.fill(LABEL_WIDTH, HEADER - 18, width - 18, bottom, 0xFF171920);
        g.fill(0, HEADER - 18, width - 18, HEADER - 17, 0xFF3B404A);
        List<Playlist> lanes = state.get().playlists();
        for (int lane = 0; lane < 8; lane++) {
            int y = HEADER + lane * LANE_HEIGHT;
            if (y + LANE_HEIGHT > bottom) break;
            Playlist laneData = lane < lanes.size() ? lanes.get(lane) : null;
            boolean selectedLane = laneData != null && laneData.id().equals(playlistId);
            int laneColor = selectedLane ? 0xFF34303A : (lane % 2 == 0 ? 0xFF242730 : 0xFF20232B);
            g.fill(0, y, LABEL_WIDTH - 2, y + LANE_HEIGHT - 1, laneColor);
            g.fill(0, y, 4, y + LANE_HEIGHT - 1, selectedLane ? 0xFFFF963F : 0xFF454A56);
            if (laneData == null) {
                g.text(font, Component.translatable("ui.mrs.playlist.add_track"), 14, y + 22, 0xFFFFA45C, true);
            } else {
                g.text(font, String.format("%02d", lane + 1), 12, y + 8, 0xFF777F8D, false);
                g.text(font, laneData.name(), 38, y + 8, selectedLane ? 0xFFFFB36B : 0xFFE0E2E8, true);
                String kind = laneData.clips().isEmpty() ? "EMPTY" : laneData.clips().stream()
                        .anyMatch(clip -> state.get().sampleLibrary().assets().stream()
                                .anyMatch(asset -> asset.id().equals(clip.sourceId()))) ? "AUDIO" : "MIDI";
                double laneGain = laneData.clips().isEmpty() ? 1.0
                        : laneData.clips().stream().mapToDouble(PlaylistClip::gain).average().orElse(1.0);
                String laneState = kind + "  •  " + laneData.clips().size() + " CLIPS"
                        + "  •  GAIN " + Math.round(laneGain * 100) + "%"
                        + (laneData.allMuted() ? "  •  MUTED" : "");
                g.text(font, laneState, 38, y + 28, 0xFF929AA8, false);
            }
            g.fill(LABEL_WIDTH, y + LANE_HEIGHT - 1, width - 18, y + LANE_HEIGHT, 0xFF343843);
        }

        long visibleTicks = Math.max(1, (long)((width - 18 - LABEL_WIDTH) / pixelsPerTick));
        long firstBar = viewStartTick / 3840;
        long lastBar = (viewStartTick + visibleTicks) / 3840 + 1;
        for (long bar = firstBar; bar <= lastBar; bar++) {
            long tick = bar * 3840;
            int x = LABEL_WIDTH + (int)Math.round((tick - viewStartTick) * pixelsPerTick);
            if (x < LABEL_WIDTH || x > width - 18) continue;
            g.fill(x, HEADER - 18, x + 2, bottom, 0xFF454A56);
            g.text(font, String.format("%02d", bar + 1), x + 5, HEADER - 14, 0xFFB4BAC5, true);
        }

        int right = width - 18;
        // Beat grid: bar lines are drawn above; these quieter lines make clip placement
        // readable at a glance without turning the arrangement into visual noise.
        long beatStep = pixelsPerTick >= 0.055 ? 480 : 960;
        long firstGridTick = Math.max(0, (viewStartTick / beatStep) * beatStep);
        for (long gridTick = firstGridTick; gridTick <= viewStartTick + visibleTicks; gridTick += beatStep) {
            if (gridTick % 3840 == 0) continue;
            int gridX = LABEL_WIDTH + (int) Math.round((gridTick - viewStartTick) * pixelsPerTick);
            if (gridX < LABEL_WIDTH || gridX > right) continue;
            int gridColor = gridTick % 960 == 0 ? 0xFF30343E : 0xFF252932;
            g.fill(gridX, HEADER, gridX + 1, bottom, gridColor);
        }
        int cursorX = LABEL_WIDTH + (int) Math.round((editCursorTick - viewStartTick) * pixelsPerTick);
        if (cursorX >= LABEL_WIDTH && cursorX <= right) {
            g.fill(cursorX - 1, HEADER, cursorX + 1, bottom, 0xFFFFE08A);
            g.fill(cursorX - 3, HEADER - 2, cursorX + 4, HEADER + 5, 0xFFFFE08A);
        }


        if (compRangeStartTick >= 0) {
            int markerX = LABEL_WIDTH + (int) Math.round((compRangeStartTick - viewStartTick) * pixelsPerTick);
            if (markerX >= LABEL_WIDTH && markerX <= right) g.fill(markerX - 1, HEADER, markerX + 1, bottom, 0xFF61D6A8);
        }
        if (compRangeEndTick >= 0) {
            int markerX = LABEL_WIDTH + (int) Math.round((compRangeEndTick - viewStartTick) * pixelsPerTick);
            if (markerX >= LABEL_WIDTH && markerX <= right) g.fill(markerX - 1, HEADER, markerX + 1, bottom, 0xFFFFC56B);
        }

        if (transportPlayheadTick >= 0) {
            int playheadX = LABEL_WIDTH + (int) Math.round((transportPlayheadTick - viewStartTick) * pixelsPerTick);
            if (playheadX >= LABEL_WIDTH && playheadX <= right) {
                g.fill(playheadX - 1, HEADER, playheadX + 1, bottom, 0xFF56C8FF);
                g.fill(playheadX - 3, HEADER - 2, playheadX + 4, HEADER + 5, 0xFF56C8FF);
            }
        }

        if (marqueeSelecting) {
            int x1 = (int) Math.min(marqueeStartX, marqueeCurrentX);
            int y1 = (int) Math.min(marqueeStartY, marqueeCurrentY);
            int x2 = (int) Math.max(marqueeStartX, marqueeCurrentX);
            int y2 = (int) Math.max(marqueeStartY, marqueeCurrentY);
            g.fill(x1, y1, x2, y2, 0x443FA9F5);
            g.fill(x1, y1, x2, y1 + 1, 0xFF63B8FF);
            g.fill(x1, y2 - 1, x2, y2, 0xFF63B8FF);
            g.fill(x1, y1, x1 + 1, y2, 0xFF63B8FF);
            g.fill(x2 - 1, y1, x2, y2, 0xFF63B8FF);
        }

        for (int laneIndex = 0; laneIndex < Math.min(8, lanes.size()); laneIndex++) {
          Playlist laneData = lanes.get(laneIndex);
          for (PlaylistClip clip : (laneData.id().equals(playlistId) && dragPreview != null
                  ? dragPreview : laneData).clips()) {
            int x = LABEL_WIDTH + (int)Math.round((clip.startTick() - viewStartTick) * pixelsPerTick);
            int x2 = LABEL_WIDTH + (int)Math.round((clip.endTick() - viewStartTick) * pixelsPerTick);
            if (x2 < LABEL_WIDTH || x > right) continue;
            int left = Math.max(LABEL_WIDTH + 1, x);
            int r = Math.max(left + 5, Math.min(right - 1, x2));
            int y = HEADER + laneIndex * LANE_HEIGHT + 6;
            boolean queuedForComp = compRegions.stream().anyMatch(region -> region.takePlaylistId().equals(laneData.id()) && region.sourceClipId().equals(clip.id()));
            int[] lanePalette = {0xFFB85D22, 0xFF347F9E, 0xFF7C65A8, 0xFF39866F,
                    0xFF9A7040, 0xFF9A526E, 0xFF647D42, 0xFF68738F};
            boolean selectedClip = selectedClips.contains(clip.id()) || clip.id().equals(activeClip);
            int color = queuedForComp ? 0xFF397E69 : selectedClip ? 0xFFB87532
                    : clip.muted() ? 0xFF454A55 : lanePalette[laneIndex % lanePalette.length];
            g.fill(left, y, r, y + 46, color);
            g.fill(left, y, r, y + 3, selectedClip ? 0xFFFFD18B : 0xFF8F9AAA);
            if (selectedClip) {
                g.fill(left, y, r, y + 1, 0xFFFFD18B);
                g.fill(left, y + 45, r, y + 46, 0xFFFFD18B);
                g.fill(left, y, left + 1, y + 46, 0xFFFFD18B);
                g.fill(r - 1, y, r, y + 46, 0xFFFFD18B);
            }
            g.text(font, clipDisplayName(clip), left + 7, y + 6, 0xFFFFFFFF, true);
            boolean audioClip = state.get().sampleLibrary().assets().stream()
                    .anyMatch(asset -> asset.id().equals(clip.sourceId()));
            float[] peaks = audioClip ? audioWaveforms.get(clip.sourceId()) : null;
            if (clip.fadeInTicks() > 0) {
                int fadeWidth = Math.min(r - left - 2, Math.max(1, (int) Math.round(clip.fadeInTicks() * pixelsPerTick)));
                for (int step = 0; step < 6; step++) {
                    int x1 = left + 1 + fadeWidth * step / 6;
                    int fadeSegmentRight = left + 1 + fadeWidth * (step + 1) / 6;
                    int height = 3 + step * 4;
                    g.fill(x1, y + 28 - height / 2, Math.max(x1 + 1, fadeSegmentRight), y + 28 + height / 2, 0xFFFFE0C8);
                }
            }
            if (clip.fadeOutTicks() > 0) {
                int fadeWidth = Math.min(r - left - 2, Math.max(1, (int) Math.round(clip.fadeOutTicks() * pixelsPerTick)));
                for (int step = 0; step < 6; step++) {
                    int x1 = r - 1 - fadeWidth + fadeWidth * step / 6;
                    int fadeSegmentRight = r - 1 - fadeWidth + fadeWidth * (step + 1) / 6;
                    int height = 23 - step * 4;
                    g.fill(x1, y + 28 - height / 2, Math.max(x1 + 1, fadeSegmentRight), y + 28 + height / 2, 0xFFFFE0C8);
                }
            }
            if (audioClip && peaks != null) {
                int availableWidth = Math.max(1, r - left - 8);
                for (int px = 0; px < availableWidth; px++) {
                    int bucket = Math.min(peaks.length - 1, px * peaks.length / availableWidth);
                    int amplitude = Math.max(1, Math.round(peaks[bucket] * 13));
                    int center = y + 27;
                    g.fill(left + 4 + px, center - amplitude, left + 5 + px, center + amplitude,
                            0xFFFFD6B0);
                }
            } else {
                g.text(font, (audioClip ? "AUDIO" : "MIDI") + "  •  " + (clip.lengthTicks() / 960) + " beats",
                        left + 7, y + 24, 0xFFFFFFFF, true);
            }
          }
        }
        g.text(font, status, 12, height - 18, 0xFFB8BBC5, false);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double x = event.x();
        double y = event.y();
        if (y < HEADER || y >= height - 34 || x >= width - 18)
            return super.mouseClicked(event, doubleClick);
        int laneIndex = Math.max(0, (int) ((y - HEADER) / LANE_HEIGHT));
        List<Playlist> lanes = state.get().playlists();
        if (laneIndex >= 8) return true;
        if (laneIndex >= lanes.size()) {
            if (event.button() == 0) addTrack();
            return true;
        }
        if (x < LABEL_WIDTH) {
            if (event.button() == 0) {
                playlistId = lanes.get(laneIndex).id();
                activeClip = null;
                selectedClips.clear();
                dragPreview = null;
                status = Component.translatable("ui.mrs.playlist.status.selected_lane", playlist().name()).getString();
            }
            return true;
        }
        playlistId = lanes.get(laneIndex).id();
        long tick = snap(viewStartTick + Math.max(0, Math.round((x - LABEL_WIDTH) / pixelsPerTick)));
        PlaylistClip hit = clipAt(x, y);
        if (event.button() == 1) {
            if (hit != null) {
                history.execute(DawDocumentEditCommand.removePlaylistClip(state, playlistId, hit.id()));
                activeClip = null;
                status = Component.translatable("ui.mrs.playlist.status.clip_deleted").getString();
            }
            return true;
        }
        if (event.button() != 0) return super.mouseClicked(event, doubleClick);

        if (hit == null) {
            if ((event.modifiers() & 1) != 0) {
                marqueeSelecting = true;
                marqueeStartX = marqueeCurrentX = x;
                marqueeStartY = marqueeCurrentY = y;
                selectedClips.clear();
                activeClip = null;
                status = "Drag to select clips in this lane";
                return true;
            }
            long length = Math.min(3840, state.get().midiPattern(sourcePatternId).lengthTicks());
            if (length <= 0) return true;
            DawDocument before = state.get();
            DawDocument after = before.addMidiClip(playlistId, sourcePatternId, tick, 0, length);
            history.execute(new DawDocumentEditCommand("Add Playlist clip", state, before, after));
            activeClip = state.get().playlist(playlistId).clips().stream()
                    .filter(clip -> clip.startTick() == tick).reduce((a, b) -> b).orElseThrow().id();
            status = Component.translatable("ui.mrs.playlist.status.midi_added").getString();
        } else {
            if ((event.modifiers() & 1) != 0) {
                if (!selectedClips.add(hit.id())) selectedClips.remove(hit.id());
                activeClip = selectedClips.isEmpty() ? null : hit.id();
                status = "Selected " + selectedClips.size() + " clip(s) — Ctrl+←/→ move, Ctrl+B mute, Ctrl+Delete remove";
                return true;
            }
            if (!selectedClips.contains(hit.id())) {
                selectedClips.clear();
                selectedClips.add(hit.id());
            }
            activeClip = hit.id();
            originalStart = hit.startTick();
            dragOriginTick = tick;
            int clipLeft = LABEL_WIDTH + (int) Math.round((hit.startTick() - viewStartTick) * pixelsPerTick);
            int clipRight = LABEL_WIDTH + (int) Math.round((hit.endTick() - viewStartTick) * pixelsPerTick);
            dragMode = event.x() <= clipLeft + 6 ? DragMode.TRIM_LEFT
                    : event.x() >= clipRight - 6 ? DragMode.TRIM_RIGHT : DragMode.MOVE;
            status = switch (dragMode) {
                case TRIM_LEFT -> Component.translatable("ui.mrs.playlist.status.drag_trim_start").getString();
                case TRIM_RIGHT -> Component.translatable("ui.mrs.playlist.status.drag_trim_end").getString();
                case MOVE -> Component.translatable("ui.mrs.playlist.status.drag_move").getString();
            };
        }
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (marqueeSelecting && event.button() == 0) {
            marqueeCurrentX = Math.max(LABEL_WIDTH, Math.min(width - 18, event.x()));
            marqueeCurrentY = Math.max(HEADER, Math.min(height - 34, event.y()));
            return true;
        }
        if (activeClip == null || event.button() != 0) return super.mouseDragged(event, dragX, dragY);
        PlaylistClip clip = playlist().clips().stream().filter(c -> c.id().equals(activeClip)).findFirst().orElse(null);
        if (clip == null) return true;
        long tick = snap(viewStartTick + Math.max(0, Math.round((event.x() - LABEL_WIDTH) / pixelsPerTick)));
        long delta = tick - dragOriginTick;
        Playlist original = state.get().playlist(playlistId);
        try {
            if (dragMode == DragMode.MOVE && selectedClips.size() > 1) {
                Playlist moved = original;
                for (PlaylistClip selected : original.clips()) {
                    if (selectedClips.contains(selected.id())) moved = moved.nudge(selected.id(), delta);
                }
                dragPreview = moved;
            } else dragPreview = switch (dragMode) {
                case MOVE -> original.move(activeClip, Math.max(0, originalStart + delta));
                case TRIM_LEFT -> delta > 0
                        ? original.trimLeft(activeClip, Math.min(delta,
                            original.clips().stream().filter(c -> c.id().equals(activeClip))
                                    .findFirst().orElseThrow().lengthTicks() - 1))
                        : original;
                case TRIM_RIGHT -> delta < 0
                        ? original.trimRight(activeClip, Math.min(-delta,
                            original.clips().stream().filter(c -> c.id().equals(activeClip))
                                    .findFirst().orElseThrow().lengthTicks() - 1))
                        : original;
            };
        } catch (IllegalArgumentException exception) {
            dragPreview = original;
        }
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (event.button() == 0 && marqueeSelecting) {
            marqueeSelecting = false;
            double left = Math.min(marqueeStartX, marqueeCurrentX);
            double right = Math.max(marqueeStartX, marqueeCurrentX);
            double top = Math.min(marqueeStartY, marqueeCurrentY);
            double bottom = Math.max(marqueeStartY, marqueeCurrentY);
            if (right - left < 4 && bottom - top < 4) return true;
            Playlist lane = state.get().playlist(playlistId);
            for (PlaylistClip clip : lane.clips()) {
                int clipLeft = LABEL_WIDTH + (int) Math.round((clip.startTick() - viewStartTick) * pixelsPerTick);
                int clipRight = LABEL_WIDTH + (int) Math.round((clip.endTick() - viewStartTick) * pixelsPerTick);
                int laneIndex = state.get().playlists().indexOf(lane);
                int clipTop = HEADER + laneIndex * LANE_HEIGHT + 6;
                int clipBottom = clipTop + 46;
                if (clipRight > left && clipLeft < right && clipBottom > top && clipTop < bottom)
                    selectedClips.add(clip.id());
            }
            activeClip = selectedClips.stream().findFirst().orElse(null);
            status = "Marquee selected " + selectedClips.size() + " clip(s)";
            return true;
        }
        if (event.button() == 0 && dragPreview != null) {
            DawDocument before = state.get();
            if (!before.playlist(playlistId).equals(dragPreview)) {
                DawDocument after = before.replacePlaylist(dragPreview);
                history.execute(new DawDocumentEditCommand("Move Playlist clip", state, before, after));
            }
            dragPreview = null;
            status = switch (dragMode) {
                case MOVE -> Component.translatable("ui.mrs.playlist.status.clip_moved").getString();
                case TRIM_LEFT -> Component.translatable("ui.mrs.playlist.status.clip_start_trimmed").getString();
                case TRIM_RIGHT -> Component.translatable("ui.mrs.playlist.status.clip_end_trimmed").getString();
            };
            dragMode = DragMode.MOVE;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (horizontalAmount != 0) {
            long shift = Math.max(1, Math.round(960 / pixelsPerTick)) * (horizontalAmount > 0 ? -1 : 1);
            viewStartTick = Math.max(0, viewStartTick + shift);
            return true;
        }
        long anchor = viewStartTick + Math.max(0, Math.round((mouseX - LABEL_WIDTH) / pixelsPerTick));
        pixelsPerTick = Math.max(0.012, Math.min(0.12, pixelsPerTick * (verticalAmount > 0 ? 1.2 : 0.833333)));
        viewStartTick = Math.max(0, anchor - Math.round((mouseX - LABEL_WIDTH) / pixelsPerTick));
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (renameDialogOpen) {
            if (event.key() == 256) { closeRenameDialog(); return true; }
            if (event.key() == 257) { commitRename(); return true; }
            return super.keyPressed(event);
        }
        int key = event.key();
        int modifiers = event.modifiers();
        if ((modifiers & 3) == 3 && key == 68) {
            DawDocument before = state.get();
            Playlist sourceLane = before.playlist(playlistId);
            String baseName = sourceLane.name() + " Copy";
            String duplicateName = baseName;
            int suffix = 2;
            Set<String> existingNames = before.playlists().stream().map(Playlist::name)
                    .collect(java.util.stream.Collectors.toSet());
            while (existingNames.contains(duplicateName)) duplicateName = baseName + " " + suffix++;
            Playlist duplicate = sourceLane.duplicateAs(UUID.randomUUID(), duplicateName);
            DawDocument after = before.addPlaylist(duplicate);
            history.execute(new DawDocumentEditCommand("Duplicate Playlist lane", state, before, after));
            playlistId = duplicate.id();
            selectedClips.clear();
            activeClip = null;
            status = "Duplicated lane: " + duplicateName;
            return true;
        }
        if ((modifiers & 6) == 6 && key == 68 && !selectedClips.isEmpty()) {
            DawDocument before = state.get();
            Playlist sourceLane = before.playlist(playlistId);
            String baseName = sourceLane.name() + " Selection";
            String duplicateName = baseName;
            int suffix = 2;
            Set<String> existingNames = before.playlists().stream().map(Playlist::name)
                    .collect(java.util.stream.Collectors.toSet());
            while (existingNames.contains(duplicateName)) duplicateName = baseName + " " + suffix++;
            try {
                Playlist duplicate = sourceLane.duplicateSelectionAs(UUID.randomUUID(), duplicateName,
                        Set.copyOf(selectedClips));
                DawDocument after = before.addPlaylist(duplicate);
                history.execute(new DawDocumentEditCommand("Duplicate selected clips to Playlist lane", state, before, after));
                playlistId = duplicate.id();
                selectedClips.clear();
                selectedClips.addAll(duplicate.clips().stream().map(PlaylistClip::id).toList());
                activeClip = selectedClips.stream().findFirst().orElse(null);
                status = "Created lane from " + selectedClips.size() + " selected clip(s): " + duplicateName;
            } catch (IllegalArgumentException exception) {
                status = "Selection lane duplication rejected: " + exception.getMessage();
            }
            return true;
        }
        if ((modifiers & 6) == 6 && (key == 265 || key == 264)) {
            DawDocument before = state.get();
            int delta = key == 265 ? -1 : 1;
            DawDocument after = before.movePlaylist(playlistId, delta);
            if (!before.equals(after)) {
                history.execute(new DawDocumentEditCommand("Reorder Playlist lane", state, before, after));
                status = delta < 0 ? "Moved lane up" : "Moved lane down";
            } else {
                status = "Lane is already at that boundary";
            }
            return true;
        }
        if ((modifiers & 6) == 6 && key == 259) {
            DawDocument before = state.get();
            if (before.playlists().size() <= 1) {
                status = "Keep at least one Playlist lane";
                return true;
            }
            DawDocument after = before.removePlaylist(playlistId);
            history.execute(new DawDocumentEditCommand("Remove Playlist lane", state, before, after));
            int nextIndex = Math.min(before.playlists().size() - 2,
                    before.playlists().indexOf(before.playlist(playlistId)));
            playlistId = after.playlists().get(Math.max(0, nextIndex)).id();
            selectedClips.clear();
            activeClip = null;
            dragPreview = null;
            status = "Removed Playlist lane; source assets and patterns were kept";
            return true;
        }
        if ((modifiers & 6) == 6 && (key == 266 || key == 267)) {
            DawDocument before = state.get();
            Playlist lane = before.playlist(playlistId);
            double multiplier = key == 266 ? 1.1 : 1.0 / 1.1;
            Playlist updatedLane = lane.adjustAllGain(multiplier);
            if (!lane.equals(updatedLane)) {
                DawDocument after = before.replacePlaylist(updatedLane);
                history.execute(new DawDocumentEditCommand("Adjust Playlist lane gain", state, before, after));
            }
            status = (key == 266 ? "Raised" : "Lowered") + " gain for lane: " + lane.name();
            return true;
        }
        if ((modifiers & 6) == 6 && key == 77) {
            DawDocument before = state.get();
            Playlist lane = before.playlist(playlistId);
            boolean mute = !lane.allMuted();
            Playlist updatedLane = lane.setAllMuted(mute);
            if (!lane.equals(updatedLane)) {
                DawDocument after = before.replacePlaylist(updatedLane);
                history.execute(new DawDocumentEditCommand(mute ? "Mute Playlist lane" : "Unmute Playlist lane",
                        state, before, after));
            }
            selectedClips.clear();
            activeClip = null;
            status = (mute ? "Muted lane: " : "Unmuted lane: ") + lane.name();
            return true;
        }
        if ((modifiers & 7) == 7 && !selectedClips.isEmpty() && (key == 263 || key == 262)) {
            Playlist beforeLane = state.get().playlist(playlistId);
            Set<UUID> targetIds = Set.copyOf(selectedClips);
            try {
                Playlist afterLane = key == 263
                        ? beforeLane.trimLeft(targetIds, snapTicks)
                        : beforeLane.trimRight(targetIds, snapTicks);
                if (!beforeLane.equals(afterLane)) {
                    DawDocument before = state.get();
                    DawDocument after = before.replacePlaylist(afterLane);
                    history.execute(new DawDocumentEditCommand("Trim selected Playlist clip edges", state, before, after));
                }
                status = (key == 263 ? "Trimmed left edges of " : "Trimmed right edges of ")
                        + targetIds.size() + " selected clip(s) by " + snapTicks + " ticks";
            } catch (IllegalArgumentException | ArithmeticException exception) {
                status = "Group trim rejected: " + exception.getMessage();
            }
            return true;
        }
        if ((modifiers & 6) == 6 && !selectedClips.isEmpty() && (key == 263 || key == 262)) {
            Playlist beforeLane = state.get().playlist(playlistId);
            Set<UUID> targetIds = beforeLane.clips().stream().filter(clip -> selectedClips.contains(clip.id()))
                    .map(PlaylistClip::id).collect(java.util.stream.Collectors.toSet());
            long delta = key == 263 ? -snapTicks : snapTicks;
            try {
                Playlist afterLane = beforeLane.slipSources(targetIds, delta);
                if (!beforeLane.equals(afterLane)) {
                    DawDocument before = state.get();
                    DawDocument after = before.replacePlaylist(afterLane);
                    history.execute(new DawDocumentEditCommand("Slip selected Playlist sources", state, before, after));
                }
                status = "Slipped source windows for " + targetIds.size() + " selected clip(s) by " + delta + " ticks";
            } catch (IllegalArgumentException | ArithmeticException exception) {
                status = "Group source slip rejected: " + exception.getMessage();
            }
            return true;
        }
        if ((modifiers & 2) != 0 && key == 75 && !selectedClips.isEmpty()) {
            Playlist beforeLane = state.get().playlist(playlistId);
            Set<UUID> originals = Set.copyOf(selectedClips);
            try {
                Playlist afterLane = beforeLane.splitSelectedAt(originals, editCursorTick);
                Set<UUID> resultingIds = afterLane.clips().stream().map(PlaylistClip::id)
                        .filter(id -> !beforeLane.clips().stream().anyMatch(clip -> clip.id().equals(id)))
                        .collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new));
                DawDocument before = state.get();
                DawDocument after = before.replacePlaylist(afterLane);
                history.execute(new DawDocumentEditCommand("Split selected Playlist clips", state, before, after));
                selectedClips.clear();
                selectedClips.addAll(resultingIds);
                activeClip = resultingIds.stream().findFirst().orElse(null);
                status = "Split selected clips at cursor: " + resultingIds.size() + " new clip(s)";
            } catch (IllegalArgumentException | ArithmeticException exception) {
                status = "Group split rejected: " + exception.getMessage();
            }
            return true;
        }
        if ((modifiers & 3) == 3 && key == 75) {
            Playlist beforeLane = state.get().playlist(playlistId);
            try {
                Playlist afterLane = beforeLane.splitAllAt(editCursorTick);
                Set<UUID> newIds = afterLane.clips().stream().map(PlaylistClip::id)
                        .filter(id -> beforeLane.clips().stream().noneMatch(clip -> clip.id().equals(id)))
                        .collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new));
                DawDocument before = state.get();
                DawDocument after = before.replacePlaylist(afterLane);
                history.execute(new DawDocumentEditCommand("Split Playlist lane at cursor", state, before, after));
                selectedClips.clear();
                selectedClips.addAll(newIds);
                activeClip = newIds.stream().findFirst().orElse(null);
                status = "Split lane at cursor into " + newIds.size() + " new clips";
            } catch (IllegalArgumentException | ArithmeticException exception) {
                status = "Lane split rejected: " + exception.getMessage();
            }
            return true;
        }
        if ((modifiers & 7) == 7 && key == 52 && !selectedClips.isEmpty()) {
            DawDocument before = state.get();
            Playlist lane = before.playlist(playlistId);
            Playlist updated = lane.setSelectedLength(Set.copyOf(selectedClips), Math.multiplyExact(snapTicks, 4));
            if (!lane.equals(updated)) history.execute(new DawDocumentEditCommand("Set selected clips to four grid units", state, before, before.replacePlaylist(updated)));
            status = Component.translatable("ui.mrs.playlist.status.group_length", 4).getString();
            return true;
        }
        if ((modifiers & 7) == 7 && key == 56 && !selectedClips.isEmpty()) {
            DawDocument before = state.get();
            Playlist lane = before.playlist(playlistId);
            Playlist updated = lane.setSelectedLength(Set.copyOf(selectedClips), Math.multiplyExact(snapTicks, 8));
            if (!lane.equals(updated)) history.execute(new DawDocumentEditCommand("Set selected clips to eight grid units", state, before, before.replacePlaylist(updated)));
            status = Component.translatable("ui.mrs.playlist.status.group_length", 8).getString();
            return true;
        }
        if ((modifiers & 7) == 7 && key == 70 && !selectedClips.isEmpty()) {
            DawDocument before = state.get();
            Playlist lane = before.playlist(playlistId);
            Playlist updated = lane.scaleSelectedFades(Set.copyOf(selectedClips), 1.25);
            if (!lane.equals(updated)) history.execute(new DawDocumentEditCommand("Expand selected clip fades", state, before, before.replacePlaylist(updated)));
            status = Component.translatable("ui.mrs.playlist.status.fades_expanded").getString();
            return true;
        }
        if ((modifiers & 7) == 7 && key == 88 && !selectedClips.isEmpty()) {
            DawDocument before = state.get();
            Playlist lane = before.playlist(playlistId);
            Playlist updated = lane.scaleSelectedFades(Set.copyOf(selectedClips), 0.8);
            if (!lane.equals(updated)) history.execute(new DawDocumentEditCommand("Tighten selected clip fades", state, before, before.replacePlaylist(updated)));
            status = Component.translatable("ui.mrs.playlist.status.fades_tightened").getString();
            return true;
        }
        if ((modifiers & 7) == 7 && selectedClips.size() > 0
                && (key == 49 || key == 50 || key == 51)) {
            double gain = key == 49 ? 0.5 : key == 50 ? 1.0 : 1.5;
            DawDocument before = state.get();
            Playlist lane = before.playlist(playlistId);
            Playlist updated = lane.setSelectedGain(Set.copyOf(selectedClips), gain);
            if (!lane.equals(updated)) history.execute(new DawDocumentEditCommand("Set selected clip gain", state, before, before.replacePlaylist(updated)));
            status = Component.translatable("ui.mrs.playlist.status.group_gain", (int) (gain * 100)).getString();
            return true;
        }
        if ((modifiers & 7) == 7 && key == 73 && !selectedClips.isEmpty()) {
            DawDocument before = state.get();
            Playlist lane = before.playlist(playlistId);
            Playlist updated = lane.setSelectedFadeIn(Set.copyOf(selectedClips), snapTicks);
            if (!lane.equals(updated)) history.execute(new DawDocumentEditCommand("Set selected clip fade-in", state, before, before.replacePlaylist(updated)));
            status = Component.translatable("ui.mrs.playlist.status.group_fade_in").getString();
            return true;
        }
        if ((modifiers & 7) == 7 && key == 76 && !selectedClips.isEmpty()) {
            DawDocument before = state.get();
            Playlist lane = before.playlist(playlistId);
            Playlist updated = lane.setSelectedFadeOut(Set.copyOf(selectedClips), snapTicks);
            if (!lane.equals(updated)) history.execute(new DawDocumentEditCommand("Set selected clip fade-out", state, before, before.replacePlaylist(updated)));
            status = Component.translatable("ui.mrs.playlist.status.group_fade_out").getString();
            return true;
        }
        if ((modifiers & 7) == 7 && key == 259 && !selectedClips.isEmpty()) {
            DawDocument before = state.get();
            Playlist lane = before.playlist(playlistId);
            Playlist updated = lane.clearSelectedFades(Set.copyOf(selectedClips));
            if (!lane.equals(updated)) history.execute(new DawDocumentEditCommand("Clear selected clip fades", state, before, before.replacePlaylist(updated)));
            status = Component.translatable("ui.mrs.playlist.status.group_fades_cleared").getString();
            return true;
        }
        if ((modifiers & 7) == 7 && (key == 77 || key == 85) && !selectedClips.isEmpty()) {
            boolean muted = key == 77;
            DawDocument before = state.get();
            Playlist lane = before.playlist(playlistId);
            Playlist updated = lane.setSelectedMuted(Set.copyOf(selectedClips), muted);
            if (!lane.equals(updated)) history.execute(new DawDocumentEditCommand(muted ? "Mute selected clips" : "Unmute selected clips", state, before, before.replacePlaylist(updated)));
            status = Component.translatable(muted ? "ui.mrs.playlist.status.group_muted" : "ui.mrs.playlist.status.group_unmuted").getString();
            return true;
        }
        if ((modifiers & 6) == 6 && key == 86 && !selectedClips.isEmpty()) {
            DawDocument before = state.get();
            Playlist lane = before.playlist(playlistId);
            try {
                Playlist updated = lane.moveSelectionToTick(Set.copyOf(selectedClips), editCursorTick);
                if (!lane.equals(updated)) history.execute(new DawDocumentEditCommand("Move selected clips to edit cursor", state, before, before.replacePlaylist(updated)));
                status = Component.translatable("ui.mrs.playlist.status.moved_to_cursor").getString();
            } catch (IllegalArgumentException | ArithmeticException exception) {
                status = "Move to cursor rejected: " + exception.getMessage();
            }
            return true;
        }
        if ((modifiers & 7) == 7 && key == 80 && selectedClips.size() > 1) {
            DawDocument before = state.get();
            Playlist lane = before.playlist(playlistId);
            try {
                Playlist updated = lane.packLeft(Set.copyOf(selectedClips));
                if (!lane.equals(updated)) history.execute(new DawDocumentEditCommand("Pack selected clips left", state, before, before.replacePlaylist(updated)));
                status = Component.translatable("ui.mrs.playlist.status.packed_left").getString();
            } catch (IllegalArgumentException | ArithmeticException exception) {
                status = "Pack left rejected: " + exception.getMessage();
            }
            return true;
        }
        if ((modifiers & 7) == 7 && key == 79 && selectedClips.size() > 1) {
            DawDocument before = state.get();
            Playlist lane = before.playlist(playlistId);
            try {
                Playlist updated = lane.packRight(Set.copyOf(selectedClips));
                if (!lane.equals(updated)) history.execute(new DawDocumentEditCommand("Pack selected clips right", state, before, before.replacePlaylist(updated)));
                status = Component.translatable("ui.mrs.playlist.status.packed_right").getString();
            } catch (IllegalArgumentException | ArithmeticException exception) {
                status = "Pack right rejected: " + exception.getMessage();
            }
            return true;
        }
        if ((modifiers & 7) == 7 && key == 82 && selectedClips.size() > 1) {
            DawDocument before = state.get();
            Playlist lane = before.playlist(playlistId);
            try {
                Playlist updated = lane.reverseOrder(Set.copyOf(selectedClips));
                if (!lane.equals(updated)) history.execute(new DawDocumentEditCommand("Reverse selected clip arrangement order", state, before, before.replacePlaylist(updated)));
                status = Component.translatable("ui.mrs.playlist.status.reversed").getString();
            } catch (IllegalArgumentException | ArithmeticException exception) {
                status = "Reverse order rejected: " + exception.getMessage();
            }
            return true;
        }
        if ((modifiers & 3) == 3 && key == 77 && !selectedClips.isEmpty()) {
            DawDocument before = state.get();
            Playlist lane = before.playlist(playlistId);
            try {
                Playlist updated = lane.toggleMuted(Set.copyOf(selectedClips));
                if (!lane.equals(updated)) history.execute(new DawDocumentEditCommand("Toggle selected clip mute", state, before, before.replacePlaylist(updated)));
                status = Component.translatable("ui.mrs.playlist.status.toggled_mute").getString();
            } catch (IllegalArgumentException exception) {
                status = "Clip mute rejected: " + exception.getMessage();
            }
            return true;
        }
        if ((modifiers & 7) == 7 && key == 78 && !selectedClips.isEmpty()) {
            DawDocument before = state.get();
            Playlist lane = before.playlist(playlistId);
            try {
                Playlist updated = lane.normalizeSelectedGain(Set.copyOf(selectedClips), 1.0);
                if (!lane.equals(updated)) history.execute(new DawDocumentEditCommand("Normalize selected clip gain", state, before, before.replacePlaylist(updated)));
                status = Component.translatable("ui.mrs.playlist.status.normalized_gain").getString();
            } catch (IllegalArgumentException exception) {
                status = "Gain normalization rejected: " + exception.getMessage();
            }
            return true;
        }
        if ((modifiers & 7) == 7 && key == 72 && selectedClips.size() > 1) {
            DawDocument before = state.get();
            Playlist lane = before.playlist(playlistId);
            try {
                Playlist updated = lane.distributeEvenly(Set.copyOf(selectedClips));
                if (!lane.equals(updated)) {
                    DawDocument after = before.replacePlaylist(updated);
                    history.execute(new DawDocumentEditCommand("Distribute selected Playlist clips", state, before, after));
                }
                status = Component.translatable("ui.mrs.playlist.status.distributed").getString();
            } catch (IllegalArgumentException | ArithmeticException exception) {
                status = "Clip distribution rejected: " + exception.getMessage();
            }
            return true;
        }
        if ((modifiers & 7) == 7 && key == 67 && selectedClips.size() > 1) {
            DawDocument before = state.get();
            Playlist lane = before.playlist(playlistId);
            try {
                Playlist updated = lane.alignCenters(Set.copyOf(selectedClips));
                if (!lane.equals(updated)) {
                    DawDocument after = before.replacePlaylist(updated);
                    history.execute(new DawDocumentEditCommand("Align selected Playlist clip centers", state, before, after));
                }
                status = Component.translatable("ui.mrs.playlist.status.aligned_centers").getString();
            } catch (IllegalArgumentException | ArithmeticException exception) {
                status = "Center alignment rejected: " + exception.getMessage();
            }
            return true;
        }
        if ((modifiers & 6) == 6 && key == 269 && !selectedClips.isEmpty()) {
            Playlist beforeLane = state.get().playlist(playlistId);
            try {
                Playlist afterLane = beforeLane.alignEnds(Set.copyOf(selectedClips));
                if (afterLane != beforeLane) {
                    DawDocument before = state.get();
                    DawDocument after = before.replacePlaylist(afterLane);
                    history.execute(new DawDocumentEditCommand("Align selected Playlist clip ends", state, before, after));
                }
                status = Component.translatable("ui.mrs.playlist.status.aligned_ends").getString();
            } catch (IllegalArgumentException | ArithmeticException exception) {
                status = "Align clip ends rejected: " + exception.getMessage();
            }
            return true;
        }
        if ((modifiers & 6) == 6 && key == 268 && !selectedClips.isEmpty()) {
            Playlist beforeLane = state.get().playlist(playlistId);
            try {
                Playlist afterLane = beforeLane.alignStarts(Set.copyOf(selectedClips));
                if (afterLane != beforeLane) {
                    DawDocument before = state.get();
                    DawDocument after = before.replacePlaylist(afterLane);
                    history.execute(new DawDocumentEditCommand("Align selected Playlist clips", state, before, after));
                }
                status = Component.translatable("ui.mrs.playlist.status.aligned_starts").getString();
            } catch (IllegalArgumentException | ArithmeticException exception) {
                status = "Align clips rejected: " + exception.getMessage();
            }
            return true;
        }
        if ((modifiers & 3) == 3 && key == 259 && !selectedClips.isEmpty()) {
            Playlist beforeLane = state.get().playlist(playlistId);
            try {
                Playlist afterLane = beforeLane.rippleDelete(Set.copyOf(selectedClips));
                DawDocument before = state.get();
                DawDocument after = before.replacePlaylist(afterLane);
                history.execute(new DawDocumentEditCommand("Ripple delete selected Playlist clips", state, before, after));
                selectedClips.clear();
                activeClip = null;
                status = "Ripple-deleted selected clips and closed timeline gaps";
            } catch (IllegalArgumentException | ArithmeticException exception) {
                status = "Ripple delete rejected: " + exception.getMessage();
            }
            return true;
        }
        if ((modifiers & 2) != 0 && key == 74 && selectedClips.size() == 2) {
            Playlist beforeLane = state.get().playlist(playlistId);
            try {
                Set<UUID> originalIds = beforeLane.clips().stream().map(PlaylistClip::id)
                        .collect(java.util.stream.Collectors.toSet());
                Playlist afterLane = beforeLane.joinAdjacent(Set.copyOf(selectedClips));
                DawDocument before = state.get();
                DawDocument after = before.replacePlaylist(afterLane);
                history.execute(new DawDocumentEditCommand("Join adjacent Playlist clips", state, before, after));
                PlaylistClip joined = afterLane.clips().stream()
                        .filter(clip -> !originalIds.contains(clip.id()))
                        .findFirst().orElseThrow();
                selectedClips.clear();
                selectedClips.add(joined.id());
                activeClip = joined.id();
                status = "Joined two adjacent clips";
            } catch (IllegalArgumentException | ArithmeticException exception) {
                status = "Clip join rejected: " + exception.getMessage();
            }
            return true;
        }
        if ((modifiers & 2) != 0 && key == 65) {
            selectedClips.clear();
            selectedClips.addAll(state.get().playlist(playlistId).clips().stream()
                    .map(PlaylistClip::id).toList());
            activeClip = selectedClips.stream().findFirst().orElse(null);
            status = "Selected all " + selectedClips.size() + " clips in lane";
            return true;
        }
        if ((modifiers & 2) != 0 && key == 67 && !selectedClips.isEmpty()) {
            Playlist lane = state.get().playlist(playlistId);
            clipClipboard = lane.clips().stream().filter(clip -> selectedClips.contains(clip.id()))
                    .sorted(java.util.Comparator.comparingLong(PlaylistClip::startTick)).toList();
            status = "Copied " + clipClipboard.size() + " clip(s)";
            return true;
        }
        if ((modifiers & 3) == 3 && key == 81 && !selectedClips.isEmpty()) {
            Playlist beforeLane = state.get().playlist(playlistId);
            try {
                Playlist afterLane = beforeLane.quantizeEdges(Set.copyOf(selectedClips), snapTicks);
                if (!beforeLane.equals(afterLane)) {
                    DawDocument before = state.get();
                    DawDocument after = before.replacePlaylist(afterLane);
                    history.execute(new DawDocumentEditCommand("Quantize selected Playlist clip edges", state, before, after));
                }
                status = "Quantized both edges of " + selectedClips.size() + " selected clip(s) to " + snapTicks + " ticks";
            } catch (IllegalArgumentException | ArithmeticException exception) {
                status = "Edge quantize rejected: " + exception.getMessage();
            }
            return true;
        }
        if ((modifiers & 2) != 0 && key == 81 && !selectedClips.isEmpty()) {
            Playlist beforeLane = state.get().playlist(playlistId);
            try {
                Playlist afterLane = beforeLane.quantizeStarts(Set.copyOf(selectedClips), snapTicks);
                if (!beforeLane.equals(afterLane)) {
                    DawDocument before = state.get();
                    DawDocument after = before.replacePlaylist(afterLane);
                    history.execute(new DawDocumentEditCommand("Quantize selected Playlist clips", state, before, after));
                }
                status = "Quantized " + selectedClips.size() + " selected clip(s) to " + snapTicks + " ticks";
            } catch (IllegalArgumentException | ArithmeticException exception) {
                status = "Quantize rejected: " + exception.getMessage();
            }
            return true;
        }
        if ((modifiers & 2) != 0 && key == 86 && !clipClipboard.isEmpty()) {
            Playlist beforeLane = state.get().playlist(playlistId);
            long sourceStart = clipClipboard.stream().mapToLong(PlaylistClip::startTick).min().orElse(0);
            long offset = Math.max(0, editCursorTick) - sourceStart;
            Playlist afterLane = beforeLane;
            Set<UUID> pastedIds = new LinkedHashSet<>();
            try {
                for (PlaylistClip clip : clipClipboard) {
                    long start = Math.addExact(clip.startTick(), offset);
                    PlaylistClip copy = new PlaylistClip(UUID.randomUUID(), clip.sourceId(), start,
                            clip.lengthTicks(), clip.gain(), clip.muted(), clip.sourceOffsetTicks(),
                            clip.fadeInTicks(), clip.fadeOutTicks());
                    afterLane = afterLane.add(copy);
                    pastedIds.add(copy.id());
                }
                DawDocument before = state.get();
                DawDocument after = before.replacePlaylist(afterLane);
                history.execute(new DawDocumentEditCommand("Paste Playlist clip group", state, before, after));
                selectedClips.clear();
                selectedClips.addAll(pastedIds);
                activeClip = pastedIds.stream().findFirst().orElse(null);
                status = "Pasted " + pastedIds.size() + " clip(s) at cursor";
            } catch (IllegalArgumentException | ArithmeticException exception) {
                status = "Paste rejected: " + exception.getMessage();
            }
            return true;
        }
        if ((modifiers & 2) != 0 && !selectedClips.isEmpty()
                && (key == 263 || key == 262 || key == 66 || key == 68 || key == 261 || key == 265 || key == 264 || key == 70 || key == 71)) {
            Playlist beforeLane = state.get().playlist(playlistId);
            List<PlaylistClip> targets = beforeLane.clips().stream()
                    .filter(clip -> selectedClips.contains(clip.id())).toList();
            if (targets.isEmpty()) {
                selectedClips.clear();
                activeClip = null;
                return true;
            }
            try {
                Playlist afterLane = beforeLane;
                if (key == 263 || key == 262) {
                    long delta = key == 263 ? -snapTicks : snapTicks;
                    for (PlaylistClip clip : targets) afterLane = afterLane.nudge(clip.id(), delta);
                    status = "Moved " + targets.size() + " selected clip(s) by " + delta + " ticks";
                } else if (key == 66) {
                    boolean mute = targets.stream().anyMatch(clip -> !clip.muted());
                    for (PlaylistClip clip : targets) afterLane = afterLane.setMuted(clip.id(), mute);
                    status = (mute ? "Muted " : "Unmuted ") + targets.size() + " selected clip(s)";
                } else if (key == 265 || key == 264) {
                    double factor = key == 265 ? 1.1 : 1.0 / 1.1;
                    for (PlaylistClip clip : targets) {
                        double gain = Math.max(0.0, Math.min(4.0, clip.gain() * factor));
                        afterLane = afterLane.setGain(clip.id(), gain);
                    }
                    status = "Adjusted gain for " + targets.size() + " selected clip(s)";
                } else if (key == 70 || key == 71) {
                    long delta = (modifiers & 1) != 0 ? -snapTicks : snapTicks;
                    Set<UUID> targetIds = targets.stream().map(PlaylistClip::id)
                            .collect(java.util.stream.Collectors.toSet());
                    afterLane = key == 70 ? afterLane.adjustFadeIn(targetIds, delta)
                            : afterLane.adjustFadeOut(targetIds, delta);
                    status = (key == 70 ? "Adjusted fade-in for " : "Adjusted fade-out for ")
                            + targets.size() + " selected clip(s) by " + delta + " ticks";
                } else if (key == 68) {
                    long groupStart = targets.stream().mapToLong(PlaylistClip::startTick).min().orElse(0);
                    long groupEnd = targets.stream().mapToLong(PlaylistClip::endTick).max().orElse(groupStart);
                    long groupLength = Math.subtractExact(groupEnd, groupStart);
                    Set<UUID> originals = beforeLane.clips().stream().map(PlaylistClip::id)
                            .collect(java.util.stream.Collectors.toSet());
                    for (PlaylistClip clip : targets) {
                        afterLane = afterLane.duplicate(clip.id(), Math.addExact(clip.startTick(), groupLength));
                    }
                    selectedClips.clear();
                    for (PlaylistClip clip : afterLane.clips()) {
                        if (!originals.contains(clip.id())) selectedClips.add(clip.id());
                    }
                    activeClip = selectedClips.stream().findFirst().orElse(null);
                    status = "Duplicated " + targets.size() + " selected clip(s) as a group";
                } else {
                    for (PlaylistClip clip : targets) afterLane = afterLane.remove(clip.id());
                    status = "Deleted " + targets.size() + " selected clip(s)";
                    selectedClips.clear();
                    activeClip = null;
                }
                if (!beforeLane.equals(afterLane)) {
                    DawDocument before = state.get();
                    DawDocument after = before.replacePlaylist(afterLane);
                    history.execute(new DawDocumentEditCommand("Edit selected Playlist clips", state, before, after));
                }
            } catch (IllegalArgumentException | ArithmeticException exception) {
                status = "Group edit rejected: " + exception.getMessage();
            }
            return true;
        }
        if ((modifiers & 3) == 3 && key == 259) {
            if (compRegions.isEmpty()) {
                status = Component.translatable("ui.mrs.playlist.status.comp_add_first").getString();
            } else {
                int removed = compRegions.size();
                compRegions.clear();
                compRangeStartTick = -1;
                compRangeEndTick = -1;
                status = Component.translatable("ui.mrs.playlist.status.comp_cleared", removed).getString();
            }
            return true;
        }
        if ((modifiers & 2) != 0 && key == 259) {
            if (!compRegions.isEmpty()) {
                VocalComping.Region removed = compRegions.removeLast();
                status = Component.translatable("ui.mrs.playlist.status.comp_region_removed",
                        removed.startTick(), removed.endTick()).getString();
            } else {
                status = Component.translatable("ui.mrs.playlist.status.comp_add_first").getString();
            }
            return true;
        }
        if ((modifiers & 2) != 0 && key == 74) {
            int beforeCount = compRegions.size();
            List<VocalComping.Region> compacted = VocalComping.coalesceRegions(compRegions);
            compRegions.clear();
            compRegions.addAll(compacted);
            status = Component.translatable("ui.mrs.playlist.status.comp_compacted",
                    beforeCount - compRegions.size(), compRegions.size()).getString();
            return true;
        }
        if (key == 82) { openRenameDialog(); return true; }
        if (key == 49) { compRangeStartTick = editCursorTick; status = Component.translatable("ui.mrs.playlist.status.comp_start", compRangeStartTick).getString(); return true; }
        if (key == 50) { compRangeEndTick = editCursorTick; status = Component.translatable("ui.mrs.playlist.status.comp_end", compRangeEndTick).getString(); return true; }
        if (key == 65 && activeClip != null) {
            Playlist selectedLane = state.get().playlist(playlistId);
            PlaylistClip selected = selectedLane.clips().stream().filter(clip -> clip.id().equals(activeClip)).findFirst().orElse(null);
            if (selected == null) return true;
            boolean audioClip = state.get().sampleLibrary().assets().stream().anyMatch(asset -> asset.id().equals(selected.sourceId()));
            if (!audioClip) { status = Component.translatable("ui.mrs.playlist.status.comp_audio_only").getString(); return true; }
            long regionStart = compRangeStartTick >= 0 && compRangeEndTick > compRangeStartTick
                    ? compRangeStartTick : selected.startTick();
            long regionEnd = compRangeStartTick >= 0 && compRangeEndTick > compRangeStartTick
                    ? compRangeEndTick : selected.endTick();
            if (regionStart < selected.startTick() || regionEnd > selected.endTick()) {
                status = Component.translatable("ui.mrs.playlist.status.comp_range_invalid").getString();
                return true;
            }
            VocalComping.Region region = new VocalComping.Region(playlistId, selected.id(), regionStart, regionEnd);
            compRangeStartTick = -1;
            compRangeEndTick = -1;
            if (compRegions.contains(region)) status = Component.translatable("ui.mrs.playlist.status.comp_duplicate").getString();
            else { compRegions.add(region); status = Component.translatable("ui.mrs.playlist.status.comp_region_added", selectedLane.name(), compRegions.size()).getString(); }
            return true;
        }
        if (key == 67) {
            if (compRegions.isEmpty()) { status = Component.translatable("ui.mrs.playlist.status.comp_add_first").getString(); return true; }
            String compName = "Vocal Comp " + (state.get().playlists().stream().filter(lane -> lane.name().startsWith("Vocal Comp ")).count() + 1);
            try {
                history.execute(DawDocumentEditCommand.addVocalComp(state, UUID.randomUUID(), compName, List.copyOf(compRegions)));
                Playlist created = state.get().playlists().getLast();
                playlistId = created.id(); activeClip = null; dragPreview = null; compRegions.clear();
                status = Component.translatable("ui.mrs.playlist.status.comp_built", compName).getString();
            } catch (IllegalArgumentException | ArithmeticException exception) { status = Component.translatable("ui.mrs.playlist.status.comp_failed", exception.getMessage()).getString(); }
            return true;
        }
        if (key == 90 && (modifiers & 2) != 0) { history.undo(); activeClip = null; selectedClips.clear(); dragPreview = null; return true; }
        if (key == 44 || key == 46) {
            long[] snapValues = {15, 30, 60, 120, 240, 480, 960};
            int current = 3;
            for (int i = 0; i < snapValues.length; i++) {
                if (snapValues[i] == snapTicks) current = i;
            }
            int next = Math.max(0, Math.min(snapValues.length - 1, current + (key == 44 ? -1 : 1)));
            snapTicks = snapValues[next];
            status = Component.translatable("ui.mrs.playlist.status.snap", snapTicks).getString();
            return true;
        }
        if (key == 263 || key == 262) {
            editCursorTick = Math.max(0, editCursorTick + (key == 263 ? -snapTicks : snapTicks));
            status = Component.translatable("ui.mrs.playlist.status.cursor", editCursorTick).getString();
            return true;
        }
        if (key == 268) {
            editCursorTick = 0;
            status = Component.translatable("ui.mrs.playlist.status.cursor_start").getString();
            return true;
        }
        if (key == 89 && (modifiers & 2) != 0) { history.redo(); activeClip = null; selectedClips.clear(); dragPreview = null; return true; }
        if (key == 73) {
            var instruments = state.get().sampleLibrary().instruments();
            if (instruments.isEmpty()) {
                status = Component.translatable("ui.mrs.playlist.status.need_instrument").getString();
                return true;
            }
            int current = -1;
            for (int i = 0; i < instruments.size(); i++) {
                if (instruments.get(i).id().equals(playlist().instrumentId())) current = i;
            }
            UUID next = current + 1 >= instruments.size() ? null : instruments.get(current + 1).id();
            DawDocument before = state.get();
            DawDocument after = before.replacePlaylist(before.playlist(playlistId).withInstrument(next));
            history.execute(new DawDocumentEditCommand("Assign Playlist instrument", state, before, after));
            status = next == null ? Component.translatable("ui.mrs.playlist.status.default_instrument").getString()
                    : Component.translatable("ui.mrs.playlist.status.instrument_assigned", after.sampleLibrary().instrument(next).name()).getString();
            return true;
        }
        if (key == 88 && activeClip != null) {
            PlaylistClip selected = playlist().clips().stream()
                    .filter(clip -> clip.id().equals(activeClip)).findFirst().orElse(null);
            if (selected != null) {
                long splitTick = editCursorTick;
                if (splitTick <= selected.startTick() || splitTick >= selected.endTick()) {
                    status = Component.translatable("ui.mrs.playlist.status.cursor_inside_clip").getString();
                    return true;
                }
                try {
                    history.execute(DawDocumentEditCommand.splitPlaylistClip(
                            state, playlistId, activeClip, splitTick));
                    activeClip = state.get().playlist(playlistId).clips().stream()
                            .filter(clip -> clip.startTick() == splitTick
                                    && clip.sourceId().equals(selected.sourceId()))
                            .findFirst().map(PlaylistClip::id).orElse(null);
                    status = Component.translatable("ui.mrs.playlist.status.split_at", splitTick).getString();
                } catch (IllegalArgumentException exception) {
                    status = exception.getMessage();
                }
            }
            return true;
        }
        if (key == 68 && activeClip != null) {
            PlaylistClip selected = playlist().clips().stream()
                    .filter(clip -> clip.id().equals(activeClip)).findFirst().orElse(null);
            if (selected != null) {
                try {
                    long duplicateStart = selected.endTick();
                    history.execute(DawDocumentEditCommand.duplicatePlaylistClip(
                            state, playlistId, activeClip, duplicateStart));
                    activeClip = state.get().playlist(playlistId).clips().stream()
                            .filter(clip -> clip.startTick() == duplicateStart
                                    && clip.sourceId().equals(selected.sourceId()))
                            .max(java.util.Comparator.comparingLong(PlaylistClip::startTick))
                            .map(PlaylistClip::id).orElse(null);
                    status = Component.translatable("ui.mrs.playlist.status.duplicated_after").getString();
                } catch (IllegalArgumentException | ArithmeticException exception) {
                    status = Component.translatable("ui.mrs.playlist.status.duplicate_failed", exception.getMessage()).getString();
                }
            }
            return true;
        }
        if (key == 66 && activeClip != null) {
            PlaylistClip selected = state.get().playlist(playlistId).clips().stream()
                    .filter(clip -> clip.id().equals(activeClip)).findFirst().orElse(null);
            if (selected != null) {
                history.execute(DawDocumentEditCommand.setPlaylistClipMuted(
                        state, playlistId, activeClip, !selected.muted()));
                status = Component.translatable(selected.muted() ? "ui.mrs.playlist.status.clip_unmuted" : "ui.mrs.playlist.status.clip_muted").getString();
            }
            return true;
        }
        if (key == 261 && activeClip != null) {
            history.execute(DawDocumentEditCommand.removePlaylistClip(state, playlistId, activeClip));
            activeClip = null;
            dragPreview = null;
            status = Component.translatable("ui.mrs.playlist.status.selected_clip_deleted").getString();
            return true;
        }
        if (key == 78 && activeClip != null) {
            normalizeSelectedAudioClip();
            return true;
        }
        if (key == 77) {
            var channels = state.get().mixerState().channels().stream()
                    .filter(channel -> !channel.id().equals(state.get().mixerState().masterChannelId())).toList();
            int current = -1;
            for (int i = 0; i < channels.size(); i++) {
                if (channels.get(i).id().equals(playlist().mixerChannelId())) current = i;
            }
            UUID next = current + 1 >= channels.size() ? null : channels.get(current + 1).id();
            DawDocument before = state.get();
            DawDocument after = before.replacePlaylist(before.playlist(playlistId).withMixerChannel(next));
            history.execute(new DawDocumentEditCommand("Route Playlist mixer channel", state, before, after));
            status = next == null ? Component.translatable("ui.mrs.playlist.status.route_master").getString()
                    : Component.translatable("ui.mrs.playlist.status.route_channel", after.mixerState().channel(next).name()).getString();
            return true;
        }
        if (activeClip != null && (key == 61 || key == 45)) {
            PlaylistClip selected = playlist().clips().stream()
                    .filter(clip -> clip.id().equals(activeClip)).findFirst().orElse(null);
            if (selected != null) {
                double nextGain = Math.max(0.0, Math.min(4.0, selected.gain() + (key == 61 ? 0.1 : -0.1)));
                history.execute(DawDocumentEditCommand.setPlaylistClipGain(state, playlistId, activeClip, nextGain));
                status = Component.translatable("ui.mrs.playlist.status.gain", Math.round(nextGain * 100)).getString();
            }
            return true;
        }
        if (activeClip != null && (key == 91 || key == 93)) {
            PlaylistClip selected = playlist().clips().stream()
                    .filter(clip -> clip.id().equals(activeClip)).findFirst().orElse(null);
            if (selected != null) {
                try {
                    if (key == 91) {
                        history.execute(DawDocumentEditCommand.trimPlaylistClipLeft(state, playlistId, activeClip, snapTicks));
                        status = Component.translatable("ui.mrs.playlist.status.trim_start").getString();
                    } else {
                        history.execute(DawDocumentEditCommand.trimPlaylistClipRight(state, playlistId, activeClip, snapTicks));
                        status = Component.translatable("ui.mrs.playlist.status.trim_end").getString();
                    }
                } catch (IllegalArgumentException exception) {
                    status = exception.getMessage();
                }
            }
            return true;
        }
        if ((key == 70 || key == 71) && activeClip != null) {
            PlaylistClip selected = playlist().clips().stream()
                    .filter(clip -> clip.id().equals(activeClip)).findFirst().orElse(null);
            if (selected != null) {
                boolean fadeIn = key == 70;
                long current = fadeIn ? selected.fadeInTicks() : selected.fadeOutTicks();
                long otherFade = fadeIn ? selected.fadeOutTicks() : selected.fadeInTicks();
                long maximum = selected.lengthTicks() - otherFade;
                long next = (modifiers & 1) != 0 ? Math.max(0, current - snapTicks)
                        : Math.min(maximum, current + snapTicks);
                try {
                    history.execute(fadeIn
                            ? DawDocumentEditCommand.setPlaylistClipFadeIn(state, playlistId, activeClip, next)
                            : DawDocumentEditCommand.setPlaylistClipFadeOut(state, playlistId, activeClip, next));
                    status = Component.translatable(fadeIn ? "ui.mrs.playlist.status.fade_in" : "ui.mrs.playlist.status.fade_out", next).getString();
                } catch (IllegalArgumentException exception) {
                    status = exception.getMessage();
                }
            }
            return true;
        }
        if (key == 66 && activeClip != null) {
            PlaylistClip selected = playlist().clips().stream()
                    .filter(clip -> clip.id().equals(activeClip)).findFirst().orElse(null);
            if (selected != null) {
                history.execute(DawDocumentEditCommand.setPlaylistClipMuted(
                        state, playlistId, activeClip, !selected.muted()));
                status = Component.translatable(selected.muted() ? "ui.mrs.playlist.status.clip_unmuted" : "ui.mrs.playlist.status.clip_muted").getString();
            }
            return true;
        }
        if (key == 261 && activeClip != null) {
            history.execute(DawDocumentEditCommand.removePlaylistClip(state, playlistId, activeClip));
            activeClip = null;
            return true;
        }
        if (key == 68 && (modifiers & 2) != 0 && activeClip != null) {
            PlaylistClip source = playlist().clips().stream().filter(c -> c.id().equals(activeClip)).findFirst().orElse(null);
            if (source != null) {
                long duplicateStart = source.endTick();
                history.execute(DawDocumentEditCommand.duplicatePlaylistClip(state, playlistId,
                        source.id(), duplicateStart));
                activeClip = state.get().playlist(playlistId).clips().stream()
                        .filter(clip -> clip.sourceId().equals(source.sourceId())
                                && clip.startTick() == duplicateStart
                                && clip.lengthTicks() == source.lengthTicks())
                        .map(PlaylistClip::id).findFirst().orElse(null);
                status = Component.translatable("ui.mrs.playlist.status.duplicated").getString();
            }
            return true;
        }
        return super.keyPressed(event);
    }

    private String clipDisplayName(PlaylistClip clip) {
        String audioName = state.get().sampleLibrary().assets().stream()
                .filter(asset -> asset.id().equals(clip.sourceId()))
                .map(SampleAsset::name).findFirst().orElse(null);
        if (audioName != null) return audioName;
        return state.get().midiPatterns().stream()
                .filter(pattern -> pattern.id().equals(clip.sourceId()))
                .map(com.danikcely.mrs.core.midi.MidiPattern::name)
                .findFirst().orElse("MIDI PATTERN");
    }

    private void fitArrangement() {
        long end = state.get().playlists().stream().flatMap(lane -> lane.clips().stream())
                .mapToLong(PlaylistClip::endTick).max().orElse(3840);
        viewStartTick = 0;
        pixelsPerTick = Math.max(0.012, Math.min(0.12, (width - LABEL_WIDTH - 36.0) / Math.max(3840.0, end * 1.08)));
        status = Component.translatable("ui.mrs.playlist.status.fit_view").getString();
    }

    private PlaylistClip clipAt(double x, double y) {
        if (y < HEADER || y >= height - 34) return null;
        long tick = viewStartTick + Math.max(0, Math.round((x - LABEL_WIDTH) / pixelsPerTick));
        return playlist().clips().stream().filter(clip -> tick >= clip.startTick() && tick < clip.endTick())
                .findFirst().orElse(null);
    }

    private long snap(long tick) {
        return Math.max(0, Math.round((double)tick / snapTicks) * snapTicks);
    }

    @Override public void onClose() { onClose.accept(state.get()); this.minecraft.gui.setScreen(parent); }
    @Override public boolean isPauseScreen() { return false; }
}
