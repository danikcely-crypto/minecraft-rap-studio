package com.danikcely.mrs.client;

import com.danikcely.mrs.core.history.CommandHistory;
import com.danikcely.mrs.core.history.DawDocumentEditCommand;
import com.danikcely.mrs.core.history.DawDocumentState;
import com.danikcely.mrs.core.mixer.MixerChannel;
import com.danikcely.mrs.core.mixer.MixerEffect;
import com.danikcely.mrs.core.mixer.MixerEffectPresets;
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
    private UUID selectedSendChannelId;
    private UUID selectedSendTargetId;
    private String status = Component.translatable("ui.mrs.mixer.status_hint").getString();

    public MixerScreen(Screen parent, DawDocument initial, Consumer<DawDocument> onClose) {
        super(Component.translatable("ui.mrs.mixer.title"));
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
        g.text(font, Component.translatable("ui.mrs.mixer.breadcrumb"), 16, 15, 0xFFFF963F, true);
        g.fill(18, 52, 132, 84, 0xFFB85D22);
        g.text(font, Component.translatable("ui.mrs.mixer.add_channel"), 27, 65, 0xFFFFFFFF, true);
        g.fill(274, 52, 418, 84, 0xFF70401E);
        g.text(font, Component.translatable("ui.mrs.mixer.vocal_chain"), 284, 65, 0xFFFFFFFF, true);
        g.fill(430, 52, 570, 84, 0xFF4A4228);
        g.text(font, Component.translatable("ui.mrs.mixer.master_chain"), 440, 65, 0xFFFFFFFF, true);
        g.text(font, Component.translatable("ui.mrs.mixer.master_inserts", mixer().channels().size() - 1),
                146, 65, 0xFFE0E2E8, true);
        g.text(font, Component.translatable("ui.mrs.common.undo_redo"), Math.max(18, width - 210), 65, 0xFF9297A3, false);
        g.text(font, Component.translatable("ui.mrs.mixer.help"),
                18, 91, 0xFF858B98, false);

        int index = 0;
        for (MixerChannel channel : mixer().channels()) {
            int y = TOP + index++ * ROW_HEIGHT;
            if (y + ROW_HEIGHT > height - 32) break;
            boolean selected = channel.id().equals(selectedChannelId);
            g.fill(16, y, width - 16, y + ROW_HEIGHT - 5, selected ? 0xFF30313A
                    : channel.id().equals(mixer().masterChannelId()) ? 0xFF29232A : 0xFF1B1E26);
            g.fill(16, y, 20, y + ROW_HEIGHT - 5, selected ? 0xFFFFB05C
                    : channel.id().equals(mixer().masterChannelId()) ? 0xFFFF963F : 0xFF555B68);
            if (selected) g.outline(16, y, width - 32, ROW_HEIGHT - 5, 0xFFB87924);
            g.text(font, channel.name(), 28, y + 9, 0xFFF0F1F4, true);
            drawEffectChip(g, channel, MixerEffect.Type.EQ, "EQ", 28, y);
            drawEffectChip(g, channel, MixerEffect.Type.DELAY, "DLY", 56, y);
            drawEffectChip(g, channel, MixerEffect.Type.REVERB, "REV", 92, y);
            drawEffectChip(g, channel, MixerEffect.Type.CHORUS, "CHO", 128, y);
            drawEffectChip(g, channel, MixerEffect.Type.TREMOLO, "TRM", 164, y);
            drawEffectChip(g, channel, MixerEffect.Type.STEREO_WIDTH, "WID", 200, y);
            drawEffectChip(g, channel, MixerEffect.Type.AUTO_PAN, "PAN", 236, y);
            drawEffectChip(g, channel, MixerEffect.Type.LIMITER, "TPL", 272, y);
            drawEffectChip(g, channel, MixerEffect.Type.DC_BLOCKER, "DCK", 308, y);
            drawEffectChip(g, channel, MixerEffect.Type.COMPRESSOR, "CMP", 344, y);
            drawEffectChip(g, channel, MixerEffect.Type.GATE, "GAT", 380, y);
            drawEffectChip(g, channel, MixerEffect.Type.BIT_CRUSHER, "BIT", 416, y);
            drawEffectChip(g, channel, MixerEffect.Type.SATURATION, "SAT", 452, y);
            drawEffectChip(g, channel, MixerEffect.Type.DE_ESSER, "DSR", 488, y);
            drawEffectChip(g, channel, MixerEffect.Type.HIGH_PASS, "HPF", 524, y);
            drawEffectChip(g, channel, MixerEffect.Type.LOW_SHELF, "LFS", 560, y);
            drawEffectChip(g, channel, MixerEffect.Type.HIGH_SHELF, "HFS", 596, y);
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
            g.text(font, Component.translatable("ui.mrs.mixer.send_count", channel.sends().size()), width - 207, y + 24, 0xFFFFFFFF, true);
            g.fill(width - 132, y + 9, width - 78, y + 48, channel.muted() ? 0xFF9B3F37 : 0xFF303640);
            g.text(font, Component.translatable(channel.muted() ? "ui.mrs.mixer.muted" : "ui.mrs.mixer.mute"), width - 124, y + 24, 0xFFFFFFFF, true);
            g.fill(width - 70, y + 9, width - 18, y + 48, channel.solo() ? 0xFFB87924 : 0xFF303640);
            g.text(font, Component.translatable("ui.mrs.mixer.solo"), width - 62, y + 24, 0xFFFFFFFF, true);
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
        if (y >= 52 && y <= 84 && x >= 274 && x <= 418) {
            addVocalChain();
            return true;
        }
        if (y >= 52 && y <= 84 && x >= 430 && x <= 570) {
            addMasterChain();
            return true;
        }
        if (y < TOP) return super.mouseClicked(event, doubleClick);
        int index = (int)((y - TOP) / ROW_HEIGHT);
        if (index < 0 || index >= mixer().channels().size()) return super.mouseClicked(event, doubleClick);
        MixerChannel channel = mixer().channels().get(index);
        if (event.button() == 1) {
            if (channel.id().equals(mixer().masterChannelId())) {
                status = Component.translatable("ui.mrs.mixer.status.master_remove").getString();
            } else {
                apply(mixer().removeChannel(channel.id()));
                status = Component.translatable("ui.mrs.mixer.status.removed_channel", channel.name()).getString();
            }
            return true;
        }
        if (event.button() != 0) return super.mouseClicked(event, doubleClick);
        if (x < LABEL_WIDTH && y < TOP + index * ROW_HEIGHT + 40) {
            selectedChannelId = channel.id();
            selectedEffectType = null;
            selectedSendChannelId = null;
            selectedSendTargetId = null;
            status = Component.translatable("ui.mrs.mixer.status.selected_channel", channel.name()).getString();
            return true;
        }
        if (y >= TOP + index * ROW_HEIGHT + 41 && y < TOP + index * ROW_HEIGHT + 57) {
            if (x >= 28 && x < 54) selectOrAddEffect(channel, MixerEffect.Type.EQ);
            else if (x >= 56 && x < 90) selectOrAddEffect(channel, MixerEffect.Type.DELAY);
            else if (x >= 92 && x < 124) selectOrAddEffect(channel, MixerEffect.Type.REVERB);
            else if (x >= 128 && x < 160) selectOrAddEffect(channel, MixerEffect.Type.CHORUS);
            else if (x >= 164 && x < 196) selectOrAddEffect(channel, MixerEffect.Type.TREMOLO);
            else if (x >= 200 && x < 232) selectOrAddEffect(channel, MixerEffect.Type.STEREO_WIDTH);
            else if (x >= 236 && x < 268) selectOrAddEffect(channel, MixerEffect.Type.AUTO_PAN);
            else if (x >= 272 && x < 304) selectOrAddEffect(channel, MixerEffect.Type.LIMITER);
            else if (x >= 308 && x < 340) selectOrAddEffect(channel, MixerEffect.Type.DC_BLOCKER);
            else if (x >= 344 && x < 376) selectOrAddEffect(channel, MixerEffect.Type.COMPRESSOR);
            else if (x >= 380 && x < 412) selectOrAddEffect(channel, MixerEffect.Type.GATE);
            else if (x >= 416 && x < 448) selectOrAddEffect(channel, MixerEffect.Type.BIT_CRUSHER);
            else if (x >= 452 && x < 484) selectOrAddEffect(channel, MixerEffect.Type.SATURATION);
            else if (x >= 488 && x < 520) selectOrAddEffect(channel, MixerEffect.Type.DE_ESSER);
            else if (x >= 524 && x < 556) selectOrAddEffect(channel, MixerEffect.Type.HIGH_PASS);
            else if (x >= 560 && x < 592) selectOrAddEffect(channel, MixerEffect.Type.LOW_SHELF);
            else if (x >= 596 && x < 628) selectOrAddEffect(channel, MixerEffect.Type.HIGH_SHELF);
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
            selectedChannelId = null;
            selectedEffectType = null;
            selectedSendChannelId = null;
            selectedSendTargetId = null;
            if (channel.id().equals(mixer().masterChannelId())) {
                status = Component.translatable("ui.mrs.mixer.status.master_send").getString();
            } else if (channel.sends().isEmpty()) {
                MixerSend send = new MixerSend(mixer().masterChannelId(), 0.5, false);
                try {
                    apply(mixer().withSend(channel.id(), send));
                    selectedSendChannelId = channel.id();
                    selectedSendTargetId = send.targetChannelId();
                    status = Component.translatable("ui.mrs.mixer.status.send_selected").getString();
                } catch (IllegalArgumentException exception) { status = Component.translatable("ui.mrs.mixer.status.send_feedback").getString(); }
            } else {
                MixerSend send = channel.sends().get(0);
                selectedSendChannelId = channel.id();
                selectedSendTargetId = send.targetChannelId();
                status = describeSend(send);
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
        selectedSendChannelId = null;
        selectedSendTargetId = null;
        if (existing == null) {
            MixerEffect effect = switch (type) {
                case EQ -> MixerEffect.eq(1200.0, 3.0, 0.65);
                case LOW_SHELF -> MixerEffect.lowShelf(180.0, 0.0, 1.0, 1.0);
                case HIGH_SHELF -> MixerEffect.highShelf(9000.0, 0.0, 1.0, 1.0);
                case DELAY -> MixerEffect.delay(250.0, 0.35, 0.25);
                case REVERB -> MixerEffect.reverb(0.55, 0.22);
                case CHORUS -> MixerEffect.chorus(0.8, 0.65, 0.3);
                case TREMOLO -> MixerEffect.tremolo(4.0, 0.5, 0.7);
                case STEREO_WIDTH -> MixerEffect.stereoWidth(0.5, 1.0);
                case AUTO_PAN -> MixerEffect.autoPan(0.8, 0.75, 1.0);
                case LIMITER -> MixerEffect.limiter(-1.0, 80.0, 1.0);
                case DC_BLOCKER -> MixerEffect.dcBlocker(20.0, 1.0);
                case COMPRESSOR -> MixerEffect.compressor(-12.0, 4.0, 120.0, 1.0);
                case GATE -> MixerEffect.gate(-42.0, 6.0, 5.0, 120.0, 1.0);
                case BIT_CRUSHER -> MixerEffect.bitCrusher(12, 2, 0.0, 1.0);
                case SATURATION -> MixerEffect.saturation(6.0, 0.0, 0.0, 1.0);
                case DE_ESSER -> MixerEffect.deEsser(6500.0, -30.0, 12.0, 80.0, 1.0);
                case HIGH_PASS -> MixerEffect.highPass(100.0, 1.0);
            };
            apply(mixer().replaceChannel(channel.withEffect(effect)));
            status = describeEffect(effect);
        } else {
            status = describeEffect(existing);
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
        if (current == null) { status = Component.translatable("ui.mrs.mixer.status.select_effect").getString(); return; }
        try {
            MixerEffect updated = update.apply(current);
            apply(mixer().replaceChannel(mixer().channel(selectedChannelId).replaceEffect(updated)));
            status = describeEffect(updated) + " • " + description;
        } catch (IllegalArgumentException exception) { status = Component.translatable("ui.mrs.mixer.status.parameter_limit").getString(); }
    }
    private String describeEffect(MixerEffect effect) {
        String parameters = switch (effect.type()) {
            case EQ -> String.format(" %.0fHz %+.1fdB Q %.2f", effect.frequencyHz(), effect.gainDb(), effect.eqQ());
            case LOW_SHELF, HIGH_SHELF -> String.format(" %.0fHz %+.1fdB slope %.2f", effect.frequencyHz(), effect.gainDb(), effect.shelfSlope());
            case DELAY -> String.format(" %.0fms fb %.2f", effect.delayMs(), effect.feedback());
            case REVERB -> String.format(" room %.2f", effect.roomSize());
            case CHORUS, TREMOLO -> String.format(" %.1fHz depth %.2f", effect.frequencyHz(), effect.roomSize());
            case STEREO_WIDTH -> String.format(" width %.2f", effect.roomSize() * 2.0);
            case AUTO_PAN -> String.format(" %.1fHz depth %.2f", effect.frequencyHz(), effect.roomSize());
            case LIMITER -> String.format(" TP ceiling %.1fdB look %.2fms release %.0fms", effect.gainDb(), effect.limiterLookAheadMs(), effect.delayMs());
            case DC_BLOCKER -> String.format(" cutoff %.1fHz", effect.frequencyHz());
            case COMPRESSOR -> String.format(" threshold %.1fdB ratio %.1f:1 attack %.1fms release %.0fms", effect.gainDb(), 1.0 + effect.feedback() * 19.0, effect.compressorAttackMs(), effect.delayMs());
            case GATE -> String.format(" threshold %.1fdB hyst %.1fdB attack %.1fms release %.0fms", effect.gateThresholdDb(), effect.gateHysteresisDb(), effect.gateAttackMs(), effect.gateReleaseMs());
            case BIT_CRUSHER -> String.format(" %dbit hold x%d output %+.1fdB", effect.bitCrusherBitDepth(), effect.bitCrusherDownsampleFactor(), effect.gainDb());
            case SATURATION -> String.format(" drive %.1fdB bias %+.2f output %+.1fdB", effect.saturationDriveDb(), effect.saturationBias(), effect.saturationOutputDb());
            case DE_ESSER -> String.format(" freq %.0fHz threshold %.1fdB reduction %.1fdB release %.0fms", effect.frequencyHz(), effect.deEsserThresholdDb(), effect.deEsserReductionDb(), effect.deEsserReleaseMs());
            case HIGH_PASS -> String.format(" cutoff %.0fHz", effect.frequencyHz());
        };
        return Component.translatable("ui.mrs.mixer.effect." + effect.type().name().toLowerCase(java.util.Locale.ROOT)).getString()
                + parameters + " wet " + Math.round(effect.wet() * 100) + "%"
                + (effect.enabled() ? " ON" : " BYPASSED");
    }
    private void adjustSelectedEffect(int key) {
        MixerEffect effect = selectedEffect();
        if (effect == null) { status = Component.translatable("ui.mrs.mixer.status.select_effect").getString(); return; }
        double direction = (key == 61 || key == 93 || key == 46) ? 1.0 : -1.0;
        if (key == 61 || key == 45) {
            double wet = Math.max(0.0, Math.min(1.0, effect.wet() + direction * 0.05));
            updateSelectedEffect(value -> value.withWet(wet), "wet " + Math.round(wet * 100) + "%");
        } else if (key == 91 || key == 93) {
            switch (effect.type()) {
                case EQ, LOW_SHELF, HIGH_SHELF -> updateSelectedEffect(value -> value.withFrequencyHz(Math.max(20.0, Math.min(20000.0, value.frequencyHz() * (direction > 0 ? 1.25 : 0.8)))), "frequency adjusted");
                case DELAY -> updateSelectedEffect(value -> value.withDelayMs(Math.max(1.0, Math.min(2000.0, value.delayMs() + direction * 10.0))), "time adjusted");
                case REVERB -> updateSelectedEffect(value -> value.withRoomSize(Math.max(0.0, Math.min(1.0, value.roomSize() + direction * 0.05))), "room size adjusted");
                case CHORUS, TREMOLO, AUTO_PAN -> updateSelectedEffect(value -> value.withFrequencyHz(Math.max(0.05, Math.min(12.0, value.frequencyHz() + direction * 0.1))), "rate adjusted");
                case STEREO_WIDTH -> updateSelectedEffect(value -> value.withRoomSize(Math.max(0.0, Math.min(1.0, value.roomSize() + direction * 0.05))), "width adjusted");
                case LIMITER -> updateSelectedEffect(value -> value.withDelayMs(Math.max(1.0, Math.min(1000.0, value.delayMs() + direction * 10.0))), "release adjusted");
                case DC_BLOCKER -> updateSelectedEffect(value -> value.withFrequencyHz(Math.max(20.0, Math.min(20000.0, value.frequencyHz() * (direction > 0 ? 1.25 : 0.8)))), "cutoff adjusted");
                case COMPRESSOR -> updateSelectedEffect(value -> value.withDelayMs(Math.max(1.0, Math.min(1000.0, value.delayMs() + direction * 10.0))), "release adjusted");
                case GATE -> updateSelectedEffect(value -> value.withGateAttackMs(Math.max(0.1, Math.min(200.0, value.gateAttackMs() + direction))), "attack adjusted");
                case BIT_CRUSHER -> updateSelectedEffect(value -> value.withBitCrusherBitDepth(Math.max(4, Math.min(24, value.bitCrusherBitDepth() + (int) direction))), "bit depth adjusted");
                case SATURATION -> updateSelectedEffect(value -> value.withSaturationDriveDb(Math.max(0.0, Math.min(24.0, value.saturationDriveDb() + direction))), "drive adjusted");
                case DE_ESSER -> updateSelectedEffect(value -> value.withDeEsserFrequencyHz(Math.max(2500.0, Math.min(12000.0, value.frequencyHz() + direction * 100.0))), "split frequency adjusted");
                case HIGH_PASS -> updateSelectedEffect(value -> value.withFrequencyHz(Math.max(20.0, Math.min(20000.0, value.frequencyHz() * (direction > 0 ? 1.2 : 1.0 / 1.2)))), "cutoff adjusted");
            }
        } else if (key == 44 || key == 46) {
            switch (effect.type()) {
                case EQ, LOW_SHELF, HIGH_SHELF -> { double gain = Math.max(-24.0, Math.min(24.0, effect.gainDb() + direction)); updateSelectedEffect(value -> value.withGainDb(gain), "gain " + String.format("%+.0f dB", gain)); }
                case DELAY -> updateSelectedEffect(value -> value.withFeedback(Math.max(0.0, Math.min(0.95, value.feedback() + direction * 0.05))), "feedback adjusted");
                case REVERB -> updateSelectedEffect(value -> value.withWet(Math.max(0.0, Math.min(1.0, value.wet() + direction * 0.05))), "wet adjusted");
                case CHORUS, TREMOLO, STEREO_WIDTH, AUTO_PAN -> updateSelectedEffect(value -> value.withRoomSize(Math.max(0.0, Math.min(1.0, value.roomSize() + direction * 0.05))), "depth/width adjusted");
                case LIMITER -> updateSelectedEffect(value -> value.withGainDb(Math.max(-24.0, Math.min(0.0, value.gainDb() + direction))), "ceiling adjusted");
                case DC_BLOCKER -> updateSelectedEffect(value -> value.withWet(Math.max(0.0, Math.min(1.0, value.wet() + direction * 0.05))), "wet adjusted");
                case COMPRESSOR -> updateSelectedEffect(value -> value.withGainDb(Math.max(-24.0, Math.min(0.0, value.gainDb() + direction))), "threshold adjusted");
                case GATE -> updateSelectedEffect(value -> value.withGateThresholdDb(Math.max(-80.0, Math.min(0.0, value.gateThresholdDb() + direction))), "threshold adjusted");
                case BIT_CRUSHER -> updateSelectedEffect(value -> value.withBitCrusherDownsampleFactor(Math.max(1, Math.min(64, value.bitCrusherDownsampleFactor() + (int) direction))), "hold factor adjusted");
                case SATURATION -> updateSelectedEffect(value -> value.withSaturationBias(Math.max(-0.5, Math.min(0.5, value.saturationBias() + direction * 0.05))), "bias adjusted");
                case DE_ESSER -> updateSelectedEffect(value -> value.withDeEsserReductionDb(Math.max(0.0, Math.min(24.0, value.deEsserReductionDb() + direction))), "reduction adjusted");
            }
        } else if (key == 59 || key == 222) {
            double stepDirection = key == 222 ? 1.0 : -1.0;
            if (effect.type() == MixerEffect.Type.COMPRESSOR) {
                double ratio = Math.max(1.0, Math.min(20.0, 1.0 + effect.feedback() * 19.0 + stepDirection));
                updateSelectedEffect(value -> value.withFeedback((ratio - 1.0) / 19.0), "ratio " + String.format("%.1f:1", ratio));
            } else if (effect.type() == MixerEffect.Type.GATE) {
                double release = Math.max(1.0, Math.min(2000.0, effect.gateReleaseMs() + stepDirection * 10.0));
                updateSelectedEffect(value -> value.withGateReleaseMs(release), "release " + String.format("%.0fms", release));
            } else if (effect.type() == MixerEffect.Type.SATURATION) {
                double output = Math.max(-24.0, Math.min(24.0, effect.saturationOutputDb() + stepDirection));
                updateSelectedEffect(value -> value.withSaturationOutputDb(output), "output " + String.format("%+.0fdB", output));
            } else if (effect.type() == MixerEffect.Type.BIT_CRUSHER) {
                double output = Math.max(-24.0, Math.min(24.0, effect.gainDb() + stepDirection));
                updateSelectedEffect(value -> value.withBitCrusherOutputDb(output), "output " + String.format("%+.0fdB", output));
            } else if (effect.type() == MixerEffect.Type.DE_ESSER) {
                double threshold = Math.max(-48.0, Math.min(0.0, effect.deEsserThresholdDb() + stepDirection));
                updateSelectedEffect(value -> value.withDeEsserThresholdDb(threshold), "threshold " + String.format("%.0fdB", threshold));
            }
        } else if (key == 74 || key == 75) {
            double qDirection = key == 75 ? 1.0 : -1.0;
            if (effect.type() == MixerEffect.Type.EQ) {
                double q = Math.max(0.25, Math.min(2.0, effect.eqQ() * (qDirection > 0 ? 1.15 : 1.0 / 1.15)));
                updateSelectedEffect(value -> value.withEqQ(q), "Q " + String.format("%.2f", q));
            } else if (effect.type() == MixerEffect.Type.LOW_SHELF || effect.type() == MixerEffect.Type.HIGH_SHELF) {
                double slope = Math.max(0.25, Math.min(1.0, effect.shelfSlope() * (qDirection > 0 ? 1.1 : 1.0 / 1.1)));
                updateSelectedEffect(value -> value.withShelfSlope(slope), "slope " + String.format("%.2f", slope));
            } else if (effect.type() == MixerEffect.Type.GATE) {
                double hysteresis = Math.max(0.0, Math.min(24.0, effect.gateHysteresisDb() + qDirection));
                updateSelectedEffect(value -> value.withGateHysteresisDb(hysteresis), "hysteresis " + String.format("%.0fdB", hysteresis));
            } else if (effect.type() == MixerEffect.Type.DE_ESSER) {
                double release = Math.max(5.0, Math.min(500.0, effect.deEsserReleaseMs() + qDirection * 10.0));
                updateSelectedEffect(value -> value.withDeEsserReleaseMs(release), "release " + String.format("%.0fms", release));
            } else if (effect.type() == MixerEffect.Type.COMPRESSOR) {
                double attack = Math.max(0.1, Math.min(1000.0,
                        effect.compressorAttackMs() * (qDirection > 0 ? 1.2 : 1.0 / 1.2)));
                updateSelectedEffect(value -> value.withCompressorAttackMs(attack),
                        "attack " + String.format("%.1fms", attack));
            } else if (effect.type() == MixerEffect.Type.LIMITER) {
                double lookAhead = Math.max(0.1, Math.min(10.0,
                        effect.limiterLookAheadMs() * (qDirection > 0 ? 1.25 : 0.8)));
                updateSelectedEffect(value -> value.withLimiterLookAheadMs(lookAhead),
                        "look-ahead " + String.format("%.2fms", lookAhead));
            }
        }
    }

    private void toggleSelectedEffectEnabled() {
        MixerEffect effect = selectedEffect();
        if (effect == null) { status = Component.translatable("ui.mrs.mixer.status.select_effect").getString(); return; }
        updateSelectedEffect(value -> value.withEnabled(!value.enabled()), effect.enabled() ? "bypassed" : "enabled");
    }

    private void removeSelectedEffect() {
        MixerEffect effect = selectedEffect();
        if (effect == null) { status = Component.translatable("ui.mrs.mixer.status.select_effect").getString(); return; }
        apply(mixer().replaceChannel(mixer().channel(selectedChannelId).withoutEffect(effect.id())));
        status = selectedEffectType.name() + " removed";
        selectedEffectType = null;
    }

    private void moveSelectedEffect(int direction) {
        MixerEffect effect = selectedEffect();
        if (effect == null) { status = Component.translatable("ui.mrs.mixer.status.select_effect").getString(); return; }
        MixerChannel channel = mixer().channel(selectedChannelId);
        int index = channel.effects().indexOf(effect);
        int target = Math.max(0, Math.min(channel.effects().size() - 1, index + direction));
        if (target == index) { status = Component.translatable("ui.mrs.mixer.status.effect_boundary").getString(); return; }
        apply(mixer().replaceChannel(channel.moveEffect(effect.id(), target)));
        status = Component.translatable("ui.mrs.mixer.status.effect_moved", target + 1).getString();
    }
    private MixerSend selectedSend() {
        if (selectedSendChannelId == null || selectedSendTargetId == null) return null;
        try {
            return mixer().channel(selectedSendChannelId).sends().stream()
                    .filter(send -> send.targetChannelId().equals(selectedSendTargetId)).findFirst().orElse(null);
        } catch (IllegalArgumentException ignored) { return null; }
    }

    private String describeSend(MixerSend send) {
        String target = mixer().channel(send.targetChannelId()).name();
        return "SEND " + target + " " + Math.round(send.level() * 100) + "% "
                + (send.preFader() ? "PRE" : "POST") + " • +/- level • S pre/post • T target • R remove";
    }

    private void adjustSelectedSend(double delta) {
        MixerSend send = selectedSend();
        if (send == null) { status = Component.translatable("ui.mrs.mixer.status.select_send").getString(); return; }
        double level = Math.max(0.0, Math.min(1.0, send.level() + delta));
        MixerSend updated = send.withLevel(level);
        apply(mixer().withSend(selectedSendChannelId, updated));
        status = describeSend(updated);
    }

    private void toggleSelectedSendMode() {
        MixerSend send = selectedSend();
        if (send == null) { status = Component.translatable("ui.mrs.mixer.status.select_send").getString(); return; }
        MixerSend updated = send.withPreFader(!send.preFader());
        apply(mixer().withSend(selectedSendChannelId, updated));
        status = describeSend(updated);
    }

    private void cycleSelectedSendTarget() {
        MixerSend send = selectedSend();
        if (send == null) { status = Component.translatable("ui.mrs.mixer.status.select_send").getString(); return; }
        MixerChannel source = mixer().channel(selectedSendChannelId);
        List<MixerChannel> candidates = mixer().channels().stream()
                .filter(candidate -> !candidate.id().equals(selectedSendChannelId))
                .filter(candidate -> source.sends().stream().noneMatch(other ->
                        !other.targetChannelId().equals(send.targetChannelId())
                                && other.targetChannelId().equals(candidate.id())))
                .toList();
        if (candidates.size() <= 1) { status = Component.translatable("ui.mrs.mixer.status.no_send_targets").getString(); return; }
        int current = 0;
        for (int i = 0; i < candidates.size(); i++) {
            if (candidates.get(i).id().equals(send.targetChannelId())) { current = i; break; }
        }
        UUID nextTarget = candidates.get((current + 1) % candidates.size()).id();
        try {
            MixerState updated = mixer().withoutSend(selectedSendChannelId, send.targetChannelId())
                    .withSend(selectedSendChannelId, new MixerSend(nextTarget, send.level(), send.preFader()));
            apply(updated);
            selectedSendTargetId = nextTarget;
            status = describeSend(selectedSend());
        } catch (IllegalArgumentException exception) { status = Component.translatable("ui.mrs.mixer.status.target_feedback").getString(); }
    }

    private void removeSelectedSend() {
        MixerSend send = selectedSend();
        if (send == null) { status = Component.translatable("ui.mrs.mixer.status.select_send").getString(); return; }
        apply(mixer().withoutSend(selectedSendChannelId, send.targetChannelId()));
        status = Component.translatable("ui.mrs.mixer.status.send_removed").getString();
        selectedSendTargetId = null;
    }
    private void addVocalChain() {
        if (selectedChannelId == null) {
            status = Component.translatable("ui.mrs.mixer.status.vocal_chain_select").getString();
            return;
        }
        MixerChannel selected = mixer().channels().stream()
                .filter(channel -> channel.id().equals(selectedChannelId)).findFirst().orElse(null);
        if (selected == null) {
            selectedChannelId = null;
            status = Component.translatable("ui.mrs.mixer.status.vocal_chain_select").getString();
            return;
        }
        if (selected.id().equals(mixer().masterChannelId())) {
            status = Component.translatable("ui.mrs.mixer.status.vocal_chain_insert_only").getString();
            return;
        }
        MixerChannel updated = MixerEffectPresets.addVocalChain(selected);
        int added = updated.effects().size() - selected.effects().size();
        if (added == 0) {
            status = Component.translatable("ui.mrs.mixer.status.vocal_chain_exists").getString();
            return;
        }
        apply(mixer().replaceChannel(updated));
        status = Component.translatable("ui.mrs.mixer.status.vocal_chain_added", added).getString();
    }

    private void addMasterChain() {
        MixerChannel master = mixer().channel(mixer().masterChannelId());
        MixerChannel updated = MixerEffectPresets.addMasterChain(master);
        int added = updated.effects().size() - master.effects().size();
        if (added == 0) {
            status = Component.translatable("ui.mrs.mixer.status.master_chain_exists").getString();
            return;
        }
        apply(mixer().replaceChannel(updated));
        selectedChannelId = master.id();
        selectedEffectType = MixerEffect.Type.COMPRESSOR;
        selectedSendChannelId = null;
        selectedSendTargetId = null;
        status = Component.translatable("ui.mrs.mixer.status.master_chain_added", added).getString();
    }

    private void addChannel() {
        int number = mixer().channels().size();
        UUID id = UUID.randomUUID();
        MixerChannel channel = new MixerChannel(id, "Insert " + number, 1.0, 0.0,
                false, false, List.of());
        apply(mixer().addChannel(channel));
        status = Component.translatable("ui.mrs.mixer.status.added_channel", channel.name()).getString();
    }

    private void apply(MixerState updated) {
        if (!updated.equals(mixer())) history.execute(DawDocumentEditCommand.replaceMixerState(state, updated));
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        int modifiers = event.modifiers();
        if (key == 90 && (modifiers & 2) != 0) { history.undo(); status = Component.translatable("ui.mrs.common.undo").getString(); return true; }
        if (key == 89 && (modifiers & 2) != 0) { history.redo(); status = Component.translatable("ui.mrs.common.redo").getString(); return true; }
        if (key == 65) { addChannel(); return true; }
        if (key == 86) { addVocalChain(); return true; }
        if (key == 77) { addMasterChain(); return true; }
        if (key == 66) { toggleSelectedEffectEnabled(); return true; }
        if (key == 88) { removeSelectedEffect(); return true; }
        if (key == 83) { toggleSelectedSendMode(); return true; }
        if (key == 84) { cycleSelectedSendTarget(); return true; }
        if (key == 82) { removeSelectedSend(); return true; }
        if ((key == 61 || key == 45) && selectedSend() != null) { adjustSelectedSend(key == 61 ? 0.05 : -0.05); return true; }
        if (key == 61 || key == 45 || key == 91 || key == 93 || key == 44 || key == 46) { adjustSelectedEffect(key); return true; }
        if (key == 265) { moveSelectedEffect(-1); return true; }
        if (key == 264) { moveSelectedEffect(1); return true; }
        return super.keyPressed(event);
    }

    @Override public void onClose() { onClose.accept(state.get()); this.minecraft.gui.setScreen(parent); }
    @Override public boolean isPauseScreen() { return false; }
}
