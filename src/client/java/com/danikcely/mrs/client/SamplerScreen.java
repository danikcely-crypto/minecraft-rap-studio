package com.danikcely.mrs.client;

import com.danikcely.mrs.core.history.CommandHistory;
import com.danikcely.mrs.core.history.DawDocumentEditCommand;
import com.danikcely.mrs.core.history.DawDocumentState;
import com.danikcely.mrs.core.persistence.ProjectArchive;
import com.danikcely.mrs.core.project.DawDocument;
import com.danikcely.mrs.core.sampler.AdsrEnvelope;
import com.danikcely.mrs.core.sampler.SampleAsset;
import com.danikcely.mrs.core.sampler.SampleImporter;
import com.danikcely.mrs.core.sampler.SamplePreviewPlayer;
import com.danikcely.mrs.core.sampler.SampleRegion;
import com.danikcely.mrs.core.sampler.SampleWaveformAnalyzer;
import com.danikcely.mrs.core.sampler.SamplerInstrument;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.awt.FileDialog;
import java.awt.Frame;
import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/** Project-backed sample library and first sampler-instrument authoring screen. */
public final class SamplerScreen extends Screen {
    private static final int LIST_TOP = 136;
    private static final int ROW_HEIGHT = 34;
    private final Screen parent;
    private final Consumer<DawDocument> onClose;
    private final DawDocumentState state;
    private final CommandHistory history = new CommandHistory();
    private final SamplePreviewPlayer previewPlayer = new SamplePreviewPlayer();
    private final Path projectDirectory;
    private UUID selectedAssetId;
    private UUID selectedInstrumentId;
    private int envelopePreset;
    private volatile SampleWaveformAnalyzer.Waveform waveform;
    private volatile UUID waveformAssetId;
    private volatile String waveformStatus = Component.translatable("ui.mrs.sampler.waveform_hint").getString();
    private String status = Component.translatable("ui.mrs.sampler.status_hint").getString();

    public SamplerScreen(Screen parent, DawDocument initial, Consumer<DawDocument> onClose, Path projectDirectory) {
        super(Component.translatable("ui.mrs.sampler.title"));
        this.parent = parent;
        this.onClose = onClose;
        this.state = new DawDocumentState(initial);
        this.projectDirectory = projectDirectory.toAbsolutePath().normalize();
        if (!initial.sampleLibrary().assets().isEmpty())
            selectedAssetId = initial.sampleLibrary().assets().getFirst().id();
        if (!initial.sampleLibrary().instruments().isEmpty())
            selectedInstrumentId = initial.sampleLibrary().instruments().getFirst().id();
    }

    @Override
    protected void init() {
        int margin = 18;
        int gap = 8;
        int buttonWidth = Math.max(72, (width - margin * 2 - gap * 2) / 3);
        addSamplerButton("IMPORT SAMPLE", 0, 0, buttonWidth, button -> importSample());
        addSamplerButton("CREATE INSTRUMENT", 1, 0, buttonWidth, button -> createInstrument());
        addSamplerButton("PREVIEW", 2, 0, buttonWidth, button -> previewSelected());
        addSamplerButton("SAVE PROJECT", 0, 1, buttonWidth, button -> saveProject());
        addSamplerButton("ADSR", 1, 1, buttonWidth, button -> cycleEnvelope());
        addRenderableWidget(Button.builder(Component.translatable("ui.mrs.button.close"), button -> onClose())
                .bounds(width - 92, height - 30, 80, 20).build());
    }

    private void addSamplerButton(String label, int column, int row, int buttonWidth,
                                  java.util.function.Consumer<Button> action) {
        int x = 18 + column * (buttonWidth + 8);
        int y = 52 + row * 26;
        addRenderableWidget(Button.builder(Component.translatable("ui.mrs.sampler.button." + label.toLowerCase(java.util.Locale.ROOT).replace(' ', '_')), action::accept)
                .bounds(x, y, buttonWidth, 22).build());
    }

    private DawDocument document() { return state.get(); }

    private void importSample() {
        try {
            FileDialog dialog = new FileDialog((Frame) null, "Import sample into Minecraft Rap Studio", FileDialog.LOAD);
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
            SampleAsset asset = SampleImporter.importFile(source, projectDirectory,
                    source.getFileName().toString().replaceFirst("\\.[^.]+$", ""));
            var updated = document().addSampleAsset(asset);
            history.execute(DawDocumentEditCommand.replaceSampleLibrary(state, updated.sampleLibrary()));
            selectedAssetId = asset.id();
            analyzeSelected();
            status = Component.translatable("ui.mrs.sampler.status.imported", asset.name()).getString();
        } catch (IOException | RuntimeException exception) {
            status = Component.translatable("ui.mrs.sampler.status.import_failed", exception.getMessage()).getString();
        }
    }

