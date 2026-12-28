package com.danikcely.mrs.client;

import com.danikcely.mrs.core.history.CommandHistory;
import com.danikcely.mrs.core.history.DawDocumentEditCommand;
import com.danikcely.mrs.core.history.DawDocumentState;
import com.danikcely.mrs.core.mixer.MixerChannel;
import com.danikcely.mrs.core.mixer.MixerEffect;
import com.danikcely.mrs.core.mixer.MixerState;
import com.danikcely.mrs.core.mixer.MixerSend;
import com.danikcely.mrs.core.project.DawDocument;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/** Interactive mixer control surface backed by the project's persistent mixer graph. */
public final class MixerScreen extends Screen {
    private static final int TOP = 100;
    private static final int ROW_HEIGHT = 62;
    private static final int LABEL_WIDTH = 116;
    private final DawDocumentState state;
    private final Screen parent;
    private final Consumer<DawDocument> onClose;
    private final CommandHistory history = new CommandHistory();
    private UUID selectedChannelId;
    private MixerEffect.Type selectedEffectType;
    private String status = "Select EQ / DLY / REV • +/- wet • [ ] parameter • B bypass • X remove";

    public MixerScreen(Screen parent, DawDocument initial, Consumer<DawDocument> onClose) {
        super(Component.literal("MRS Mixer"));
        this.state = new DawDocumentState(initial);
        this.parent = parent;
        this.onClose = onClose;
    }

    private MixerState mixer() { return state.get().mixerState(); }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        g.fill(0, 0, width, height, 0xFF101116);
        g.fill(0, 0, width, 42, 0xFF1A1C22);
        g.fill(0, 41, width, 43, 0xFFFF7A18);
        super.extractRenderState(g);
        g.text(font, "MRS  /  MIXER", 16, 15, 0xFFFF963F, true);
        g.fill(18, 52, 124, 84, 0xFFB85D22);
        g.text(font, "+ ADD CHANNEL", 27, 65, 0xFFFFFFFF, true);
        g.text(font, "MASTER + " + (mixer().channels().size() - 1) + " CHANNELS",
                20, 66, 0xFFE0E2E8, true);
        g.text(font, "CTRL+Z UNDO   CTRL+Y REDO", width - 210, 66, 0xFF9297A3, false);

