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
}
