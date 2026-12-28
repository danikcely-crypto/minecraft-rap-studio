package com.danikcely.mrs.core.sampler;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Immutable sample catalog and sampler-instrument collection for one DAW project. */
public record SampleLibrary(List<SampleAsset> assets, List<SamplerInstrument> instruments) {
    public SampleLibrary {
        Objects.requireNonNull(assets, "assets");
        Objects.requireNonNull(instruments, "instruments");
        assets = List.copyOf(assets);
        instruments = List.copyOf(instruments);
        if (assets.stream().map(SampleAsset::id).distinct().count() != assets.size())
            throw new IllegalArgumentException("Sample asset IDs must be unique.");
        if (instruments.stream().map(SamplerInstrument::id).distinct().count() != instruments.size())
            throw new IllegalArgumentException("Sampler instrument IDs must be unique.");
        var assetIds = assets.stream().map(SampleAsset::id).collect(java.util.stream.Collectors.toSet());
        for (SamplerInstrument instrument : instruments) {
            for (SampleRegion region : instrument.regions()) {
                SampleAsset asset = assets.stream().filter(item -> item.id().equals(region.assetId()))
                        .findFirst().orElseThrow(() -> new IllegalArgumentException(
                                "Sampler region references missing sample asset: " + region.assetId()));
                if (region.loopEnabled() && region.loopEndFrame() > asset.frameCount())
                    throw new IllegalArgumentException("Sample loop exceeds source frame count.");
            }
        }
    }

    public static SampleLibrary empty() { return new SampleLibrary(List.of(), List.of()); }

    public SampleAsset asset(UUID id) {
        Objects.requireNonNull(id, "id");
        return assets.stream().filter(item -> item.id().equals(id)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Sample asset not found: " + id));
    }

    public SamplerInstrument instrument(UUID id) {
        Objects.requireNonNull(id, "id");
        return instruments.stream().filter(item -> item.id().equals(id)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Sampler instrument not found: " + id));
    }

    public SampleLibrary addAsset(SampleAsset asset) {
        Objects.requireNonNull(asset, "asset");
        if (assets.stream().anyMatch(item -> item.id().equals(asset.id())))
            throw new IllegalArgumentException("Sample asset already exists: " + asset.id());
        var updated = new java.util.ArrayList<>(assets);
        updated.add(asset);
        return new SampleLibrary(updated, instruments);
    }

    public SampleLibrary removeAsset(UUID id) {
        asset(id);
        boolean referenced = instruments.stream().flatMap(item -> item.regions().stream())
                .anyMatch(region -> region.assetId().equals(id));
        if (referenced) throw new IllegalStateException("Cannot remove a sample used by a sampler region.");
        return new SampleLibrary(assets.stream().filter(item -> !item.id().equals(id)).toList(), instruments);
    }

    public SampleLibrary addInstrument(SamplerInstrument instrument) {
        Objects.requireNonNull(instrument, "instrument");
        if (instruments.stream().anyMatch(item -> item.id().equals(instrument.id())))
            throw new IllegalArgumentException("Sampler instrument already exists: " + instrument.id());
        var updated = new java.util.ArrayList<>(instruments);
        updated.add(instrument);
        return new SampleLibrary(assets, updated);
    }

    public SampleLibrary replaceInstrument(SamplerInstrument replacement) {
        Objects.requireNonNull(replacement, "replacement");
        if (instruments.stream().noneMatch(item -> item.id().equals(replacement.id())))
            throw new IllegalArgumentException("Sampler instrument not found: " + replacement.id());
        return new SampleLibrary(assets, instruments.stream()
                .map(item -> item.id().equals(replacement.id()) ? replacement : item).toList());
    }
}
