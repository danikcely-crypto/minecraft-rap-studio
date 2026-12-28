package com.danikcely.mrs.client;

import com.danikcely.mrs.core.history.CommandHistory;
import com.danikcely.mrs.core.history.DawDocumentEditCommand;
import com.danikcely.mrs.core.history.DawDocumentState;
import com.danikcely.mrs.core.midi.MidiNote;
import com.danikcely.mrs.core.midi.MidiPattern;
import com.danikcely.mrs.core.pianoroll.NoteGrid;
import com.danikcely.mrs.core.project.DawDocument;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/** Interactive, mouse-driven MIDI piano roll. */
public final class PianoRollScreen extends Screen {
    private static final int KEY_WIDTH = 54;
    private static final int ROW_HEIGHT = 12;
    private static final int TOP = 76;
    private static final int VELOCITY_HEIGHT = 68;
    private static final long GRID_TICKS = 120;
    private static final int[] BLACK_KEYS = {1, 3, 6, 8, 10};

    private final DawDocumentState state;
    private final UUID patternId;
    private final CommandHistory history = new CommandHistory();
    private final Consumer<DawDocument> onClose;
    private final Screen parent;
    private MidiPattern dragPreview;
    private long viewStartTick;
    private double pixelsPerTick = 0.05;
    private int lowestPitch = 48;
    private UUID activeNote;
    private long dragOriginTick;
    private long originalStart;
    private long originalDuration;
    private int originalPitch;
    private boolean resizing;
    private String status = Component.translatable("ui.mrs.piano_roll.status_hint").getString();

    public PianoRollScreen(Screen parent, DawDocument initial, Consumer<DawDocument> onClose) {
        super(Component.translatable("ui.mrs.piano_roll.title"));
        DawDocument document = initial;
        if (document.midiPatterns().isEmpty()) {
            var starter = new MidiPattern(UUID.randomUUID(), "Pattern 1", 30_720, List.of());
            document = document.addMidiPattern(starter);
        }
        this.state = new DawDocumentState(document);
        this.patternId = document.midiPatterns().getFirst().id();
        this.parent = parent;
        this.onClose = onClose;
    }

    private MidiPattern pattern() { return dragPreview != null ? dragPreview : state.get().midiPattern(patternId); }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        super.extractRenderState(g);
        g.fill(0, 0, width, height, 0xFF101116);
        g.fill(0, 0, width, 42, 0xFF1A1C22);
        g.fill(0, 41, width, 43, 0xFFFF7A18);
        g.text(font, Component.translatable("ui.mrs.piano_roll.breadcrumb"), 16, 15, 0xFFFF963F, true);
        g.text(font, pattern().name() + "   •   " + state.get().project().bpm() + " BPM", 16, 52, 0xFFE0E2E8, true);
        g.text(font, Component.translatable("ui.mrs.piano_roll.help"), width - 210, 52, 0xFF9297A3, false);

        int gridLeft = KEY_WIDTH;
        int gridRight = width - 18;
        int gridBottom = Math.max(TOP + ROW_HEIGHT * 12, height - VELOCITY_HEIGHT - 24);
        int visibleRows = Math.max(1, (gridBottom - TOP) / ROW_HEIGHT);
        MidiPattern current = pattern();

        for (int row = 0; row < visibleRows; row++) {
            int pitch = lowestPitch + visibleRows - 1 - row;
            int y = TOP + row * ROW_HEIGHT;
            boolean black = isBlackKey(pitch);
            g.fill(0, y, KEY_WIDTH - 1, y + ROW_HEIGHT - 1, black ? 0xFF343740 : 0xFFB9BBC2);
            g.text(font, noteName(pitch), 5, y + 2, black ? 0xFFE4E5E8 : 0xFF17191E, false);
            g.fill(gridLeft, y, gridRight, y + ROW_HEIGHT - 1,
                    pitch % 12 == 0 ? 0xFF252832 : (black ? 0xFF1B1E26 : 0xFF20232B));
            if (pitch % 12 == 0) g.fill(gridLeft, y, gridRight, y + 1, 0xFF444854);
        }

        for (long tick = viewStartTick; tick <= viewStartTick + (long)((gridRight-gridLeft)/pixelsPerTick); tick += GRID_TICKS) {
            int x = gridLeft + (int)Math.round((tick - viewStartTick) * pixelsPerTick);
            if (x > gridRight) break;
            boolean bar = tick % 3840 == 0;
            g.fill(x, TOP, x + (bar ? 2 : 1), gridBottom, bar ? 0xFF555966 : 0xFF30343E);
            if (bar) g.text(font, Component.translatable("ui.mrs.piano_roll.bar", tick / 3840 + 1), x + 3, TOP - 13, 0xFF9DA2AE, false);
        }

