package com.danikcely.mrs.client;

import com.danikcely.mrs.core.history.CommandHistory;
import com.danikcely.mrs.core.history.DawDocumentEditCommand;
import com.danikcely.mrs.core.history.DawDocumentState;
import com.danikcely.mrs.core.project.DawDocument;
import com.danikcely.mrs.core.sequencer.StepPattern;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/** Interactive 16-step beat programming surface. */
public final class StepSequencerScreen extends Screen {
    private static final int STEPS = 16;
    private static final int LEFT = 24;
    private static final int TOP = 116;
    private static final int CELL_WIDTH = 34;
    private static final int CELL_GAP = 5;

    private final DawDocumentState state;
    private final UUID patternId;
    private final Screen parent;
    private final Consumer<DawDocument> onClose;
    private final CommandHistory history = new CommandHistory();
    private int selectedStep = -1;
    private String status = Component.translatable("ui.mrs.sequencer.status_hint").getString();

    public StepSequencerScreen(Screen parent, DawDocument initial, Consumer<DawDocument> onClose) {
        super(Component.translatable("ui.mrs.sequencer.title"));
        DawDocument document = initial;
        if (document.stepPatterns().isEmpty()) {
            document = document.addStepPattern(new StepPattern(UUID.randomUUID(), "Drum Pattern", STEPS, List.of()));
        }
        this.state = new DawDocumentState(document);
        this.patternId = document.stepPatterns().getFirst().id();
        this.parent = parent;
        this.onClose = onClose;
    }

    private StepPattern pattern() { return state.get().stepPattern(patternId); }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        super.extractRenderState(g);
        g.fill(0, 0, width, height, 0xFF101116);
        g.fill(0, 0, width, 42, 0xFF1A1C22);
        g.fill(0, 41, width, 43, 0xFFFF7A18);
        g.text(font, Component.translatable("ui.mrs.sequencer.breadcrumb"), 16, 15, 0xFFFF963F, true);
        g.text(font, pattern().name() + "   •   " + pattern().stepCount() + " STEPS", 20, 70, 0xFFE0E2E8, true);
        g.text(font, Component.translatable("ui.mrs.common.undo_redo"), width - 210, 70, 0xFF9297A3, false);

        StepPattern current = pattern();
        for (int step = 0; step < current.stepCount(); step++) {
            int x = LEFT + step * (CELL_WIDTH + CELL_GAP);
            if (x + CELL_WIDTH > width - 20) break;
            final int stepIndex = step;
            boolean active = current.isActive(stepIndex);
            int y = TOP;
            g.fill(x, y, x + CELL_WIDTH, y + 72,
                    active ? (step == selectedStep ? 0xFFFFB05C : 0xFFB85D22) : 0xFF292C35);
            g.outline(x, y, CELL_WIDTH, 72, step % 4 == 0 ? 0xFF777D8B : 0xFF444955);
            g.text(font, String.format("%02d", step + 1), x + 10, y + 8, 0xFFFFFFFF, true);
            int velocity = current.events().stream().filter(e -> e.stepIndex() == stepIndex)
                    .mapToInt(e -> e.velocity()).findFirst().orElse(0);
            if (velocity > 0) {
                int h = Math.max(3, velocity * 38 / 127);
                g.fill(x + 5, y + 64 - h, x + CELL_WIDTH - 5, y + 64, 0xFFFFD1A0);
            }
        }
        g.text(font, Component.translatable("ui.mrs.sequencer.active_steps", current.events().stream().filter(e -> e.isEnabled()).count()),
                20, TOP + 100, 0xFFB8BBC5, false);
        g.text(font, status, 12, height - 18, 0xFFB8BBC5, false);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        int step = stepAt(event.x(), event.y());
        if (step < 0 || step >= pattern().stepCount()) return super.mouseClicked(event, doubleClick);
        selectedStep = step;
        if (event.button() == 1) {
            replace(pattern().setStep(step, 0));
            status = Component.translatable("ui.mrs.sequencer.status.step_cleared", step + 1).getString();
        } else if (event.button() == 0) {
            replace(pattern().toggleStep(step));
            status = Component.translatable(pattern().isActive(step) ? "ui.mrs.sequencer.status.step_enabled" : "ui.mrs.sequencer.status.step_disabled", step + 1).getString();
        } else {
            return super.mouseClicked(event, doubleClick);
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        int step = stepAt(mouseX, mouseY);
        if (step >= 0 && step < pattern().stepCount()) {
            selectedStep = step;
            int current = pattern().events().stream().filter(e -> e.stepIndex() == step)
                    .mapToInt(e -> e.velocity()).findFirst().orElse(100);
            int next = Math.max(1, Math.min(127, current + (verticalAmount > 0 ? 5 : -5)));
            replace(pattern().setStep(step, next));
            status = Component.translatable("ui.mrs.sequencer.status.velocity", step + 1, next).getString();
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        int modifiers = event.modifiers();
        if (key == 90 && (modifiers & 2) != 0) { history.undo(); return true; }
        if (key == 89 && (modifiers & 2) != 0) { history.redo(); return true; }
        if (key == 261 && selectedStep >= 0) {
            replace(pattern().setStep(selectedStep, 0));
            return true;
        }
        if (key == 263 || key == 262) {
            selectedStep = Math.max(0, Math.min(pattern().stepCount() - 1,
                    selectedStep < 0 ? 0 : selectedStep + (key == 262 ? 1 : -1)));
            return true;
        }
        if ((key == 265 || key == 264) && selectedStep >= 0) {
            int velocity = pattern().events().stream().filter(e -> e.stepIndex() == selectedStep)
                    .mapToInt(e -> e.velocity()).findFirst().orElse(100);
            replace(pattern().setStep(selectedStep, Math.max(1, Math.min(127, velocity + (key == 265 ? 5 : -5)))));
            return true;
        }
        return super.keyPressed(event);
    }

    private void replace(StepPattern updated) {
        if (!updated.equals(pattern())) history.execute(DawDocumentEditCommand.replaceStepPattern(state, updated));
    }

    private int stepAt(double x, double y) {
        if (y < TOP || y >= TOP + 72) return -1;
        int step = (int)((x - LEFT) / (CELL_WIDTH + CELL_GAP));
        int within = (int)(x - LEFT) % (CELL_WIDTH + CELL_GAP);
        return within < CELL_WIDTH && x >= LEFT ? step : -1;
    }

    @Override public void onClose() { onClose.accept(state.get()); this.minecraft.gui.setScreen(parent); }
    @Override public boolean isPauseScreen() { return false; }
}