    private void previewSelected() {
        SampleAsset asset = selectedAsset();
        if (asset == null) {
            status = Component.translatable("ui.mrs.sampler.status.select_sample").getString();
            return;
        }
        try {
            previewPlayer.play(projectDirectory.resolve(asset.relativePath()).normalize());
            status = Component.translatable("ui.mrs.sampler.status.preview_requested", asset.name()).getString();
        } catch (IOException exception) {
            status = Component.translatable("ui.mrs.sampler.status.preview_failed", exception.getMessage()).getString();
        }
    }

    private void createInstrument() {
        SampleAsset asset = selectedAsset();
        if (asset == null) {
            status = Component.translatable("ui.mrs.sampler.status.select_sample").getString();
            return;
        }
        SampleRegion region = new SampleRegion(UUID.randomUUID(), asset.id(), 60, 0, 127,
                1, 127, 1.0, 0, false, 0, 0, false);
        SamplerInstrument instrument = new SamplerInstrument(UUID.randomUUID(),
                asset.name() + " Sampler", List.of(region));
        var updated = document().addSamplerInstrument(instrument);
        history.execute(DawDocumentEditCommand.replaceSampleLibrary(state, updated.sampleLibrary()));
        selectedInstrumentId = instrument.id();
        status = Component.translatable("ui.mrs.sampler.status.instrument_created", instrument.name()).getString();
    }

    private void cycleEnvelope() {
        if (selectedInstrumentId == null) {
            status = Component.translatable("ui.mrs.sampler.status.create_instrument_first").getString();
            return;
        }
        SamplerInstrument instrument = document().sampleLibrary().instrument(selectedInstrumentId);
        AdsrEnvelope[] presets = {
                new AdsrEnvelope(0.001, 0.04, 0.9, 0.08),
                new AdsrEnvelope(0.02, 0.25, 0.65, 0.45),
                new AdsrEnvelope(0.35, 0.8, 0.75, 1.2)
        };
        envelopePreset = (envelopePreset + 1) % presets.length;
        SamplerInstrument changed = instrument.withEnvelope(presets[envelopePreset]);
        var updated = document().replaceSamplerInstrument(changed);
        history.execute(DawDocumentEditCommand.replaceSampleLibrary(state, updated.sampleLibrary()));
        status = Component.translatable("ui.mrs.sampler.status.adsr_saved", envelopePreset + 1, instrument.name()).getString();
    }

    private void splitKeyZone() {
        SamplerInstrument instrument = selectedInstrument();
        if (instrument == null || instrument.regions().isEmpty()) {
            status = Component.translatable("ui.mrs.sampler.status.instrument_sample_first").getString();
            return;
        }
        if (instrument.regions().size() != 1) {
            status = Component.translatable("ui.mrs.sampler.status.key_split_one_region").getString();
            return;
        }
        SampleRegion source = instrument.regions().getFirst();
        if (source.lowKey() >= source.highKey()) { status = Component.translatable("ui.mrs.sampler.status.key_zone_small").getString(); return; }
        int middle = (source.lowKey() + source.highKey()) / 2;
        SampleRegion lower = source;
        if (lower.rootKey() > middle) lower = lower.withRootKey(middle);
        lower = lower.withKeyRange(source.lowKey(), middle);
        int upperLow = middle + 1;
        int upperRoot = Math.max(upperLow, Math.min(source.highKey(), source.rootKey()));
        SampleRegion upper = new SampleRegion(UUID.randomUUID(), source.assetId(), upperRoot,
                upperLow, source.highKey(), source.lowVelocity(), source.highVelocity(), source.gain(),
                source.tuningCents(), source.loopEnabled(), source.loopStartFrame(), source.loopEndFrame(), source.reverse());
        replaceInstrument(instrument.replaceRegion(lower).withRegion(upper), "Split keyboard zone at MIDI " + middle);
    }