        for (MidiNote note : current.notes()) {
            int x1 = gridLeft + (int)Math.round((note.startTick() - viewStartTick) * pixelsPerTick);
            int x2 = gridLeft + (int)Math.round((note.endTick() - viewStartTick) * pixelsPerTick);
            int y = TOP + (visibleRows - 1 - (note.pitch() - lowestPitch)) * ROW_HEIGHT;
            if (x2 < gridLeft || x1 > gridRight || y < TOP || y >= gridBottom) continue;
            int left = Math.max(gridLeft + 1, x1);
            int right = Math.max(left + 3, Math.min(gridRight - 1, x2));
            int color = note.id().equals(activeNote) ? 0xFFFFB05C : 0xFFFF7A18;
            g.fill(left, y + 1, right, y + ROW_HEIGHT - 2, color);
            g.fill(right - 3, y + 1, right, y + ROW_HEIGHT - 2, 0xFFFFD3A6);
        }

        int velocityTop = gridBottom + 12;
        g.text(font, Component.translatable("ui.mrs.piano_roll.velocity"), 8, velocityTop + 4, 0xFFFF9A45, true);
        for (MidiNote note : current.notes()) {
            int x = gridLeft + (int)Math.round((note.startTick() - viewStartTick) * pixelsPerTick);
            if (x < gridLeft || x >= gridRight) continue;
            int barHeight = Math.max(2, note.velocity() * (VELOCITY_HEIGHT - 24) / 127);
            g.fill(x, velocityTop + VELOCITY_HEIGHT - barHeight, x + 5,
                    velocityTop + VELOCITY_HEIGHT, note.id().equals(activeNote) ? 0xFFFFC078 : 0xFFB75A20);
        }
        g.text(font, status, 12, height - 18, 0xFFB8BBC5, false);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x();
        double mouseY = event.y();
        int button = event.button();
        int gridBottom = Math.max(TOP + ROW_HEIGHT * 12, height - VELOCITY_HEIGHT - 24);
        int visibleRows = Math.max(1, (gridBottom - TOP) / ROW_HEIGHT);
        if (mouseY >= gridBottom + 12 && mouseY < height - 20 && mouseX >= KEY_WIDTH) {
            MidiNote nearest = nearestNote(mouseX);
            if (nearest != null) {
                int velocity = Math.max(1, Math.min(127,
                        (int)Math.round((height - mouseY) * 127.0 / VELOCITY_HEIGHT)));
                replace(pattern().setVelocity(nearest.id(), velocity), "Set note velocity");
                activeNote = nearest.id();
            }
            return true;
        }
        if (mouseX < KEY_WIDTH || mouseX >= width - 18 || mouseY < TOP || mouseY >= gridBottom)
            return super.mouseClicked(event, doubleClick);

        long tick = snap(viewStartTick + Math.max(0, Math.round((mouseX - KEY_WIDTH) / pixelsPerTick)));
        int row = (int)((mouseY - TOP) / ROW_HEIGHT);
        int pitch = lowestPitch + visibleRows - 1 - row;
        if (pitch < 0 || pitch > 127) return true;

        MidiNote hit = noteAt(mouseX, mouseY);
        if (button == 1) {
            if (hit != null) {
                replace(pattern().removeNote(hit.id()), "Delete MIDI note");
                activeNote = null;
            }
            return true;
        }
        if (button != 0) return super.mouseClicked(event, doubleClick);

