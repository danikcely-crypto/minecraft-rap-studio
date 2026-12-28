package com.danikcely.mrs.core.project;

import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class StudioProjectTest {
    private Track track(String name) {
        return new Track(UUID.randomUUID(), name, TrackType.INSTRUMENT, false, false, List.of());
    }

    @Test void addsReplacesAndRemovesTracksImmutably() {
        var original = StudioProject.createEmpty("Demo");
        var drums = track("Drums");
        var withTrack = original.addTrack(drums);
        assertEquals(1, withTrack.tracks().size());
        var renamed = new Track(drums.id(), "808", drums.type(), drums.muted(), drums.solo(), drums.clips());
        var replaced = withTrack.replaceTrack(renamed);
        assertEquals("808", replaced.track(drums.id()).name());
        assertEquals("Drums", withTrack.track(drums.id()).name());
        assertTrue(replaced.removeTrack(drums.id()).tracks().isEmpty());
    }

    @Test void rejectsDuplicateTrackIdsAndUnknownTrackEdits() {
        var track = track("Lead");
        assertThrows(IllegalArgumentException.class, () -> new StudioProject(
                UUID.randomUUID(), "Bad", 120, 4, 4, List.of(track, track)));
        var project = StudioProject.createEmpty("Demo");
        assertThrows(IllegalArgumentException.class, () -> project.addTrack(track).addTrack(track));
        assertThrows(IllegalArgumentException.class, () -> project.removeTrack(UUID.randomUUID()));
    }

    @Test void editsProjectSettingsWithoutMutatingOriginal() {
        var original = StudioProject.createEmpty("Draft");
        var changed = original.withName("Final").withTempo(92).withTimeSignature(7, 8);
        assertEquals("Final", changed.name());
        assertEquals(92, changed.bpm());
        assertEquals(7, changed.timeSignatureNumerator());
        assertEquals(8, changed.timeSignatureDenominator());
        assertEquals("Draft", original.name());
        assertEquals(140, original.bpm());
    }

    @Test void validatesTrackLookup() {
        var track = track("Bass");
        var project = StudioProject.createEmpty("Demo").addTrack(track);
        assertEquals(track, project.track(track.id()));
        assertThrows(IllegalArgumentException.class, () -> project.track(UUID.randomUUID()));
    }
}
