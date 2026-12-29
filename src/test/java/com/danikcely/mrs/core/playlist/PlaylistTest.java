package com.danikcely.mrs.core.playlist;

import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class PlaylistTest {
    @Test void laneMuteTogglesEveryClipAndIsImmutable() {
        var first = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 0, 960, 0.8, false);
        var second = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 960, 960, 1.2, true);
        var lane = new Playlist(UUID.randomUUID(), "Mute", List.of(first, second));

        var muted = lane.setAllMuted(true);
        assertTrue(muted.allMuted());
        assertTrue(muted.clips().stream().allMatch(PlaylistClip::muted));
        assertFalse(lane.allMuted());
        assertFalse(first.muted());

        var unmuted = muted.setAllMuted(false);
        assertFalse(unmuted.allMuted());
        assertTrue(unmuted.clips().stream().noneMatch(PlaylistClip::muted));
        var alreadyUnmuted = new Playlist(UUID.randomUUID(), "Already unmuted", List.of(first));
        assertSame(alreadyUnmuted, alreadyUnmuted.setAllMuted(false), "No-op lane mute should retain identity");
    }

    @Test void laneGainAdjustmentClampsAndPreservesClipProperties() {
        var first = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 0, 960, 0.5, true, 80, 100, 120);
        var second = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 960, 960, 3.0, false);
        var lane = new Playlist(UUID.randomUUID(), "Gain", List.of(first, second));

        var boosted = lane.adjustAllGain(2.0);
        assertEquals(1.0, boosted.clips().get(0).gain());
        assertEquals(4.0, boosted.clips().get(1).gain());
        assertTrue(boosted.clips().get(0).muted());
        assertEquals(80, boosted.clips().get(0).sourceOffsetTicks());
        assertEquals(100, boosted.clips().get(0).fadeInTicks());
        assertEquals(120, boosted.clips().get(0).fadeOutTicks());
        assertEquals(0.5, lane.clips().get(0).gain());
        assertThrows(IllegalArgumentException.class, () -> lane.adjustAllGain(Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> lane.adjustAllGain(-1.0));
    }

    @Test void alignEndsExtendsSelectedClipsToLatestEndAndClampsFades() {
        var first = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 0, 480,
                0.8, false, 50, 200, 200);
        var second = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 480, 960,
                1.0, true, 0, 100, 100);
        var untouched = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 2000, 240, 1.0, false);
        var lane = new Playlist(UUID.randomUUID(), "Align ends", List.of(first, second, untouched));

        var aligned = lane.alignEnds(java.util.Set.of(first.id(), second.id()));
        var extended = aligned.clips().stream().filter(c -> c.id().equals(first.id())).findFirst().orElseThrow();
        var unchanged = aligned.clips().stream().filter(c -> c.id().equals(second.id())).findFirst().orElseThrow();
        var retained = aligned.clips().stream().filter(c -> c.id().equals(untouched.id())).findFirst().orElseThrow();

        assertEquals(1440, extended.endTick());
        assertEquals(1440, unchanged.endTick());
        assertEquals(1440, extended.lengthTicks());
        assertEquals(200, extended.fadeInTicks());
        assertEquals(200, extended.fadeOutTicks());
        assertEquals(first.sourceOffsetTicks(), extended.sourceOffsetTicks());
        assertEquals(first.gain(), extended.gain());
        assertSame(untouched, retained);
        assertEquals(480, first.lengthTicks(), "Original lane remains immutable");
    }

    @Test void alignEndsValidatesIdsAndKeepsNoOpsImmutable() {
        var clip = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 480, 960, 1.0, false);
        var lane = new Playlist(UUID.randomUUID(), "Align ends", List.of(clip));
        assertSame(lane, lane.alignEnds(java.util.Set.of()));
        assertSame(lane, lane.alignEnds(java.util.Set.of(clip.id())));
        assertThrows(IllegalArgumentException.class, () -> lane.alignEnds(java.util.Set.of(UUID.randomUUID())));
    }

    @Test void alignStartsMovesSelectedClipsToEarliestStartAndPreservesProperties() {
        var first = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 480, 960,
                0.75, true, 120, 80, 160);
        var second = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 1440, 480,
                1.25, false, 40, 20, 30);
        var untouched = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 2400, 240,
                0.5, false);
        var lane = new Playlist(UUID.randomUUID(), "Align", List.of(first, second, untouched),
                UUID.randomUUID(), UUID.randomUUID());

        var aligned = lane.alignStarts(java.util.Set.of(first.id(), second.id()));
        var alignedFirst = aligned.clips().stream().filter(c -> c.id().equals(first.id())).findFirst().orElseThrow();
        var alignedSecond = aligned.clips().stream().filter(c -> c.id().equals(second.id())).findFirst().orElseThrow();
        var retained = aligned.clips().stream().filter(c -> c.id().equals(untouched.id())).findFirst().orElseThrow();

        assertEquals(480, alignedFirst.startTick());
        assertEquals(480, alignedSecond.startTick());
        assertEquals(first.lengthTicks(), alignedFirst.lengthTicks());
        assertEquals(second.lengthTicks(), alignedSecond.lengthTicks());
        assertEquals(first.sourceOffsetTicks(), alignedFirst.sourceOffsetTicks());
        assertEquals(second.sourceOffsetTicks(), alignedSecond.sourceOffsetTicks());
        assertEquals(first.gain(), alignedFirst.gain());
        assertEquals(second.muted(), alignedSecond.muted());
        assertEquals(first.fadeInTicks(), alignedFirst.fadeInTicks());
        assertEquals(second.fadeOutTicks(), alignedSecond.fadeOutTicks());
        assertSame(untouched, retained);
        assertEquals(1440, second.startTick(), "Original lane remains immutable");
        assertEquals(lane.instrumentId(), aligned.instrumentId());
        assertEquals(lane.mixerChannelId(), aligned.mixerChannelId());
    }

    @Test void alignStartsValidatesIdsAndKeepsNoOpsImmutable() {
        var clip = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 480, 960, 1.0, false);
        var lane = new Playlist(UUID.randomUUID(), "Align", List.of(clip));
        assertSame(lane, lane.alignStarts(java.util.Set.of()));
        assertSame(lane, lane.alignStarts(java.util.Set.of(clip.id())));
        assertThrows(IllegalArgumentException.class, () -> lane.alignStarts(java.util.Set.of(UUID.randomUUID())));
    }

    @Test void addAndMoveClip() {
        var clip = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 0, 960, 1.0, false);
        var playlist = new Playlist(UUID.randomUUID(), "Main", List.of()).add(clip);
        var moved = playlist.move(clip.id(), 1920);
        assertEquals(1920, moved.clips().getFirst().startTick());
        assertEquals(0, playlist.clips().getFirst().startTick(), "Original playlist remains immutable");
    }

    @Test void removeUnknownClipFails() {
        var playlist = new Playlist(UUID.randomUUID(), "Main", List.of());
        assertThrows(IllegalArgumentException.class, () -> playlist.remove(UUID.randomUUID()));
    }

    @Test void resizeGainAndMuteAreImmutable() {
        var clip = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 120, 960, 1.0, false);
        var playlist = new Playlist(UUID.randomUUID(), "Main", List.of(clip));
        var edited = playlist.resize(clip.id(), 480).setGain(clip.id(), 0.75).setMuted(clip.id(), true);
        var result = edited.clips().getFirst();
        assertEquals(480, result.lengthTicks());
        assertEquals(0.75, result.gain());
        assertTrue(result.muted());
        assertEquals(960, playlist.clips().getFirst().lengthTicks());
        assertFalse(playlist.clips().getFirst().muted());
    }

    @Test void duplicateCreatesIndependentClipWithFreshId() {
        var clip = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 0, 960,
                1.25, true, 120, 80, 160);
        var playlist = new Playlist(UUID.randomUUID(), "Main", List.of(clip));
        var duplicated = playlist.duplicate(clip.id(), 1920);
        assertEquals(2, duplicated.clips().size());
        var copy = duplicated.clips().stream().filter(c -> !c.id().equals(clip.id())).findFirst().orElseThrow();
        assertNotEquals(clip.id(), copy.id());
        assertEquals(clip.sourceId(), copy.sourceId());
        assertEquals(1920, copy.startTick());
        assertEquals(clip.lengthTicks(), copy.lengthTicks());
        assertEquals(clip.gain(), copy.gain());
        assertEquals(clip.muted(), copy.muted());
        assertEquals(clip.sourceOffsetTicks(), copy.sourceOffsetTicks());
        assertEquals(clip.fadeInTicks(), copy.fadeInTicks());
        assertEquals(clip.fadeOutTicks(), copy.fadeOutTicks());
        assertEquals(1, playlist.clips().size(), "Original playlist remains immutable");
    }

    @Test void trimsClipEdgesAndPreservesSourceOffset() {
        var clip = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 100, 1000, 1.0, false, 40);
        var playlist = new Playlist(UUID.randomUUID(), "Main", List.of(clip));
        var left = playlist.trimLeft(clip.id(), 120);
        var leftClip = left.clips().getFirst();
        assertEquals(220, leftClip.startTick());
        assertEquals(880, leftClip.lengthTicks());
        assertEquals(160, leftClip.sourceOffsetTicks());

        var right = left.trimRight(clip.id(), 200).clips().getFirst();
        assertEquals(220, right.startTick());
        assertEquals(680, right.lengthTicks());
        assertEquals(160, right.sourceOffsetTicks());
        assertEquals(1000, playlist.clips().getFirst().lengthTicks());
    }

    @Test void trimMustLeavePositiveLength() {
        var clip = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 0, 100, 1.0, false);
        var playlist = new Playlist(UUID.randomUUID(), "Main", List.of(clip));
        assertThrows(IllegalArgumentException.class, () -> playlist.trimLeft(clip.id(), 100));
        assertThrows(IllegalArgumentException.class, () -> playlist.trimRight(clip.id(), 100));
        assertThrows(IllegalArgumentException.class, () -> playlist.trimRight(clip.id(), 0));
    }


    @Test void fadeEditsAreImmutableAndSurviveClipOperations() {
        var clip = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 100, 1000, 1.0, false, 40);
        var lane = new Playlist(UUID.randomUUID(), "Fades", List.of(clip));
        var faded = lane.setFadeIn(clip.id(), 200).setFadeOut(clip.id(), 300);
        var changed = faded.move(clip.id(), 500).setGain(clip.id(), 0.8);
        var result = changed.clips().getFirst();
        assertEquals(200, result.fadeInTicks());
        assertEquals(300, result.fadeOutTicks());
        assertEquals(0, clip.fadeInTicks());
        assertEquals(0, clip.fadeOutTicks());

        var leftTrimmed = faded.trimLeft(clip.id(), 120).clips().getFirst();
        assertEquals(80, leftTrimmed.fadeInTicks());
        assertEquals(300, leftTrimmed.fadeOutTicks());
        var rightTrimmed = faded.trimRight(clip.id(), 250).clips().getFirst();
        assertEquals(200, rightTrimmed.fadeInTicks());
        assertEquals(50, rightTrimmed.fadeOutTicks());
        assertThrows(IllegalArgumentException.class, () -> lane.setFadeIn(clip.id(), 1001));
    }

    @Test void groupedFadeAdjustmentsClampPerClipAndPreserveOtherProperties() {
        var first = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 0, 1000,
                0.8, true, 30, 100, 200);
        var second = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 1200, 500,
                1.0, false, 0, 50, 50);
        var lane = new Playlist(UUID.randomUUID(), "Group fades", List.of(first, second));
        var ids = java.util.Set.of(first.id(), second.id());

        var faded = lane.adjustFadeIn(ids, 400).adjustFadeOut(ids, 300);
        var a = faded.clips().stream().filter(clip -> clip.id().equals(first.id())).findFirst().orElseThrow();
        var b = faded.clips().stream().filter(clip -> clip.id().equals(second.id())).findFirst().orElseThrow();
        assertEquals(500, a.fadeInTicks());
        assertEquals(500, a.fadeOutTicks());
        assertEquals(450, b.fadeInTicks());
        assertEquals(50, b.fadeOutTicks());
        assertEquals(first.gain(), a.gain());
        assertTrue(a.muted());

        var reduced = faded.adjustFadeIn(ids, -900).adjustFadeOut(ids, -900);
        assertTrue(reduced.clips().stream().allMatch(clip -> clip.fadeInTicks() == 0 && clip.fadeOutTicks() == 0));
        assertThrows(IllegalArgumentException.class, () -> lane.adjustFadeIn(java.util.Set.of(UUID.randomUUID()), 120));
        assertEquals(100, first.fadeInTicks(), "Original clips remain immutable");
    }

    @Test void groupedSourceSlipPreservesArrangementAndClipProperties() {
        var first = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 100, 800,
                0.7, true, 20, 80, 120);
        var second = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 1200, 400,
                1.0, false, 300, 0, 0);
        var lane = new Playlist(UUID.randomUUID(), "Slip group", List.of(first, second));
        var ids = java.util.Set.of(first.id(), second.id());

        var slipped = lane.slipSources(ids, 240);
        var a = slipped.clips().stream().filter(clip -> clip.id().equals(first.id())).findFirst().orElseThrow();
        var b = slipped.clips().stream().filter(clip -> clip.id().equals(second.id())).findFirst().orElseThrow();
        assertEquals(260, a.sourceOffsetTicks());
        assertEquals(540, b.sourceOffsetTicks());
        assertEquals(first.startTick(), a.startTick());
        assertEquals(first.lengthTicks(), a.lengthTicks());
        assertEquals(first.fadeInTicks(), a.fadeInTicks());
        assertEquals(first.fadeOutTicks(), a.fadeOutTicks());
        assertEquals(first.gain(), a.gain());
        assertTrue(a.muted());

        assertThrows(IllegalArgumentException.class, () -> lane.slipSources(ids, -21));
        assertThrows(IllegalArgumentException.class, () -> lane.slipSources(
                java.util.Set.of(UUID.randomUUID()), 120));
        assertEquals(20, first.sourceOffsetTicks(), "Original clip remains unchanged");
    }

    @Test void splitPreservesSourceContinuityGainMuteAndFadeSegments() {
        UUID sourceId = UUID.randomUUID();
        var clip = new PlaylistClip(UUID.randomUUID(), sourceId, 100, 1000,
                0.75, true, 40, 200, 300);
        var lane = new Playlist(UUID.randomUUID(), "Split", List.of(clip));
        var split = lane.splitAt(clip.id(), 600);
        assertEquals(2, split.clips().size());
        var left = split.clips().get(0);
        var right = split.clips().get(1);
        assertNotEquals(clip.id(), left.id());
        assertNotEquals(clip.id(), right.id());
        assertEquals(100, left.startTick());
        assertEquals(500, left.lengthTicks());
        assertEquals(40, left.sourceOffsetTicks());
        assertEquals(200, left.fadeInTicks());
        assertEquals(0, left.fadeOutTicks());
        assertEquals(600, right.startTick());
        assertEquals(500, right.lengthTicks());
        assertEquals(540, right.sourceOffsetTicks());
        assertEquals(0, right.fadeInTicks());
        assertEquals(300, right.fadeOutTicks());
        assertEquals(0.75, right.gain());
        assertTrue(right.muted());
        assertEquals(1, lane.clips().size(), "Original playlist remains unchanged");
    }

    @Test void splitInsideFadeRegionsIsRejectedToAvoidEnvelopeDiscontinuity() {
        var clip = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 0, 1000,
                1.0, false, 0, 100, 400);
        var lane = new Playlist(UUID.randomUUID(), "Fade split", List.of(clip));
        assertThrows(IllegalArgumentException.class, () -> lane.splitAt(clip.id(), 50));
        assertThrows(IllegalArgumentException.class, () -> lane.splitAt(clip.id(), 800));
        var valid = lane.splitAt(clip.id(), 500);
        assertEquals(100, valid.clips().get(0).fadeInTicks());
        assertEquals(400, valid.clips().get(1).fadeOutTicks());
    }

    @Test void splitRejectsPointsOutsideClip() {
        var clip = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 100, 1000, 1.0, false);
        var lane = new Playlist(UUID.randomUUID(), "Main", List.of(clip));
        assertThrows(IllegalArgumentException.class, () -> lane.splitAt(clip.id(), 100));
        assertThrows(IllegalArgumentException.class, () -> lane.splitAt(clip.id(), 1100));
    }

    @Test void duplicateLaneCreatesIndependentClipsAndPreservesRouting() {
        UUID instrument = UUID.randomUUID(), mixer = UUID.randomUUID();
        var clip = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 480, 960,
                0.7, true, 120, 80, 160);
        var lane = new Playlist(UUID.randomUUID(), "Lead", List.of(clip))
                .withInstrument(instrument).withMixerChannel(mixer);
        UUID duplicateId = UUID.randomUUID();
        var copy = lane.duplicateAs(duplicateId, "Lead Copy");
        assertEquals(duplicateId, copy.id());
        assertEquals("Lead Copy", copy.name());
        assertEquals(instrument, copy.instrumentId());
        assertEquals(mixer, copy.mixerChannelId());
        assertEquals(1, copy.clips().size());
        var copiedClip = copy.clips().getFirst();
        assertNotEquals(clip.id(), copiedClip.id());
        assertEquals(clip.sourceId(), copiedClip.sourceId());
        assertEquals(clip.startTick(), copiedClip.startTick());
        assertEquals(clip.lengthTicks(), copiedClip.lengthTicks());
        assertEquals(clip.gain(), copiedClip.gain());
        assertEquals(clip.muted(), copiedClip.muted());
        assertEquals(clip.sourceOffsetTicks(), copiedClip.sourceOffsetTicks());
        assertEquals(clip.fadeInTicks(), copiedClip.fadeInTicks());
        assertEquals(clip.fadeOutTicks(), copiedClip.fadeOutTicks());
        assertEquals("Lead", lane.name());
    }

    @Test void instrumentAssignmentSurvivesImmutableClipEdits() {
        UUID instrumentId = UUID.randomUUID();
        var clip = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 0, 960, 1.0, false);
        var lane = new Playlist(UUID.randomUUID(), "Bass", List.of(clip)).withInstrument(instrumentId);
        var moved = lane.move(clip.id(), 960).setGain(clip.id(), 0.8).setMuted(clip.id(), true);
        assertEquals(instrumentId, moved.instrumentId());
        assertEquals(instrumentId, lane.instrumentId());
        assertNull(new Playlist(UUID.randomUUID(), "Legacy", List.of()).instrumentId());
    }

    @Test void mixerAssignmentSurvivesInstrumentAndClipEdits() {
        UUID instrumentId = UUID.randomUUID();
        UUID mixerChannelId = UUID.randomUUID();
        var clip = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 0, 960, 1.0, false);
        var lane = new Playlist(UUID.randomUUID(), "Lead", List.of(clip))
                .withInstrument(instrumentId).withMixerChannel(mixerChannelId);
        var edited = lane.move(clip.id(), 480).setGain(clip.id(), 0.6);
        assertEquals(instrumentId, edited.instrumentId());
        assertEquals(mixerChannelId, edited.mixerChannelId());
        assertEquals(mixerChannelId, lane.remove(clip.id()).mixerChannelId());
        assertNull(new Playlist(UUID.randomUUID(), "Legacy", List.of()).mixerChannelId());
    }


    @Test void renamePreservesClipAndRoutingAssignmentsAndRejectsBlankNames() {
        var clip = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 0, 960, 0.9, false, 120);
        UUID instrumentId = UUID.randomUUID();
        UUID mixerId = UUID.randomUUID();
        var lane = new Playlist(UUID.randomUUID(), "Vocal Take 1", List.of(clip))
                .withInstrument(instrumentId).withMixerChannel(mixerId);

        var renamed = lane.rename("Lead - best take");
        assertEquals(lane.id(), renamed.id());
        assertEquals("Lead - best take", renamed.name());
        assertEquals(clip, renamed.clips().getFirst());
        assertEquals(instrumentId, renamed.instrumentId());
        assertEquals(mixerId, renamed.mixerChannelId());
        assertEquals("Vocal Take 1", lane.name());
        assertThrows(IllegalArgumentException.class, () -> lane.rename("  "));
    }

    @Test void rejectsDuplicateClipIdsAndInvalidEdits() {
        var clip = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 0, 960, 1.0, false);
        assertThrows(IllegalArgumentException.class,
                () -> new Playlist(UUID.randomUUID(), "Main", List.of(clip, clip)));
        var playlist = new Playlist(UUID.randomUUID(), "Main", List.of(clip));
        assertThrows(IllegalArgumentException.class, () -> playlist.resize(clip.id(), 0));
        assertThrows(IllegalArgumentException.class, () -> playlist.setGain(clip.id(), 5.0));
        assertThrows(IllegalArgumentException.class, () -> playlist.move(clip.id(), -1));
        assertThrows(IllegalArgumentException.class, () -> playlist.resize(UUID.randomUUID(), 120));
    }

    @Test void slipSourceChangesOnlySourceWindowAndPreservesArrangementAndFades() {
        var clip = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 480, 960,
                0.8, false, 120, 100, 200);
        var lane = new Playlist(UUID.randomUUID(), "Vocal", List.of(clip));
        var slipped = lane.slipSource(clip.id(), 240).clips().getFirst();
        assertEquals(480, slipped.startTick());
        assertEquals(960, slipped.lengthTicks());
        assertEquals(360, slipped.sourceOffsetTicks());
        assertEquals(100, slipped.fadeInTicks());
        assertEquals(200, slipped.fadeOutTicks());
        assertEquals(120, clip.sourceOffsetTicks());
        assertThrows(IllegalArgumentException.class, () -> lane.slipSource(clip.id(), -121));
    }

    @Test void nudgeMovesClipRelativelyAndRejectsUnderflowAndOverflow() {
        var clip = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 480, 960, 1, false);
        var lane = new Playlist(UUID.randomUUID(), "Beat", List.of(clip));
        assertEquals(600, lane.nudge(clip.id(), 120).clips().getFirst().startTick());
        assertEquals(360, lane.nudge(clip.id(), -120).clips().getFirst().startTick());
        assertThrows(IllegalArgumentException.class, () -> lane.nudge(clip.id(), -481));
        assertThrows(ArithmeticException.class, () -> lane.nudge(clip.id(), Long.MAX_VALUE));
    }

    @Test void gainAdjustmentIsMultiplicativeAndValidatesRange() {
        var clip = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 0, 960, 0.5, false);
        var lane = new Playlist(UUID.randomUUID(), "Beat", List.of(clip));
        assertEquals(1.0, lane.adjustGain(clip.id(), 2).clips().getFirst().gain());
        assertEquals(0.25, lane.adjustGain(clip.id(), 0.5).clips().getFirst().gain());
        assertThrows(IllegalArgumentException.class, () -> lane.adjustGain(clip.id(), Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> lane.adjustGain(clip.id(), -1));
        assertThrows(IllegalArgumentException.class, () -> lane.adjustGain(clip.id(), 10));
    }

    @Test void quantizeSelectedClipsSnapsStartsAndPreservesClipProperties() {
        var first = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 113, 777,
                0.65, true, 44, 80, 90);
        var second = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 251, 500,
                1.0, false, 12, 0, 0);
        var lane = new Playlist(UUID.randomUUID(), "Quantize", List.of(first, second));
        var quantized = lane.quantizeStarts(java.util.Set.of(first.id()), 120);
        var moved = quantized.clips().stream().filter(c -> c.id().equals(first.id())).findFirst().orElseThrow();
        var untouched = quantized.clips().stream().filter(c -> c.id().equals(second.id())).findFirst().orElseThrow();
        assertEquals(120, moved.startTick());
        assertEquals(first.lengthTicks(), moved.lengthTicks());
        assertEquals(first.sourceOffsetTicks(), moved.sourceOffsetTicks());
        assertEquals(first.gain(), moved.gain());
        assertEquals(first.muted(), moved.muted());
        assertEquals(first.fadeInTicks(), moved.fadeInTicks());
        assertEquals(first.fadeOutTicks(), moved.fadeOutTicks());
        assertEquals(second, untouched);
        assertEquals(113, lane.clips().stream().filter(c -> c.id().equals(first.id())).findFirst().orElseThrow().startTick());
    }

    @Test void quantizeValidatesGridAndSelectedIdsAndHandlesEmptySelection() {
        var clip = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 90, 100, 1, false);
        var lane = new Playlist(UUID.randomUUID(), "Quantize", List.of(clip));
        assertSame(lane, lane.quantizeStarts(java.util.Set.of(), 120));
        assertThrows(IllegalArgumentException.class, () -> lane.quantizeStarts(java.util.Set.of(clip.id()), 0));
        assertThrows(IllegalArgumentException.class, () -> lane.quantizeStarts(java.util.Set.of(UUID.randomUUID()), 120));
        assertEquals(120, lane.quantizeStarts(java.util.Set.of(clip.id()), 120).clips().getFirst().startTick());
    }

    @Test void durationAndIntersectionQueriesUseHalfOpenTimelineRanges() {
        var first = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 100, 200, 1, false);
        var second = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 300, 100, 1, false);
        var lane = new Playlist(UUID.randomUUID(), "Arrangement", List.of(first, second));
        assertEquals(400, lane.durationTicks());
        assertEquals(List.of(first), lane.clipsIntersecting(150, 300));
        assertTrue(lane.clipsIntersecting(300, 300).isEmpty());
        assertTrue(lane.overlaps(new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 250, 100, 1, false))
                .contains(second));
        assertFalse(lane.overlaps(new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 400, 100, 1, false))
                .contains(second));
    }

    @Test void regionExtractsAndTrimsClipsWithoutMutatingSourceLane() {
        var clip = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 100, 1000,
                0.75, false, 40, 200, 300);
        var lane = new Playlist(UUID.randomUUID(), "Full", List.of(clip));
        var region = lane.region(250, 850);
        assertEquals(1, region.clips().size());
        var extracted = region.clips().getFirst();
        assertEquals(0, extracted.startTick());
        assertEquals(600, extracted.lengthTicks());
        assertEquals(190, extracted.sourceOffsetTicks());
        assertEquals(50, extracted.fadeInTicks());
        assertEquals(50, extracted.fadeOutTicks());
        assertEquals(100, lane.clips().getFirst().startTick());
        assertEquals(1000, lane.clips().getFirst().lengthTicks());
    }

    @Test void regionPreservesRoutingAndReturnsEmptyLaneForEmptySelection() {
        UUID instrument = UUID.randomUUID(), mixer = UUID.randomUUID();
        var clip = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 100, 100, 1, false);
        var lane = new Playlist(UUID.randomUUID(), "Routed", List.of(clip))
                .withInstrument(instrument).withMixerChannel(mixer);
        var empty = lane.region(500, 700);
        assertTrue(empty.clips().isEmpty());
        assertEquals(instrument, empty.instrumentId());
        assertEquals(mixer, empty.mixerChannelId());
        assertThrows(IllegalArgumentException.class, () -> lane.region(200, 200));
    }

    @Test void groupedTrimsKeepEveryClipValidAndPreserveUnrelatedProperties() {
        var first = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 100, 1000,
                0.8, true, 40, 200, 300);
        var second = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 1400, 700,
                1.0, false, 10, 100, 100);
        var lane = new Playlist(UUID.randomUUID(), "Group trim", List.of(first, second));
        var ids = java.util.Set.of(first.id(), second.id());

        var left = lane.trimLeft(ids, 120);
        var a = left.clips().stream().filter(c -> c.id().equals(first.id())).findFirst().orElseThrow();
        var b = left.clips().stream().filter(c -> c.id().equals(second.id())).findFirst().orElseThrow();
        assertEquals(220, a.startTick());
        assertEquals(880, a.lengthTicks());
        assertEquals(160, a.sourceOffsetTicks());
        assertEquals(80, a.fadeInTicks());
        assertEquals(300, a.fadeOutTicks());
        assertEquals(1520, b.startTick());
        assertEquals(580, b.lengthTicks());
        assertEquals(130, b.sourceOffsetTicks());
        assertEquals(first.gain(), a.gain());
        assertTrue(a.muted());

        var right = lane.trimRight(ids, 200);
        var rightA = right.clips().stream().filter(c -> c.id().equals(first.id())).findFirst().orElseThrow();
        assertEquals(100, rightA.startTick());
        assertEquals(800, rightA.lengthTicks());
        assertEquals(40, rightA.sourceOffsetTicks());
        assertEquals(200, rightA.fadeInTicks());
        assertEquals(100, rightA.fadeOutTicks());

        assertThrows(IllegalArgumentException.class, () -> lane.trimLeft(ids, 700));
        assertThrows(IllegalArgumentException.class, () -> lane.trimRight(ids, 700));
        assertThrows(IllegalArgumentException.class, () -> lane.trimLeft(
                java.util.Set.of(UUID.randomUUID()), 120));
        assertEquals(1000, first.lengthTicks(), "Original clip remains immutable");
    }


    @Test void splitSelectedClipsAtCursorPreservesContinuityAndSelectionScope() {
        var first = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 100, 1000,
                0.75, true, 40, 100, 200);
        var second = new PlaylistClip(UUID.randomUUID(), first.sourceId(), 1200, 800,
                1.0, false, 0, 0, 0);
        var outside = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 2200, 500, 1, false);
        var lane = new Playlist(UUID.randomUUID(), "Group split", List.of(first, second, outside));
        var split = lane.splitSelectedAt(java.util.Set.of(first.id(), second.id()), 600);
        assertEquals(4, split.clips().size());
        assertTrue(split.clips().stream().noneMatch(c -> c.id().equals(first.id())));
        assertTrue(split.clips().stream().anyMatch(c -> c.id().equals(second.id())),
                "Selected clips outside the cursor remain unchanged");
        var left = split.clips().stream().filter(c -> c.startTick() == 100).findFirst().orElseThrow();
        var right = split.clips().stream().filter(c -> c.startTick() == 600).findFirst().orElseThrow();
        assertEquals(500, left.lengthTicks());
        assertEquals(500, right.lengthTicks());
        assertEquals(540, right.sourceOffsetTicks());
        assertEquals(100, left.fadeInTicks());
        assertEquals(200, right.fadeOutTicks());
        assertTrue(left.muted());
        assertEquals(0.75, right.gain());
        assertTrue(split.clips().contains(outside));
        assertEquals(3, lane.clips().size(), "Original lane remains immutable");
    }

    @Test void groupedSplitRejectsMissingSelectionAndFadeRegionCuts() {
        var clip = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 0, 1000,
                1, false, 0, 100, 300);
        var lane = new Playlist(UUID.randomUUID(), "Split validation", List.of(clip));
        assertSame(lane, lane.splitSelectedAt(java.util.Set.of(), 500));
        assertThrows(IllegalArgumentException.class,
                () -> lane.splitSelectedAt(java.util.Set.of(UUID.randomUUID()), 500));
        assertThrows(IllegalArgumentException.class,
                () -> lane.splitSelectedAt(java.util.Set.of(clip.id()), 50));
        assertThrows(IllegalArgumentException.class,
                () -> lane.splitSelectedAt(java.util.Set.of(clip.id()), 800));
    }



    @Test void splitAllAtCursorOnlySplitsClipsCrossingTheCursor() {
        var first = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 0, 960, 1, false);
        var second = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 480, 960, 0.8, false);
        var before = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 1200, 300, 1, false);
        var lane = new Playlist(UUID.randomUUID(), "Split all", List.of(first, second, before));
        var split = lane.splitAllAt(720);
        assertEquals(5, split.clips().size());
        assertTrue(split.clips().stream().noneMatch(c -> c.id().equals(first.id()) || c.id().equals(second.id())));
        assertTrue(split.clips().stream().anyMatch(c -> c.id().equals(before.id())));
        assertEquals(3, lane.clips().size());
    }



    @Test void quantizeEdgesSnapsClipBoundariesAndClampsFades() {
        var clip = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 113, 777,
                0.65, true, 44, 80, 90);
        var untouched = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 1000, 500, 1, false);
        var lane = new Playlist(UUID.randomUUID(), "Edge quantize", List.of(clip, untouched));
        var quantized = lane.quantizeEdges(java.util.Set.of(clip.id()), 120);
        var result = quantized.clips().stream().filter(c -> c.id().equals(clip.id())).findFirst().orElseThrow();
        assertEquals(120, result.startTick());
        assertEquals(840, result.endTick());
        assertEquals(720, result.lengthTicks());
        assertEquals(44, result.sourceOffsetTicks());
        assertEquals(80, result.fadeInTicks());
        assertEquals(90, result.fadeOutTicks());
        assertTrue(result.muted());
        assertEquals(untouched, quantized.clips().stream().filter(c -> c.id().equals(untouched.id()))
                .findFirst().orElseThrow());
        assertEquals(113, clip.startTick());
    }

    @Test void quantizeEdgesKeepsTinyClipsPositiveAndValidatesGridAndIds() {
        var clip = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 11, 5, 1, false, 0, 4, 1);
        var lane = new Playlist(UUID.randomUUID(), "Tiny", List.of(clip));
        var result = lane.quantizeEdges(java.util.Set.of(clip.id()), 120).clips().getFirst();
        assertEquals(0, result.startTick());
        assertEquals(1, result.lengthTicks());
        assertEquals(1, result.fadeInTicks());
        assertEquals(0, result.fadeOutTicks());
        assertSame(lane, lane.quantizeEdges(java.util.Set.of(), 120));
        assertThrows(IllegalArgumentException.class, () -> lane.quantizeEdges(java.util.Set.of(clip.id()), 0));
        assertThrows(IllegalArgumentException.class,
                () -> lane.quantizeEdges(java.util.Set.of(UUID.randomUUID()), 120));
    }



    @Test void duplicateSelectionAsCopiesOnlySelectedClipsAndKeepsRouting() {
        UUID instrument = UUID.randomUUID(), mixer = UUID.randomUUID();
        var first = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 100, 800,
                0.7, true, 20, 80, 120);
        var second = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 1200, 400, 1, false);
        var lane = new Playlist(UUID.randomUUID(), "Original", List.of(first, second))
                .withInstrument(instrument).withMixerChannel(mixer);
        UUID duplicateId = UUID.randomUUID();
        var copy = lane.duplicateSelectionAs(duplicateId, "Selected copy", java.util.Set.of(first.id()));
        assertEquals(duplicateId, copy.id());
        assertEquals("Selected copy", copy.name());
        assertEquals(instrument, copy.instrumentId());
        assertEquals(mixer, copy.mixerChannelId());
        assertEquals(1, copy.clips().size());
        var copied = copy.clips().getFirst();
        assertNotEquals(first.id(), copied.id());
        assertEquals(first.sourceId(), copied.sourceId());
        assertEquals(first.startTick(), copied.startTick());
        assertEquals(first.lengthTicks(), copied.lengthTicks());
        assertEquals(first.sourceOffsetTicks(), copied.sourceOffsetTicks());
        assertEquals(first.fadeInTicks(), copied.fadeInTicks());
        assertEquals(first.fadeOutTicks(), copied.fadeOutTicks());
        assertEquals(2, lane.clips().size());
        assertThrows(IllegalArgumentException.class,
                () -> lane.duplicateSelectionAs(UUID.randomUUID(), "Empty", java.util.Set.of()));
    }



    @Test void joinAdjacentMergesContinuousClipsAndPreservesOuterFades() {
        UUID source = UUID.randomUUID();
        var first = new PlaylistClip(UUID.randomUUID(), source, 100, 500,
                0.8, true, 20, 80, 0);
        var second = new PlaylistClip(UUID.randomUUID(), source, 600, 400,
                0.8, true, 520, 0, 60);
        var other = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 1200, 300, 1, false);
        var lane = new Playlist(UUID.randomUUID(), "Join", List.of(first, second, other));
        var joined = lane.joinAdjacent(java.util.Set.of(first.id(), second.id()));
        assertEquals(2, joined.clips().size());
        var result = joined.clips().stream().filter(c -> c.sourceId().equals(source)).findFirst().orElseThrow();
        assertEquals(100, result.startTick());
        assertEquals(900, result.lengthTicks());
        assertEquals(20, result.sourceOffsetTicks());
        assertEquals(80, result.fadeInTicks());
        assertEquals(60, result.fadeOutTicks());
        assertEquals(0.8, result.gain());
        assertTrue(result.muted());
        assertTrue(joined.clips().contains(other));
        assertEquals(3, lane.clips().size());
    }

    @Test void joinAdjacentRejectsGapsDiscontinuousSourcesAndMismatchedPlayback() {
        UUID source = UUID.randomUUID();
        var first = new PlaylistClip(UUID.randomUUID(), source, 0, 500, 1, false, 0);
        var gap = new PlaylistClip(UUID.randomUUID(), source, 600, 500, 1, false, 500);
        var lane = new Playlist(UUID.randomUUID(), "Invalid join", List.of(first, gap));
        assertThrows(IllegalArgumentException.class, () -> lane.joinAdjacent(java.util.Set.of(first.id())));
        assertThrows(IllegalArgumentException.class,
                () -> lane.joinAdjacent(java.util.Set.of(first.id(), UUID.randomUUID())));
        assertThrows(IllegalArgumentException.class,
                () -> lane.joinAdjacent(java.util.Set.of(first.id(), gap.id())));
        var continuous = new Playlist(UUID.randomUUID(), "Continuous", List.of(first,
                new PlaylistClip(UUID.randomUUID(), source, 500, 500, 1, false, 501)));
        assertThrows(IllegalArgumentException.class, () -> continuous.joinAdjacent(
                continuous.clips().stream().map(PlaylistClip::id).collect(java.util.stream.Collectors.toSet())));
    }



    @Test void rippleDeleteClosesSelectedGapsAndPreservesRetainedClipData() {
        var first = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 100, 200,
                0.7, true, 30, 20, 40);
        var middle = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 500, 100,
                1.0, false);
        var last = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 900, 300,
                0.9, false, 50, 10, 20);
        var lane = new Playlist(UUID.randomUUID(), "Ripple", List.of(first, middle, last));
        var result = lane.rippleDelete(java.util.Set.of(first.id(), middle.id()));
        assertEquals(1, result.clips().size());
        var shifted = result.clips().getFirst();
        assertEquals(last.id(), shifted.id());
        assertEquals(600, shifted.startTick());
        assertEquals(last.lengthTicks(), shifted.lengthTicks());
        assertEquals(last.sourceOffsetTicks(), shifted.sourceOffsetTicks());
        assertEquals(last.fadeInTicks(), shifted.fadeInTicks());
        assertEquals(last.fadeOutTicks(), shifted.fadeOutTicks());
        assertEquals(3, lane.clips().size());
    }

    @Test void rippleDeleteRejectsOverlappingRegionsAndClipsCrossingDeletedSpace() {
        var first = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 0, 400, 1, false);
        var overlap = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 300, 400, 1, false);
        var lane = new Playlist(UUID.randomUUID(), "Overlap", List.of(first, overlap));
        assertThrows(IllegalArgumentException.class,
                () -> lane.rippleDelete(java.util.Set.of(first.id(), overlap.id())));
        var crossing = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 200, 500, 1, false);
        var crossingLane = new Playlist(UUID.randomUUID(), "Crossing", List.of(first, crossing));
        assertThrows(IllegalArgumentException.class,
                () -> crossingLane.rippleDelete(java.util.Set.of(first.id())));
        assertSame(lane, lane.rippleDelete(java.util.Set.of()));
        assertThrows(IllegalArgumentException.class,
                () -> lane.rippleDelete(java.util.Set.of(UUID.randomUUID())));
    }

    @Test void distributeEvenlyPreservesClipDataAndOuterBounds() {
        var first = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 100, 200,
                0.7, true, 30, 20, 40);
        var middle = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 500, 100,
                1.2, false, 10, 5, 15);
        var last = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 900, 200,
                0.9, false, 50, 10, 20);
        var lane = new Playlist(UUID.randomUUID(), "Distribute", List.of(first, middle, last));
        var result = lane.distributeEvenly(java.util.Set.of(first.id(), middle.id(), last.id()));
        var a = result.clips().stream().filter(c -> c.id().equals(first.id())).findFirst().orElseThrow();
        var b = result.clips().stream().filter(c -> c.id().equals(middle.id())).findFirst().orElseThrow();
        var c = result.clips().stream().filter(x -> x.id().equals(last.id())).findFirst().orElseThrow();
        assertEquals(100, a.startTick());
        assertEquals(550, b.startTick());
        assertEquals(900, c.startTick());
        assertEquals(first.sourceOffsetTicks(), a.sourceOffsetTicks());
        assertEquals(first.fadeInTicks(), a.fadeInTicks());
        assertEquals(first.fadeOutTicks(), a.fadeOutTicks());
        assertEquals(first.gain(), a.gain());
        assertEquals(first.muted(), a.muted());
        assertEquals(3, lane.clips().size());
    }

    @Test void distributeEvenlyBalancesGapsAndRejectsInvalidSelections() {
        var first = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 0, 100, 1, false);
        var second = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 300, 100, 1, false);
        var third = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 700, 100, 1, false);
        var lane = new Playlist(UUID.randomUUID(), "Gaps", List.of(first, second, third));
        var result = lane.distributeEvenly(java.util.Set.of(first.id(), second.id(), third.id()));
        assertEquals(0, result.clips().get(0).startTick());
        assertEquals(350, result.clips().get(1).startTick());
        assertEquals(700, result.clips().get(2).startTick());
        assertSame(lane, lane.distributeEvenly(java.util.Set.of(first.id())));
        assertSame(lane, lane.distributeEvenly(java.util.Set.of()));
        assertThrows(IllegalArgumentException.class,
                () -> lane.distributeEvenly(java.util.Set.of(first.id(), UUID.randomUUID())));
    }

    @Test void alignCentersPreservesLengthsAndMovesClipsToSharedCenter() {
        var first = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 100, 200,
                0.8, false, 10, 20, 30);
        var second = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 500, 400,
                1.1, true, 40, 50, 60);
        var third = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 1100, 200, 1, false);
        var lane = new Playlist(UUID.randomUUID(), "Centers", List.of(first, second, third));
        var result = lane.alignCenters(java.util.Set.of(first.id(), second.id(), third.id()));
        for (PlaylistClip clip : result.clips()) {
            assertEquals(700, clip.startTick() + clip.lengthTicks() / 2);
        }
        var moved = result.clips().stream().filter(c -> c.id().equals(first.id())).findFirst().orElseThrow();
        assertEquals(first.sourceOffsetTicks(), moved.sourceOffsetTicks());
        assertEquals(first.fadeInTicks(), moved.fadeInTicks());
        assertEquals(first.fadeOutTicks(), moved.fadeOutTicks());
        assertEquals(first.gain(), moved.gain());
        assertEquals(first.muted(), moved.muted());
        assertEquals(3, lane.clips().size());
    }

    @Test void alignCentersUsesOuterBoundsAndRejectsMissingIds() {
        var first = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 0, 1000, 1, false);
        var second = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 500, 100, 1, false);
        var lane = new Playlist(UUID.randomUUID(), "Center bounds", List.of(first, second));
        var aligned = lane.alignCenters(java.util.Set.of(first.id(), second.id()));
        var a = aligned.clips().stream().filter(c -> c.id().equals(first.id())).findFirst().orElseThrow();
        var b = aligned.clips().stream().filter(c -> c.id().equals(second.id())).findFirst().orElseThrow();
        assertEquals(500, a.startTick() + a.lengthTicks() / 2);
        assertEquals(500, b.startTick() + b.lengthTicks() / 2);
        assertThrows(IllegalArgumentException.class,
                () -> lane.alignCenters(java.util.Set.of(first.id(), UUID.randomUUID())));
    }

    @Test void packLeftAndRightPreserveClipPropertiesAndOuterAnchors() {
        var a = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 100, 100, 0.7, true, 20, 10, 15);
        var b = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 400, 200, 1.2, false, 30, 5, 25);
        var c = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 900, 100, 0.9, false, 40, 0, 0);
        var lane = new Playlist(UUID.randomUUID(), "Pack", List.of(a,b,c));
        var left = lane.packLeft(java.util.Set.of(a.id(),b.id(),c.id()));
        assertEquals(List.of(100L,200L,400L), left.clips().stream().map(PlaylistClip::startTick).toList());
        var right = lane.packRight(java.util.Set.of(a.id(),b.id(),c.id()));
        assertEquals(List.of(600L,700L,900L), right.clips().stream().map(PlaylistClip::startTick).toList());
        var moved = left.clips().getFirst();
        assertEquals(a.sourceOffsetTicks(), moved.sourceOffsetTicks());
        assertEquals(a.gain(), moved.gain());
        assertEquals(a.muted(), moved.muted());
        assertEquals(a.fadeInTicks(), moved.fadeInTicks());
        assertEquals(a.fadeOutTicks(), moved.fadeOutTicks());
        assertEquals(100L, lane.clips().getFirst().startTick());
    }

    @Test void reverseOrderMirrorsClipPositionsWithoutChangingClipContent() {
        var a = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 100, 100, 0.7, true, 20, 10, 15);
        var b = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 400, 200, 1.2, false, 30, 5, 25);
        var c = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 900, 100, 0.9, false, 40, 0, 0);
        var lane = new Playlist(UUID.randomUUID(), "Reverse", List.of(a,b,c));
        var reversed = lane.reverseOrder(java.util.Set.of(a.id(),b.id(),c.id()));
        assertEquals(900, reversed.clips().stream().filter(x -> x.id().equals(a.id())).findFirst().orElseThrow().startTick());
        assertEquals(500, reversed.clips().stream().filter(x -> x.id().equals(b.id())).findFirst().orElseThrow().startTick());
        assertEquals(100, reversed.clips().stream().filter(x -> x.id().equals(c.id())).findFirst().orElseThrow().startTick());
        assertEquals(a.sourceId(), reversed.clips().stream().filter(x -> x.id().equals(a.id())).findFirst().orElseThrow().sourceId());
        assertEquals(a.sourceOffsetTicks(), reversed.clips().stream().filter(x -> x.id().equals(a.id())).findFirst().orElseThrow().sourceOffsetTicks());
    }

    @Test void selectedMuteTogglesAsOneGroupAndGainNormalizationPreservesRatios() {
        var a = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 0, 100, 0.5, false);
        var b = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 100, 100, 1.0, true);
        var c = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 200, 100, 0.25, false);
        var lane = new Playlist(UUID.randomUUID(), "Group controls", List.of(a,b,c));
        var muted = lane.toggleMuted(java.util.Set.of(a.id(),b.id()));
        assertTrue(muted.clips().get(0).muted());
        assertTrue(muted.clips().get(1).muted());
        assertFalse(muted.clips().get(2).muted());
        var unmuted = muted.toggleMuted(java.util.Set.of(a.id(),b.id()));
        assertFalse(unmuted.clips().get(0).muted());
        assertFalse(unmuted.clips().get(1).muted());
        var normalized = lane.normalizeSelectedGain(java.util.Set.of(a.id(),b.id()), 1.0);
        assertEquals(0.5, normalized.clips().get(0).gain(), 1e-9);
        assertEquals(1.0, normalized.clips().get(1).gain(), 1e-9);
        assertEquals(0.25, normalized.clips().get(2).gain(), 1e-9);
        assertThrows(IllegalArgumentException.class, () -> lane.normalizeSelectedGain(java.util.Set.of(a.id()), 5.0));
    }
    @Test void moveSelectionToTickKeepsGroupOffsetsAndClipProperties() {
        var a = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 100, 100, 0.7, true, 20, 10, 15);
        var b = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 400, 200, 1.2, false, 30, 5, 25);
        var untouched = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 900, 100, 1, false);
        var lane = new Playlist(UUID.randomUUID(), "Move group", List.of(a,b,untouched));
        var moved = lane.moveSelectionToTick(java.util.Set.of(a.id(),b.id()), 1000);
        var movedA = moved.clips().stream().filter(c -> c.id().equals(a.id())).findFirst().orElseThrow();
        var movedB = moved.clips().stream().filter(c -> c.id().equals(b.id())).findFirst().orElseThrow();
        assertEquals(1000, movedA.startTick());
        assertEquals(1300, movedB.startTick());
        assertEquals(a.sourceOffsetTicks(), movedA.sourceOffsetTicks());
        assertEquals(a.fadeInTicks(), movedA.fadeInTicks());
        assertEquals(a.fadeOutTicks(), movedA.fadeOutTicks());
        assertEquals(a.gain(), movedA.gain());
        assertEquals(a.muted(), movedA.muted());
        assertEquals(untouched, moved.clips().stream().filter(c -> c.id().equals(untouched.id())).findFirst().orElseThrow());
        assertThrows(IllegalArgumentException.class,
                () -> lane.moveSelectionToTick(java.util.Set.of(a.id()), -1));
        assertThrows(IllegalArgumentException.class,
                () -> lane.moveSelectionToTick(java.util.Set.of(a.id(), UUID.randomUUID()), 10));
    }
    @Test void selectedGainPresetsSetAbsoluteGainAndPreserveClipState() {
        var a = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 0, 300, 0.4, true, 20, 10, 20);
        var b = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 400, 200, 1.7, false, 40, 0, 0);
        var lane = new Playlist(UUID.randomUUID(), "Gain", List.of(a,b));
        var result = lane.setSelectedGain(java.util.Set.of(a.id(),b.id()), 1.5);
        assertEquals(1.5, result.clips().get(0).gain(), 1e-9);
        assertEquals(1.5, result.clips().get(1).gain(), 1e-9);
        assertEquals(a.muted(), result.clips().get(0).muted());
        assertEquals(a.fadeInTicks(), result.clips().get(0).fadeInTicks());
        assertEquals(a.fadeOutTicks(), result.clips().get(0).fadeOutTicks());
        assertSame(lane, lane.setSelectedGain(java.util.Set.of(), 1.0));
        assertThrows(IllegalArgumentException.class, () -> lane.setSelectedGain(java.util.Set.of(a.id()), 4.1));
        assertThrows(IllegalArgumentException.class, () -> lane.setSelectedGain(java.util.Set.of(UUID.randomUUID()), 1.0));
    }

    @Test void selectedFadeSettersClampOpposingFadeAndClearBoth() {
        var a = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 0, 100, 1, false, 0, 30, 30);
        var b = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 200, 80, 1, false, 0, 10, 10);
        var lane = new Playlist(UUID.randomUUID(), "Fades", List.of(a,b));
        var fadeIn = lane.setSelectedFadeIn(java.util.Set.of(a.id(),b.id()), 75);
        assertEquals(75, fadeIn.clips().get(0).fadeInTicks());
        assertEquals(25, fadeIn.clips().get(0).fadeOutTicks());
        assertEquals(75, fadeIn.clips().get(1).fadeInTicks());
        assertEquals(5, fadeIn.clips().get(1).fadeOutTicks());
        var fadeOut = fadeIn.setSelectedFadeOut(java.util.Set.of(a.id(),b.id()), 80);
        assertEquals(20, fadeOut.clips().get(0).fadeInTicks());
        assertEquals(80, fadeOut.clips().get(0).fadeOutTicks());
        assertEquals(0, fadeOut.clips().get(1).fadeInTicks());
        assertEquals(80, fadeOut.clips().get(1).fadeOutTicks());
        var cleared = fadeOut.clearSelectedFades(java.util.Set.of(a.id(),b.id()));
        assertEquals(0, cleared.clips().get(0).fadeInTicks());
        assertEquals(0, cleared.clips().get(0).fadeOutTicks());
        assertThrows(IllegalArgumentException.class, () -> lane.setSelectedFadeIn(java.util.Set.of(a.id()), -1));
        assertThrows(IllegalArgumentException.class, () -> lane.setSelectedFadeOut(java.util.Set.of(a.id(), UUID.randomUUID()), 10));
    }

    @Test void selectedMuteCanBeForcedOnOrOffWithoutChangingOtherClips() {
        var a = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 0, 100, 1, false);
        var b = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 100, 100, 1, true);
        var other = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 200, 100, 1, false);
        var lane = new Playlist(UUID.randomUUID(), "Mute group", List.of(a,b,other));
        var muted = lane.setSelectedMuted(java.util.Set.of(a.id(),b.id()), true);
        assertTrue(muted.clips().get(0).muted());
        assertTrue(muted.clips().get(1).muted());
        assertFalse(muted.clips().get(2).muted());
        var unmuted = muted.setSelectedMuted(java.util.Set.of(a.id(),b.id()), false);
        assertFalse(unmuted.clips().get(0).muted());
        assertFalse(unmuted.clips().get(1).muted());
        assertSame(lane, lane.setSelectedMuted(java.util.Set.of(), true));
    }
    @Test void selectedLengthChangesAllRegionsAndClampsFadeDurations() {
        var a = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 0, 300, 1, false, 10, 100, 100);
        var b = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 400, 200, 1, true, 20, 50, 50);
        var lane = new Playlist(UUID.randomUUID(), "Length", List.of(a,b));
        var resized = lane.setSelectedLength(java.util.Set.of(a.id(),b.id()), 120);
        assertEquals(120, resized.clips().get(0).lengthTicks());
        assertEquals(100, resized.clips().get(0).fadeInTicks());
        assertEquals(20, resized.clips().get(0).fadeOutTicks());
        assertEquals(120, resized.clips().get(1).lengthTicks());
        assertEquals(50, resized.clips().get(1).fadeInTicks());
        assertEquals(50, resized.clips().get(1).fadeOutTicks());
        assertEquals(a.startTick(), resized.clips().get(0).startTick());
        assertEquals(a.sourceOffsetTicks(), resized.clips().get(0).sourceOffsetTicks());
        assertThrows(IllegalArgumentException.class, () -> lane.setSelectedLength(java.util.Set.of(a.id()), 0));
        assertThrows(IllegalArgumentException.class, () -> lane.setSelectedLength(java.util.Set.of(UUID.randomUUID()), 120));
    }

    @Test void selectedFadeScalingPreservesShapeAndClampsToClipLength() {
        var a = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 0, 100, 1, false, 0, 20, 20);
        var b = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 200, 100, 1, false, 0, 30, 30);
        var lane = new Playlist(UUID.randomUUID(), "Fade scale", List.of(a,b));
        var expanded = lane.scaleSelectedFades(java.util.Set.of(a.id(),b.id()), 1.5);
        assertEquals(30, expanded.clips().get(0).fadeInTicks());
        assertEquals(30, expanded.clips().get(0).fadeOutTicks());
        assertEquals(45, expanded.clips().get(1).fadeInTicks());
        assertEquals(45, expanded.clips().get(1).fadeOutTicks());
        var tight = expanded.scaleSelectedFades(java.util.Set.of(a.id(),b.id()), 0.5);
        assertEquals(15, tight.clips().get(0).fadeInTicks());
        assertEquals(15, tight.clips().get(0).fadeOutTicks());
        var clamped = lane.scaleSelectedFades(java.util.Set.of(a.id()), 10.0);
        assertEquals(100, clamped.clips().get(0).fadeInTicks() + clamped.clips().get(0).fadeOutTicks());
        assertThrows(IllegalArgumentException.class, () -> lane.scaleSelectedFades(java.util.Set.of(a.id()), -1));
    }

}