        if (hit == null) {
            long duration = Math.min(480, pattern().lengthTicks() - tick);
            if (duration <= 0) { status = Component.translatable("ui.mrs.piano_roll.status.end_of_pattern").getString(); return true; }
            var note = new MidiNote(UUID.randomUUID(), pitch, 100, 0, tick, duration);
            replace(pattern().addNote(note), "Add MIDI note");
            activeNote = note.id();
            resizing = false;
            originalStart = tick;
            originalDuration = duration;
            originalPitch = pitch;
        } else {
            activeNote = hit.id();
            originalStart = hit.startTick();
            originalDuration = hit.durationTicks();
            originalPitch = hit.pitch();
            resizing = Math.abs(mouseX - (KEY_WIDTH + (hit.endTick() - viewStartTick) * pixelsPerTick)) < 8;
        }
        dragOriginTick = tick;
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        double mouseX = event.x();
        double mouseY = event.y();
        int button = event.button();
        if (activeNote == null || button != 0) return super.mouseDragged(event, dragX, dragY);
        MidiNote current = pattern().notes().stream().filter(n -> n.id().equals(activeNote)).findFirst().orElse(null);
        if (current == null) return true;
        long tick = snap(viewStartTick + Math.max(0, Math.round((mouseX - KEY_WIDTH) / pixelsPerTick)));
        MidiPattern updated;
        if (resizing) {
            long duration = Math.max(GRID_TICKS, tick - originalStart);
            duration = Math.min(duration, pattern().lengthTicks() - originalStart);
            updated = pattern().resizeNote(activeNote, duration);
        } else {
            int gridBottom = Math.max(TOP + ROW_HEIGHT * 12, height - VELOCITY_HEIGHT - 24);
            int rows = Math.max(1, (gridBottom - TOP) / ROW_HEIGHT);
            int row = Math.max(0, Math.min(rows - 1, (int)((mouseY - TOP) / ROW_HEIGHT)));
            int pitch = Math.max(0, Math.min(127, lowestPitch + rows - 1 - row));
            long start = Math.max(0, Math.min(pattern().lengthTicks() - current.durationTicks(),
                    originalStart + tick - dragOriginTick));
            updated = pattern().moveNote(activeNote, start);
            MidiNote moved = updated.notes().stream().filter(n -> n.id().equals(activeNote)).findFirst().orElseThrow();
            updated = updated.withNotes(updated.notes().stream().map(n -> n.id().equals(activeNote)
                    ? n.withPitch(pitch) : n).toList());
        }
        dragPreview = updated;
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (event.button() == 0 && dragPreview != null) {
            if (!dragPreview.equals(state.get().midiPattern(patternId))) {
                history.execute(DawDocumentEditCommand.replaceMidiPattern(state, dragPreview));
            }
            dragPreview = null;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (mouseX < KEY_WIDTH) {
            lowestPitch = Math.max(0, Math.min(92, lowestPitch + (int)Math.signum(verticalAmount) * 3));
        } else {
            long anchor = viewStartTick + Math.max(0, Math.round((mouseX - KEY_WIDTH) / pixelsPerTick));
            pixelsPerTick = Math.max(0.018, Math.min(0.16, pixelsPerTick * (verticalAmount > 0 ? 1.2 : 0.833333)));
            viewStartTick = Math.max(0, anchor - Math.round((mouseX - KEY_WIDTH) / pixelsPerTick));
        }
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int keyCode = event.key();
        int modifiers = event.modifiers();
        if (keyCode == 90 && (modifiers & 2) != 0) { history.undo(); dragPreview = null; activeNote = null; return true; }
        if (keyCode == 89 && (modifiers & 2) != 0) { history.redo(); dragPreview = null; activeNote = null; return true; }
        if (keyCode == 261 && activeNote != null) {
            replace(pattern().removeNote(activeNote), "Delete MIDI note");
            activeNote = null;
            return true;
        }
        return super.keyPressed(event);
    }

    private MidiNote noteAt(double x, double y) {
        int rows = Math.max(1, (Math.max(TOP + ROW_HEIGHT * 12, height - VELOCITY_HEIGHT - 24) - TOP) / ROW_HEIGHT);
        int pitch = lowestPitch + rows - 1 - (int)((y - TOP) / ROW_HEIGHT);
        long tick = viewStartTick + Math.max(0, Math.round((x - KEY_WIDTH) / pixelsPerTick));
        return pattern().notes().stream().filter(n -> n.pitch() == pitch && tick >= n.startTick()
                && tick < n.endTick()).findFirst().orElse(null);
    }

    private MidiNote nearestNote(double x) {
        long tick = viewStartTick + Math.max(0, Math.round((x - KEY_WIDTH) / pixelsPerTick));
        return pattern().notes().stream().filter(n -> tick >= n.startTick() && tick <= n.endTick())
                .findFirst().orElse(null);
    }

    private void replace(MidiPattern updated, String description) {
        history.execute(DawDocumentEditCommand.replaceMidiPattern(state, updated));
    }
    private long snap(long tick) { return NoteGrid.snap(tick, GRID_TICKS, NoteGrid.SnapMode.NEAREST); }
    private static boolean isBlackKey(int pitch) { return java.util.Arrays.stream(BLACK_KEYS).anyMatch(k -> k == pitch % 12); }
    private static String noteName(int pitch) {
        String[] names = {"C","C#","D","D#","E","F","F#","G","G#","A","A#","B"};
        return names[Math.floorMod(pitch, 12)] + (pitch / 12 - 1);
    }

    @Override public void onClose() { onClose.accept(state.get()); this.minecraft.gui.setScreen(parent); }
    @Override public boolean isPauseScreen() { return false; }
}
