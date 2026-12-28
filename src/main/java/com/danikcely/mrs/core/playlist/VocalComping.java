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

        List<Region> ordered = regions.stream().sorted(java.util.Comparator.comparingLong(Region::startTick)).toList();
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

            long offset = Math.addExact(source.sourceOffsetTicks(), region.startTick() - source.startTick());
            long length = region.endTick() - region.startTick();
            output.add(new PlaylistClip(UUID.randomUUID(), source.sourceId(), region.startTick(), length,
                    source.gain(), source.muted(), offset));
            previousEnd = region.endTick();
        }
        return new Playlist(compId, name, output);
    }
}
