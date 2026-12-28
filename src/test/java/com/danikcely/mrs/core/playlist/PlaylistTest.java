package com.danikcely.mrs.core.playlist;

import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class PlaylistTest {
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
        var clip = new PlaylistClip(UUID.randomUUID(), UUID.randomUUID(), 0, 960, 1.25, false);
        var playlist = new Playlist(UUID.randomUUID(), "Main", List.of(clip));
        var duplicated = playlist.duplicate(clip.id(), 1920);
        assertEquals(2, duplicated.clips().size());
        var copy = duplicated.clips().stream().filter(c -> !c.id().equals(clip.id())).findFirst().orElseThrow();
        assertNotEquals(clip.id(), copy.id());
        assertEquals(clip.sourceId(), copy.sourceId());
        assertEquals(1920, copy.startTick());
        assertEquals(clip.lengthTicks(), copy.lengthTicks());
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
}
