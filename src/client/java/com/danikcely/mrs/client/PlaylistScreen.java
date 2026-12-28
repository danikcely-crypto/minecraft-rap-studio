package com.danikcely.mrs.client;

import com.danikcely.mrs.core.history.CommandHistory;
import com.danikcely.mrs.core.history.DawDocumentEditCommand;
import com.danikcely.mrs.core.history.DawDocumentState;
import com.danikcely.mrs.core.midi.MidiPattern;
import com.danikcely.mrs.core.playlist.Playlist;
import com.danikcely.mrs.core.playlist.PlaylistClip;
import com.danikcely.mrs.core.project.DawDocument;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/** First interactive arrangement editor for MIDI-backed Playlist clips. */
public final class PlaylistScreen extends Screen {
    private static final int HEADER = 100;
    private static final int LABEL_WIDTH = 112;
    private static final int LANE_HEIGHT = 48;
    private static final long SNAP_TICKS = 120;

    private final DawDocumentState state;
    private final UUID playlistId;
    private final UUID sourcePatternId;
    private final Screen parent;
    private final Consumer<DawDocument> onClose;
    private final CommandHistory history = new CommandHistory();
    private UUID activeClip;
    private long viewStartTick;
    private double pixelsPerTick = 0.035;
    private long dragOriginTick;
    private long originalStart;
    private Playlist dragPreview;
    private String status = "Left click empty lane: add clip  •  Drag: move  •  Right click: delete";

