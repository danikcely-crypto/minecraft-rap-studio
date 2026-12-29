package com.danikcely.mrs.core.playlist;

import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class VocalCompingTest {
    @Test void assemblesRegionsFromDifferentTakesWithoutCopyingAudio() {
        UUID assetA = UUID.randomUUID(), assetB = UUID.randomUUID();
        PlaylistClip first = new PlaylistClip(UUID.randomUUID(), assetA, 0, 960, 0.8, false, 120);
        PlaylistClip second = new PlaylistClip(UUID.randomUUID(), assetB, 0, 960, 1.2, false, 240);
        Playlist takeA = new Playlist(UUID.randomUUID(), "Vocal Take 1", List.of(first));
        Playlist takeB = new Playlist(UUID.randomUUID(), "Vocal Take 2", List.of(second));

        Playlist comp = VocalComping.assemble(UUID.randomUUID(), "Lead Vocal Comp", List.of(takeA, takeB), List.of(
                new VocalComping.Region(takeA.id(), first.id(), 0, 480),
                new VocalComping.Region(takeB.id(), second.id(), 480, 960)));

        assertEquals(2, comp.clips().size());
        assertEquals(assetA, comp.clips().get(0).sourceId());
        assertEquals(120, comp.clips().get(0).sourceOffsetTicks());
        assertEquals(assetB, comp.clips().get(1).sourceId());
        assertEquals(720, comp.clips().get(1).sourceOffsetTicks());
        assertEquals(1, takeA.clips().size());
        assertEquals(1, takeB.clips().size());
    }

    @Test void rejectsOverlappingRegions() {
        PlaylistClip clip = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 0, 1000, 1, false);
        Playlist take = new Playlist(UUID.randomUUID(), "Take", List.of(clip));
        assertThrows(IllegalArgumentException.class, () -> VocalComping.assemble(UUID.randomUUID(), "Comp",
                List.of(take), List.of(new VocalComping.Region(take.id(), clip.id(), 0, 600),
                        new VocalComping.Region(take.id(), clip.id(), 500, 900))));
    }

    @Test void rejectsRegionOutsideSourceClip() {
        PlaylistClip clip = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 100, 500, 1, false, 20);
        Playlist take = new Playlist(UUID.randomUUID(), "Take", List.of(clip));
        assertThrows(IllegalArgumentException.class, () -> VocalComping.assemble(UUID.randomUUID(), "Comp",
                List.of(take), List.of(new VocalComping.Region(take.id(), clip.id(), 50, 200))));
    }

    @Test void rejectsUnknownTakeOrClipAndEmptySelection() {
        Playlist take = new Playlist(UUID.randomUUID(), "Take", List.of());
        assertThrows(IllegalArgumentException.class,
                () -> VocalComping.assemble(UUID.randomUUID(), "Comp", List.of(take), List.of()));
        assertThrows(IllegalArgumentException.class, () -> VocalComping.assemble(UUID.randomUUID(), "Comp",
                List.of(take), List.of(new VocalComping.Region(UUID.randomUUID(), UUID.randomUUID(), 0, 100))));
    }

    @Test void sortsUnorderedAdjacentRegionsAndKeepsSourceOffsets() {
        UUID assetA = UUID.randomUUID(), assetB = UUID.randomUUID();
        PlaylistClip first = new PlaylistClip(UUID.randomUUID(), assetA, 0, 960, 0.75, false, 120);
        PlaylistClip second = new PlaylistClip(UUID.randomUUID(), assetB, 0, 960, 1.0, false, 300);
        Playlist takeA = new Playlist(UUID.randomUUID(), "Take A", List.of(first));
        Playlist takeB = new Playlist(UUID.randomUUID(), "Take B", List.of(second));

        Playlist comp = VocalComping.assemble(UUID.randomUUID(), "Comp", List.of(takeA, takeB), List.of(
                new VocalComping.Region(takeB.id(), second.id(), 480, 960),
                new VocalComping.Region(takeA.id(), first.id(), 0, 480)));

        assertEquals(2, comp.clips().size());
        assertEquals(0, comp.clips().get(0).startTick());
        assertEquals(480, comp.clips().get(0).lengthTicks());
        assertEquals(assetA, comp.clips().get(0).sourceId());
        assertEquals(120, comp.clips().get(0).sourceOffsetTicks());
        assertEquals(480, comp.clips().get(1).startTick());
        assertEquals(480, comp.clips().get(1).lengthTicks());
        assertEquals(assetB, comp.clips().get(1).sourceId());
        assertEquals(780, comp.clips().get(1).sourceOffsetTicks());
        assertEquals(0.75, comp.clips().get(0).gain());
    }

    @Test void rejectsDuplicateTakePlaylistIds() {
        Playlist take = new Playlist(UUID.randomUUID(), "Take", List.of());
        assertThrows(IllegalArgumentException.class, () -> VocalComping.assemble(UUID.randomUUID(), "Comp",
                List.of(take, take), List.of(new VocalComping.Region(take.id(), UUID.randomUUID(), 0, 100))));
    }


    @Test void compRegionKeepsOnlyTheIntersectingPartsOfSourceFades() {
        PlaylistClip source = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(),
                0, 1000, 1.0, false, 50, 200, 300);
        Playlist take = new Playlist(UUID.randomUUID(), "Take", List.of(source));

        Playlist comp = VocalComping.assemble(UUID.randomUUID(), "Comp", List.of(take),
                List.of(new VocalComping.Region(take.id(), source.id(), 100, 800)));

        PlaylistClip region = comp.clips().getFirst();
        assertEquals(100, region.fadeInTicks());
        assertEquals(100, region.fadeOutTicks());
        assertEquals(150, region.sourceOffsetTicks());
    }
    @Test void coalescesTouchingRegionsFromSameTakeAndSource() {
        UUID takeId = UUID.randomUUID();
        UUID clipId = UUID.randomUUID();
        UUID otherClipId = UUID.randomUUID();
        List<VocalComping.Region> merged = VocalComping.coalesceRegions(List.of(
                new VocalComping.Region(takeId, clipId, 300, 500),
                new VocalComping.Region(takeId, clipId, 0, 100),
                new VocalComping.Region(takeId, clipId, 100, 300),
                new VocalComping.Region(takeId, otherClipId, 500, 700)));
        assertEquals(2, merged.size());
        assertEquals(new VocalComping.Region(takeId, clipId, 0, 500), merged.get(0));
        assertEquals(new VocalComping.Region(takeId, otherClipId, 500, 700), merged.get(1));
    }

    @Test void doesNotCoalesceRegionsAcrossDifferentTakesOrGaps() {
        UUID takeA = UUID.randomUUID(), takeB = UUID.randomUUID(), clip = UUID.randomUUID();
        List<VocalComping.Region> regions = VocalComping.coalesceRegions(List.of(
                new VocalComping.Region(takeA, clip, 0, 100),
                new VocalComping.Region(takeA, clip, 120, 200),
                new VocalComping.Region(takeB, clip, 200, 300)));
        assertEquals(3, regions.size());
    }
    @Test void assembleAutomaticallyCoalescesAdjacentRegionsFromSameSource() {
        UUID asset = UUID.randomUUID();
        PlaylistClip source = new PlaylistClip(UUID.randomUUID(), asset, 0, 1000, 0.9, false, 40);
        Playlist take = new Playlist(UUID.randomUUID(), "Take", List.of(source));
        Playlist comp = VocalComping.assemble(UUID.randomUUID(), "Comp", List.of(take), List.of(
                new VocalComping.Region(take.id(), source.id(), 0, 250),
                new VocalComping.Region(take.id(), source.id(), 250, 600),
                new VocalComping.Region(take.id(), source.id(), 600, 1000)));
        assertEquals(1, comp.clips().size());
        assertEquals(1000, comp.clips().getFirst().lengthTicks());
        assertEquals(40, comp.clips().getFirst().sourceOffsetTicks());
        assertEquals(0.9, comp.clips().getFirst().gain());
    }

}
