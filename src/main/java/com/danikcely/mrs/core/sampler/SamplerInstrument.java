package com.danikcely.mrs.core.sampler;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Multi-region sampler instrument definition. */
public record SamplerInstrument(UUID id, String name, List<SampleRegion> regions, AdsrEnvelope envelope) {
    public SamplerInstrument {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(regions, "regions");
        envelope = envelope == null ? AdsrEnvelope.DEFAULT : envelope;
        if (name.isBlank()) throw new IllegalArgumentException("Instrument name cannot be blank.");
        regions = List.copyOf(regions);
        if (regions.stream().map(SampleRegion::id).distinct().count() != regions.size())
            throw new IllegalArgumentException("Sample region IDs must be unique within an instrument.");
    }

    public SamplerInstrument(UUID id, String name, List<SampleRegion> regions) {
        this(id, name, regions, AdsrEnvelope.DEFAULT);
    }

    public SamplerInstrument withEnvelope(AdsrEnvelope replacement) {
        return new SamplerInstrument(id, name, regions, Objects.requireNonNull(replacement));
    }

    public SamplerInstrument withRegion(SampleRegion region) {
        Objects.requireNonNull(region, "region");
        if (regions.stream().anyMatch(existing -> existing.id().equals(region.id())))
            throw new IllegalArgumentException("Sample region already exists: " + region.id());
        var updated = new java.util.ArrayList<>(regions);
        updated.add(region);
        return new SamplerInstrument(id, name, updated, envelope);
    }

    public SamplerInstrument replaceRegion(SampleRegion replacement) {
        Objects.requireNonNull(replacement, "replacement");
        if (regions.stream().noneMatch(region -> region.id().equals(replacement.id())))
            throw new IllegalArgumentException("Sample region not found: " + replacement.id());
        return new SamplerInstrument(id, name, regions.stream()
                .map(region -> region.id().equals(replacement.id()) ? replacement : region).toList(), envelope);
    }

    public SamplerInstrument withoutRegion(UUID regionId) {
        Objects.requireNonNull(regionId, "regionId");
        if (regions.stream().noneMatch(region -> region.id().equals(regionId)))
            throw new IllegalArgumentException("Sample region not found: " + regionId);
        return new SamplerInstrument(id, name,
                regions.stream().filter(region -> !region.id().equals(regionId)).toList(), envelope);
    }
}