        int index = 0;
        for (MixerChannel channel : mixer().channels()) {
            int y = TOP + index++ * ROW_HEIGHT;
            if (y + ROW_HEIGHT > height - 32) break;
            g.fill(16, y, width - 16, y + ROW_HEIGHT - 5, channel.id().equals(mixer().masterChannelId())
                    ? 0xFF29232A : 0xFF1B1E26);
            g.fill(16, y, 19, y + ROW_HEIGHT - 5, channel.id().equals(mixer().masterChannelId())
                    ? 0xFFFF963F : 0xFF555B68);
            g.text(font, channel.name(), 28, y + 9, 0xFFF0F1F4, true);
            drawEffectChip(g, channel, MixerEffect.Type.EQ, "EQ", 28, y);
            drawEffectChip(g, channel, MixerEffect.Type.DELAY, "DLY", 56, y);
            drawEffectChip(g, channel, MixerEffect.Type.REVERB, "REV", 92, y);
            g.text(font, String.format("VOL  %3.0f%%", channel.volume() * 100), LABEL_WIDTH, y + 8,
                    0xFFB8BBC5, false);
            int volumeX = LABEL_WIDTH;
            int volumeRight = Math.max(volumeX + 80, width - 300);
            g.fill(volumeX, y + 29, volumeRight, y + 39, 0xFF353A45);
            int fill = volumeX + (int)((volumeRight - volumeX) * channel.volume() / 2.0);
            g.fill(volumeX, y + 29, fill, y + 39, 0xFFFF812B);
            g.text(font, String.format("PAN %+.2f", channel.pan()), volumeRight + 14, y + 8, 0xFFB8BBC5, false);
            int panLeft = volumeRight + 14;
            int panRight = Math.max(panLeft + 55, width - 226);
            int center = (panLeft + panRight) / 2;
            g.fill(panLeft, y + 29, panRight, y + 39, 0xFF353A45);
            g.fill(center, y + 25, center + 2, y + 43, 0xFF777D8B);
            int knob = center + (int)(channel.pan() * (panRight - panLeft) / 2.0);
            g.fill(knob - 3, y + 24, knob + 4, y + 44, 0xFFFFA45C);
            boolean sendsToMaster = channel.sends().stream()
                    .anyMatch(send -> send.targetChannelId().equals(mixer().masterChannelId()));
            g.fill(width - 214, y + 9, width - 164, y + 48,
                    sendsToMaster ? 0xFFB87924 : 0xFF303640);
            g.text(font, "SEND", width - 207, y + 24, 0xFFFFFFFF, true);
            g.fill(width - 132, y + 9, width - 78, y + 48, channel.muted() ? 0xFF9B3F37 : 0xFF303640);
            g.text(font, channel.muted() ? "MUTED" : "MUTE", width - 124, y + 24, 0xFFFFFFFF, true);
            g.fill(width - 70, y + 9, width - 18, y + 48, channel.solo() ? 0xFFB87924 : 0xFF303640);
            g.text(font, channel.solo() ? "SOLO" : "SOLO", width - 62, y + 24, 0xFFFFFFFF, true);
        }
        g.text(font, status, 16, height - 18, 0xFFB8BBC5, false);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double x = event.x();
        double y = event.y();
        if (y >= 52 && y <= 84 && x >= 18 && x <= 124) {
            addChannel();
            return true;
        }
        if (y < TOP) return super.mouseClicked(event, doubleClick);
        int index = (int)((y - TOP) / ROW_HEIGHT);
        if (index < 0 || index >= mixer().channels().size()) return super.mouseClicked(event, doubleClick);
        MixerChannel channel = mixer().channels().get(index);
        if (event.button() == 1) {
            if (channel.id().equals(mixer().masterChannelId())) {
                status = "Master channel cannot be removed";
            } else {
                apply(mixer().removeChannel(channel.id()));
                status = "Removed " + channel.name();
            }
            return true;
        }
        if (event.button() != 0) return super.mouseClicked(event, doubleClick);
        if (y >= TOP + index * ROW_HEIGHT + 41 && y < TOP + index * ROW_HEIGHT + 57) {
            if (x >= 28 && x < 54) selectOrAddEffect(channel, MixerEffect.Type.EQ);
            else if (x >= 56 && x < 90) selectOrAddEffect(channel, MixerEffect.Type.DELAY);
            else if (x >= 92 && x < 124) selectOrAddEffect(channel, MixerEffect.Type.REVERB);
            return true;
        }