    private void splitVelocityZone() {
        SamplerInstrument instrument = selectedInstrument();
        if (instrument == null || instrument.regions().isEmpty()) {
            status = Component.translatable("ui.mrs.sampler.status.instrument_sample_first").getString();
            return;
        }
        if (instrument.regions().size() != 1) {
            status = Component.translatable("ui.mrs.sampler.status.velocity_split_one_region").getString();
            return;
        }
        SampleRegion source = instrument.regions().getFirst();
        if (source.lowVelocity() >= source.highVelocity()) { status = Component.translatable("ui.mrs.sampler.status.velocity_zone_small").getString(); return; }
        int middle = (source.lowVelocity() + source.highVelocity()) / 2;
        SampleRegion lower = source.withVelocityRange(source.lowVelocity(), middle);
        SampleRegion upper = new SampleRegion(UUID.randomUUID(), source.assetId(), source.rootKey(),
                source.lowKey(), source.highKey(), middle + 1, source.highVelocity(), source.gain(),
                source.tuningCents(), source.loopEnabled(), source.loopStartFrame(), source.loopEndFrame(), source.reverse());
        replaceInstrument(instrument.replaceRegion(lower).withRegion(upper), "Split velocity zone at " + middle);
    }

    private SamplerInstrument selectedInstrument() {
        if (selectedInstrumentId == null) return null;
        return document().sampleLibrary().instruments().stream()
                .filter(item -> item.id().equals(selectedInstrumentId)).findFirst().orElse(null);
    }

    private void replaceInstrument(SamplerInstrument replacement, String message) {
        var updated = document().replaceSamplerInstrument(replacement);
        history.execute(DawDocumentEditCommand.replaceSampleLibrary(state, updated.sampleLibrary()));
        status = message;
    }

    private void analyzeSelected() {
        SampleAsset asset = selectedAsset();
        if (asset == null) return;
        waveform = null;
        waveformAssetId = asset.id();
        waveformStatus = "Analyzing waveform…";
        Path path = projectDirectory.resolve(asset.relativePath()).normalize();
        Thread worker = new Thread(() -> {
            try {
                var result = SampleWaveformAnalyzer.analyze(path, 160);
                waveform = result;
                waveformStatus = String.format("WAVEFORM  %.2f s  •  %d Hz  •  %d ch",
                        result.durationSeconds(), Math.round(result.sampleRate()), result.channels());
            } catch (IOException | RuntimeException exception) {
                waveformStatus = "Waveform unavailable: " + exception.getMessage();
            }
        }, "mrs-waveform-analysis");
        worker.setDaemon(true);
        worker.start();
    }

    private SampleAsset selectedAsset() {
        if (selectedAssetId == null) return null;
        return document().sampleLibrary().assets().stream()
                .filter(asset -> asset.id().equals(selectedAssetId)).findFirst().orElse(null);
    }

