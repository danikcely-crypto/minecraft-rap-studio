package com.danikcely.mrs.core.mixer;

import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class MixerStateTest {
    @Test void validatesSendTargetsAndSoloState() {
        UUID master = UUID.randomUUID();
        UUID drums = UUID.randomUUID();
        var state = new MixerState(List.of(
                new MixerChannel(master, "Master", 1, 0, false, false, List.of()),
                new MixerChannel(drums, "Drums", 1, 0, false, true,
                        List.of(new MixerSend(master, 0.8, false)))
        ), master);
        assertTrue(state.isAudible(drums));
        assertFalse(state.isAudible(master));
    }

    @Test void rejectsFeedbackRouting() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        assertThrows(IllegalArgumentException.class, () -> new MixerState(List.of(
                new MixerChannel(a, "A", 1, 0, false, false, List.of(new MixerSend(b, 1, false))),
                new MixerChannel(b, "B", 1, 0, false, false, List.of(new MixerSend(a, 1, false)))
        ), a));
    }

    @Test void rejectsUnknownSendTarget() {
        UUID master = UUID.randomUUID();
        assertThrows(IllegalArgumentException.class, () -> new MixerState(List.of(
                new MixerChannel(master, "Master", 1, 0, false, false,
                        List.of(new MixerSend(UUID.randomUUID(), 1, false)))
        ), master));
    }

    @Test void addReplaceAndRemoveChannelsPreserveGraphValidity() {
        UUID master = UUID.randomUUID();
        UUID drums = UUID.randomUUID();
        var initial = new MixerState(List.of(new MixerChannel(master, "Master", 1, 0, false, false, List.of())), master);
        var withDrums = initial.addChannel(new MixerChannel(drums, "Drums", 1, 0, false, false,
                List.of(new MixerSend(master, 0.7, false))));
        assertEquals(2, withDrums.channels().size());
        var changed = withDrums.replaceChannel(withDrums.channel(drums).withVolume(0.5));
        assertEquals(0.5, changed.channel(drums).volume());
        var removed = changed.removeChannel(drums);
        assertEquals(1, removed.channels().size());
        assertTrue(removed.channel(master).sends().isEmpty());
        assertEquals(2, withDrums.channels().size(), "Original graph remains unchanged");
    }

    @Test void rejectsRemovingMasterAndAddingDuplicateIds() {
        UUID master = UUID.randomUUID();
        var initial = new MixerState(List.of(new MixerChannel(master, "Master", 1, 0, false, false, List.of())), master);
        assertThrows(IllegalArgumentException.class, () -> initial.removeChannel(master));
        assertThrows(IllegalArgumentException.class, () -> initial.addChannel(initial.channel(master)));
    }

    @Test void canChangeMasterOnlyToAnExistingChannel() {
        UUID master = UUID.randomUUID();
        UUID bus = UUID.randomUUID();
        var state = new MixerState(List.of(
                new MixerChannel(master, "Master", 1, 0, false, false, List.of()),
                new MixerChannel(bus, "Bus", 1, 0, false, false, List.of())
        ), master);
        assertEquals(bus, state.withMaster(bus).masterChannelId());
        assertThrows(IllegalArgumentException.class, () -> state.withMaster(UUID.randomUUID()));
    }
}