        int volumeLeft = LABEL_WIDTH;
        int volumeRight = Math.max(volumeLeft + 80, width - 300);
        int panLeft = volumeRight + 14;
        int panRight = Math.max(panLeft + 55, width - 226);
        if (x >= volumeLeft && x <= volumeRight) {
            double volume = Math.max(0.0, Math.min(2.0, (x - volumeLeft) / (volumeRight - volumeLeft) * 2.0));
            apply(mixer().replaceChannel(channel.withVolume(volume)));
            status = channel.name() + " volume " + Math.round(volume * 100) + "%";
        } else if (x >= panLeft && x <= panRight) {
            double pan = Math.max(-1.0, Math.min(1.0, (x - (panLeft + panRight) / 2.0) / ((panRight - panLeft) / 2.0)));
            apply(mixer().replaceChannel(channel.withPan(pan)));
            status = channel.name() + " pan " + String.format("%+.2f", pan);
        } else if (x >= width - 214 && x < width - 164) {
            if (channel.id().equals(mixer().masterChannelId())) {
                status = "Master cannot send to itself";
            } else {
                boolean exists = channel.sends().stream()
                        .anyMatch(send -> send.targetChannelId().equals(mixer().masterChannelId()));
                if (exists) {
                    apply(mixer().withoutSend(channel.id(), mixer().masterChannelId()));
                    status = channel.name() + " send to Master disabled";
                } else {
                    try {
                        apply(mixer().withSend(channel.id(),
                                new MixerSend(mixer().masterChannelId(), 0.5, false)));
                        status = channel.name() + " send to Master enabled at -6 dB";
                    } catch (IllegalArgumentException exception) {
                        status = "Send rejected: routing would create feedback";
                    }
                }
            }
        } else if (x >= width - 140 && x < width - 74) {
            apply(mixer().replaceChannel(channel.withMute(!channel.muted())));
            status = channel.name() + (channel.muted() ? " unmuted" : " muted");
        } else if (x >= width - 74) {
            apply(mixer().replaceChannel(channel.withSolo(!channel.solo())));
            status = channel.name() + (channel.solo() ? " solo off" : " solo on");
        }
        return true;
    }

    private void drawEffectChip(GuiGraphicsExtractor g, MixerChannel channel,
                                 MixerEffect.Type type, String label, int x, int y) {
        boolean active = channel.effects().stream().anyMatch(effect -> effect.type() == type && effect.enabled());
        boolean selected = channel.id().equals(selectedChannelId) && type == selectedEffectType;
        g.fill(x, y + 42, x + (label.equals("DLY") ? 32 : 24), y + 56,
                selected ? 0xFFFF963F : active ? 0xFF9A541F : 0xFF303640);
        g.text(font, label, x + 3, y + 45, active ? 0xFFFFFFFF : 0xFF9BA1AD, true);
    }

    private void selectOrAddEffect(MixerChannel channel, MixerEffect.Type type) {
        MixerEffect existing = channel.effects().stream().filter(effect -> effect.type() == type).findFirst().orElse(null);
        selectedChannelId = channel.id();
        selectedEffectType = type;
        if (existing == null) {
            MixerEffect effect = switch (type) {
                case EQ -> MixerEffect.eq(1200.0, 3.0, 0.65);
                case DELAY -> MixerEffect.delay(250.0, 0.35, 0.25);
                case REVERB -> MixerEffect.reverb(0.55, 0.22);
            };
            apply(mixer().replaceChannel(channel.withEffect(effect)));
            status = channel.name() + " / " + type.name() + " added and selected";
        } else {
            status = channel.name() + " / " + type.name() + " selected";
        }
    }

    private MixerEffect selectedEffect() {
        if (selectedChannelId == null || selectedEffectType == null) return null;
        try {
            return mixer().channel(selectedChannelId).effects().stream()
                    .filter(effect -> effect.type() == selectedEffectType).findFirst().orElse(null);
        } catch (IllegalArgumentException ignored) { return null; }
    }

    private void updateSelectedEffect(java.util.function.UnaryOperator<MixerEffect> update, String description) {
        MixerEffect current = selectedEffect();
        if (current == null) { status = "Select an effect chip first"; return; }
        try {
            MixerEffect updated = update.apply(current);
            apply(mixer().replaceChannel(mixer().channel(selectedChannelId).withEffect(updated)));
            status = selectedEffectType.name() + " / " + description;
        } catch (IllegalArgumentException exception) { status = "Parameter limit reached"; }
    }
    private void addChannel() {
        int number = mixer().channels().size();
        UUID id = UUID.randomUUID();
        MixerChannel channel = new MixerChannel(id, "Insert " + number, 1.0, 0.0,
                false, false, List.of());
        apply(mixer().addChannel(channel));
        status = "Added " + channel.name();
    }

    private void apply(MixerState updated) {
        if (!updated.equals(mixer())) history.execute(DawDocumentEditCommand.replaceMixerState(state, updated));
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        int modifiers = event.modifiers();
        if (key == 90 && (modifiers & 2) != 0) { history.undo(); status = "Undo"; return true; }
        if (key == 89 && (modifiers & 2) != 0) { history.redo(); status = "Redo"; return true; }
        if (key == 65) { addChannel(); return true; }
        return super.keyPressed(event);
    }

    @Override public void onClose() { onClose.accept(state.get()); this.minecraft.gui.setScreen(parent); }
    @Override public boolean isPauseScreen() { return false; }
}
