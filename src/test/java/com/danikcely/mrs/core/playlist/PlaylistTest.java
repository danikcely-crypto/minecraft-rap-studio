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
}
