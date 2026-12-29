package com.danikcely.mrs.core.playlist;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Builds a non-destructive vocal comp from regions selected across recorded take lanes.
 * Region positions use arrangement ticks; source offsets remain linked to the original audio.
 */
public final class VocalComping {
    private VocalComping() {}

    /**
     * A selected section from a take. The section must be fully covered by one source clip.
     * Regions may touch but must not overlap in the resulting comp.
     */
    public record Region(UUID takePlaylistId, UUID sourceClipId, long startTick, long endTick) {
        public Region {
            Objects.requireNonNull(takePlaylistId, "takePlaylistId");
            Objects.requireNonNull(sourceClipId, "sourceClipId");
            if (startTick < 0 || endTick <= startTick)
                throw new IllegalArgumentException("Comp region must have a positive timeline range.");
        }
    }

    /**
     * Merges touching regions when they reference the same take and source clip.
     * Sorting is stable by timeline position; unrelated regions remain separate.
     */
    public static List<Region> coalesceRegions(List<Region> regions) {
        Objects.requireNonNull(regions, "regions");
        List<Region> ordered = regions.stream()
                .sorted(java.util.Comparator.comparingLong(Region::startTick)
                        .thenComparing(region -> region.takePlaylistId().toString())
                        .thenComparing(region -> region.sourceClipId().toString()))
                .toList();
        List<Region> merged = new ArrayList<>();
        for (Region region : ordered) {
            if (!merged.isEmpty()) {
                Region previous = merged.getLast();
                if (previous.takePlaylistId().equals(region.takePlaylistId())
                        && previous.sourceClipId().equals(region.sourceClipId())
                        && previous.endTick() == region.startTick()) {
                    merged.set(merged.size() - 1, new Region(previous.takePlaylistId(),
                            previous.sourceClipId(), previous.startTick(), region.endTick()));
                    continue;
                }
            }
            merged.add(region);
        }
        return List.copyOf(merged);
    }

    /**
     * Creates a new lane from selected take regions. No audio is copied or modified:
     * each output clip points at the original asset with an adjusted source offset.
     */
    public static Playlist assemble(UUID compId, String name, List<Playlist> takes, List<Region> regions) {
        Objects.requireNonNull(compId, "compId");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(takes, "takes");
        Objects.requireNonNull(regions, "regions");
        if (regions.isEmpty()) throw new IllegalArgumentException("Select at least one vocal region.");
        if (takes.stream().map(Playlist::id).distinct().count() != takes.size())
            throw new IllegalArgumentException("Take playlist IDs must be unique.");

        List<Region> ordered = coalesceRegions(regions);
        List<PlaylistClip> output = new ArrayList<>();
        long previousEnd = -1;
        for (Region region : ordered) {
            if (region.startTick() < previousEnd)
                throw new IllegalArgumentException("Comp regions cannot overlap.");
            Playlist take = takes.stream().filter(item -> item.id().equals(region.takePlaylistId()))
                    .findFirst().orElseThrow(() -> new IllegalArgumentException(
                            "Take lane not found: " + region.takePlaylistId()));
            PlaylistClip source = take.clips().stream()
                    .filter(clip -> clip.id().equals(region.sourceClipId()))
                    .findFirst().orElseThrow(() -> new IllegalArgumentException(
                            "Source clip not found in take lane: " + region.sourceClipId()));
            if (region.startTick() < source.startTick() || region.endTick() > source.endTick())
                throw new IllegalArgumentException("Comp region must fit entirely inside its source clip.");

            long relativeStart = region.startTick() - source.startTick();
            long relativeEnd = region.endTick() - source.startTick();
            long offset = Math.addExact(source.sourceOffsetTicks(), relativeStart);
            long length = region.endTick() - region.startTick();

            // Preserve the portion of the source clip's fades that intersects this comp region.
            long fadeIn = Math.max(0, source.fadeInTicks() - relativeStart);
            long fadeOut = Math.max(0, relativeEnd - (source.lengthTicks() - source.fadeOutTicks()));
            fadeIn = Math.min(length, fadeIn);
            fadeOut = Math.min(length, fadeOut);
            if (fadeIn + fadeOut > length) {
                double scale = (double) length / (fadeIn + fadeOut);
                fadeIn = Math.round(fadeIn * scale);
                fadeOut = length - fadeIn;
            }
            output.add(new PlaylistClip(UUID.randomUUID(), source.sourceId(), region.startTick(), length,
                    source.gain(), source.muted(), offset, fadeIn, fadeOut));
            previousEnd = region.endTick();
        }
        return new Playlist(compId, name, output);
    }
}