    private void saveProject() {
        String safeName = document().project().name().replaceAll("[^a-zA-Z0-9._-]", "_");
        try {
            ProjectArchive.save(projectDirectory.resolve(safeName + ".mcrap"), document());
            status = Component.translatable("ui.mrs.sampler.status.archive_saved").getString();
        } catch (IOException exception) {
            status = Component.translatable("ui.mrs.sampler.status.save_failed", exception.getMessage()).getString();
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        g.fill(0, 0, width, height, 0xFF101116);
        g.fill(0, 0, width, 42, 0xFF1A1C22);
        g.fill(0, 41, width, 43, 0xFFFF7A18);
        super.extractRenderState(g);
        g.text(font, Component.translatable("ui.mrs.sampler.breadcrumb"), 16, 15, 0xFFFF963F, true);
        g.text(font, Component.translatable("ui.mrs.sampler.sample_count", document().sampleLibrary().assets().size())
                + "     INSTRUMENTS  " + document().sampleLibrary().instruments().size(),
                18, 112, 0xFFE0E2E8, true);
        g.text(font, Component.translatable("ui.mrs.sampler.library"), 20, LIST_TOP - 18, 0xFFFF9A45, true);

        int index = 0;
        for (SampleAsset asset : document().sampleLibrary().assets()) {
            int y = LIST_TOP + index++ * ROW_HEIGHT;
            if (y + ROW_HEIGHT > height - 70) break;
            boolean selected = asset.id().equals(selectedAssetId);
            g.fill(18, y, Math.min(width - 30, width / 2 - 14), y + ROW_HEIGHT - 4,
                    selected ? 0xFF633719 : 0xFF20232B);
            g.text(font, asset.name(), 28, y + 5, 0xFFF0F1F4, true);
            g.text(font, asset.format() + "  •  " + asset.sampleRate() + " Hz  •  "
                    + asset.channels() + " ch  •  " + String.format("%.2f s", asset.durationSeconds()),
                    28, y + 18, 0xFF9CA2AE, false);
        }

        int panelLeft = width / 2 + 8;
        int panelRight = width - 18;
        int panelTop = LIST_TOP;
        int panelBottom = Math.max(panelTop + 120, height - 76);
        g.fill(panelLeft, panelTop, panelRight, panelBottom, 0xFF1B1E26);
        g.outline(panelLeft, panelTop, panelRight - panelLeft, panelBottom - panelTop, 0xFF3B3E49);
        SampleAsset selected = selectedAsset();
        if (selected == null) {
            g.text(font, Component.translatable("ui.mrs.sampler.no_sample"), panelLeft + 16, panelTop + 18, 0xFFB8BBC5, false);
        } else {
            g.text(font, selected.name(), panelLeft + 16, panelTop + 14, 0xFFFFA45C, true);
            g.text(font, waveformStatus, panelLeft + 16, panelTop + 34, 0xFFB8BBC5, false);
            var current = waveform;
            if (current != null && selected.id().equals(waveformAssetId)) {
                float[] peaks = current.peaks();
                int mid = (panelTop + panelBottom) / 2 + 16;
                int available = Math.max(1, panelRight - panelLeft - 32);
                for (int i = 0; i < peaks.length; i++) {
                    int x = panelLeft + 16 + i * available / peaks.length;
                    int bar = Math.max(1, Math.round(peaks[i] * Math.max(1, (panelBottom - panelTop - 90) / 2)));
                    g.fill(x, mid - bar, x + Math.max(1, available / peaks.length - 1), mid + bar, 0xFFFF8A32);
                }
            }
        }
        if (selectedInstrumentId != null) {
            SamplerInstrument instrument = document().sampleLibrary().instruments().stream()
                    .filter(item -> item.id().equals(selectedInstrumentId)).findFirst().orElse(null);
            if (instrument != null) {
                AdsrEnvelope env = instrument.envelope();
                g.text(font, Component.translatable("ui.mrs.sampler.instrument", instrument.name()), panelLeft + 16, panelTop + 58, 0xFFFFA45C, true);
                g.text(font, String.format("A %.3fs   D %.3fs   S %.2f   R %.3fs",
                        env.attackSeconds(), env.decaySeconds(), env.sustainLevel(), env.releaseSeconds()),
                        panelLeft + 16, panelTop + 76, 0xFFB8BBC5, false);
                g.text(font, Component.translatable("ui.mrs.sampler.help"),
                        panelLeft + 16, panelTop + 96, 0xFF858A96, false);
                g.text(font, Component.translatable("ui.mrs.sampler.regions", instrument.regions().size()), panelLeft + 16, panelTop + 114,
                        0xFFB8BBC5, false);
            }
        }
        g.text(font, Component.translatable("ui.mrs.common.undo_redo"), 18, height - 52, 0xFF858A96, false);
        String previewError = previewPlayer.lastError();
        g.text(font, previewError.isBlank() ? status : "Preview: " + previewError, 18, height - 18, 0xFFFFA45C, false);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == 0 && event.x() < width / 2 && event.y() >= LIST_TOP) {
            int index = (int) ((event.y() - LIST_TOP) / ROW_HEIGHT);
            if (index >= 0 && index < document().sampleLibrary().assets().size()) {
                selectedAssetId = document().sampleLibrary().assets().get(index).id();
                analyzeSelected();
                status = Component.translatable("ui.mrs.sampler.status.selected", selectedAsset().name()).getString();
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        int modifiers = event.modifiers();
        if (key == 90 && (modifiers & 2) != 0) { history.undo(); status = Component.translatable("ui.mrs.common.undo").getString(); return true; }
        if (key == 89 && (modifiers & 2) != 0) { history.redo(); status = Component.translatable("ui.mrs.common.redo").getString(); return true; }
        if (key == 75) { splitKeyZone(); return true; }
        if (key == 86) { splitVelocityZone(); return true; }
        if (key == 261 && selectedAssetId != null) {
            status = Component.translatable("ui.mrs.sampler.status.asset_in_use").getString();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override public void onClose() { previewPlayer.close(); onClose.accept(document()); this.minecraft.gui.setScreen(parent); }
    @Override public boolean isPauseScreen() { return false; }
}