    public PlaylistScreen(Screen parent, DawDocument initial, Consumer<DawDocument> onClose) {
        super(Component.literal("MRS Playlist"));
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

    private Playlist playlist() {
        return dragPreview != null ? dragPreview : state.get().playlist(playlistId);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        super.extractRenderState(g);
        g.fill(0, 0, width, height, 0xFF101116);
        g.fill(0, 0, width, 42, 0xFF1A1C22);
        g.fill(0, 41, width, 43, 0xFFFF7A18);
        g.text(font, "MRS  /  PLAYLIST", 16, 15, 0xFFFF963F, true);
        g.text(font, playlist().name() + "   •   " + state.get().project().bpm() + " BPM",
                16, 52, 0xFFE0E2E8, true);
        String instrumentLabel = playlist().instrumentId() == null ? "FIRST PROJECT INSTRUMENT"
                : state.get().sampleLibrary().instruments().stream()
                    .filter(item -> item.id().equals(playlist().instrumentId()))
                    .map(item -> item.name()).findFirst().orElse("MISSING INSTRUMENT");
        g.text(font, "INSTRUMENT: " + instrumentLabel + "  [I] CHANGE", 16, 68, 0xFFFFA45C, false);
        String mixerLabel = playlist().mixerChannelId() == null ? "MASTER"
                : state.get().mixerState().channels().stream()
                    .filter(channel -> channel.id().equals(playlist().mixerChannelId()))
                    .map(channel -> channel.name()).findFirst().orElse("MISSING CHANNEL");
        g.text(font, "MIXER: " + mixerLabel + "  [M] ROUTE", 16, 84, 0xFF9BC8FF, false);
        g.text(font, "CTRL+Z UNDO   CTRL+Y REDO   SNAP 1/32", width - 260, 52, 0xFF9297A3, false);

        int right = width - 18;
        int bottom = height - 34;
        g.fill(0, HEADER, LABEL_WIDTH, bottom, 0xFF191B22);
        g.fill(LABEL_WIDTH, HEADER, right, bottom, 0xFF171920);
        for (int lane = 0; lane < 8; lane++) {
            int y = HEADER + lane * LANE_HEIGHT;
            if (y + LANE_HEIGHT > bottom) break;
            g.fill(0, y, LABEL_WIDTH, y + LANE_HEIGHT - 1, lane % 2 == 0 ? 0xFF242730 : 0xFF20232B);
            g.text(font, lane == 0 ? playlist().name() : "LANE " + (lane + 1),
                    10, y + 18, lane == 0 ? 0xFFFFA45C : 0xFFB8BBC5, lane == 0);
            g.fill(LABEL_WIDTH, y + LANE_HEIGHT - 1, right, y + LANE_HEIGHT, 0xFF343843);
        }

        long visibleTicks = Math.max(1, (long)((right - LABEL_WIDTH) / pixelsPerTick));
        long firstBar = viewStartTick / 3840;
        long lastBar = (viewStartTick + visibleTicks) / 3840 + 1;
        for (long bar = firstBar; bar <= lastBar; bar++) {
            long tick = bar * 3840;
            int x = LABEL_WIDTH + (int)Math.round((tick - viewStartTick) * pixelsPerTick);
            if (x < LABEL_WIDTH || x > right) continue;
            g.fill(x, HEADER, x + 2, bottom, 0xFF454A56);
            g.text(font, "BAR " + (bar + 1), x + 4, HEADER - 13, 0xFF9DA2AE, false);
        }

        for (PlaylistClip clip : playlist().clips()) {
            int x = LABEL_WIDTH + (int)Math.round((clip.startTick() - viewStartTick) * pixelsPerTick);
            int x2 = LABEL_WIDTH + (int)Math.round((clip.endTick() - viewStartTick) * pixelsPerTick);
            if (x2 < LABEL_WIDTH || x > right) continue;
            int left = Math.max(LABEL_WIDTH + 1, x);
            int r = Math.max(left + 5, Math.min(right - 1, x2));
            int y = HEADER + 8;
            int color = clip.id().equals(activeClip) ? 0xFFFFB05C : (clip.muted() ? 0xFF555965 : 0xFFB85D22);
            g.fill(left, y, r, y + 30, color);
            g.fill(left, y, r, y + 3, 0xFFFFD1A0);
            g.text(font, "MIDI  •  " + (clip.lengthTicks() / 960) + " beats",
                    left + 6, y + 11, 0xFFFFFFFF, true);
        }
        g.text(font, status, 12, height - 18, 0xFFB8BBC5, false);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double x = event.x();
        double y = event.y();
        if (x < LABEL_WIDTH || x >= width - 18 || y < HEADER || y >= height - 34)
            return super.mouseClicked(event, doubleClick);

        long tick = snap(viewStartTick + Math.max(0, Math.round((x - LABEL_WIDTH) / pixelsPerTick)));
        PlaylistClip hit = clipAt(x, y);
        if (event.button() == 1) {
            if (hit != null) {
                history.execute(DawDocumentEditCommand.removePlaylistClip(state, playlistId, hit.id()));
                activeClip = null;
                status = "Clip deleted";
            }
            return true;
        }
        if (event.button() != 0) return super.mouseClicked(event, doubleClick);

        if (hit == null) {
            long length = Math.min(3840, state.get().midiPattern(sourcePatternId).lengthTicks());
            if (length <= 0) return true;
            DawDocument before = state.get();
            DawDocument after = before.addMidiClip(playlistId, sourcePatternId, tick, 0, length);
            history.execute(new DawDocumentEditCommand("Add Playlist clip", state, before, after));
            activeClip = state.get().playlist(playlistId).clips().stream()
                    .filter(clip -> clip.startTick() == tick).reduce((a, b) -> b).orElseThrow().id();
            status = "MIDI clip added";
        } else {
            activeClip = hit.id();
            originalStart = hit.startTick();
            dragOriginTick = tick;
        }
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (activeClip == null || event.button() != 0) return super.mouseDragged(event, dragX, dragY);
        PlaylistClip clip = playlist().clips().stream().filter(c -> c.id().equals(activeClip)).findFirst().orElse(null);
        if (clip == null) return true;
        long tick = snap(viewStartTick + Math.max(0, Math.round((event.x() - LABEL_WIDTH) / pixelsPerTick)));
        long newStart = Math.max(0, originalStart + tick - dragOriginTick);
        dragPreview = playlist().move(activeClip, newStart);
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (event.button() == 0 && dragPreview != null) {
            DawDocument before = state.get();
            if (!before.playlist(playlistId).equals(dragPreview)) {
                DawDocument after = before.replacePlaylist(dragPreview);
                history.execute(new DawDocumentEditCommand("Move Playlist clip", state, before, after));
            }
            dragPreview = null;
            status = "Clip moved";
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        long anchor = viewStartTick + Math.max(0, Math.round((mouseX - LABEL_WIDTH) / pixelsPerTick));
        pixelsPerTick = Math.max(0.012, Math.min(0.12, pixelsPerTick * (verticalAmount > 0 ? 1.2 : 0.833333)));
        viewStartTick = Math.max(0, anchor - Math.round((mouseX - LABEL_WIDTH) / pixelsPerTick));
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        int modifiers = event.modifiers();
        if (key == 90 && (modifiers & 2) != 0) { history.undo(); activeClip = null; dragPreview = null; return true; }
        if (key == 89 && (modifiers & 2) != 0) { history.redo(); activeClip = null; dragPreview = null; return true; }
        if (key == 73) {
            var instruments = state.get().sampleLibrary().instruments();
            if (instruments.isEmpty()) {
                status = "Import a sample and create a sampler instrument first";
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
            status = next == null ? "Lane uses the first project instrument"
                    : "Assigned instrument: " + after.sampleLibrary().instrument(next).name();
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
            status = next == null ? "Lane routed directly to Master"
                    : "Lane routed to " + after.mixerState().channel(next).name();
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
                history.execute(DawDocumentEditCommand.duplicatePlaylistClip(state, playlistId,
                        source.id(), source.endTick()));
            }
            return true;
        }
        return super.keyPressed(event);
    }

    private PlaylistClip clipAt(double x, double y) {
        if (y < HEADER || y >= HEADER + LANE_HEIGHT) return null;
        long tick = viewStartTick + Math.max(0, Math.round((x - LABEL_WIDTH) / pixelsPerTick));
        return playlist().clips().stream().filter(c -> tick >= c.startTick() && tick < c.endTick())
                .findFirst().orElse(null);
    }

    private long snap(long tick) {
        return Math.max(0, Math.round((double)tick / SNAP_TICKS) * SNAP_TICKS);
    }

    @Override public void onClose() { onClose.accept(state.get()); this.minecraft.gui.setScreen(parent); }
    @Override public boolean isPauseScreen() { return false; }
}
