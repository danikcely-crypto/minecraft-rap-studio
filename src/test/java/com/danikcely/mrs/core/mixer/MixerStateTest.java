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

    @Test void channelEditsAndRemovalPreserveEffectChains() {
        UUID master = UUID.randomUUID();
        UUID drums = UUID.randomUUID();
        MixerEffect delay = MixerEffect.delay(180.0, 0.4, 0.3);
        MixerEffect masterEffect = MixerEffect.eq(800.0, 2.0, 0.5);
        MixerChannel masterChannel = new MixerChannel(master, "Master", 1, 0, false, false, List.of())
                .withEffect(masterEffect);
        MixerChannel drumsChannel = new MixerChannel(drums, "Drums", 1, 0, false, false, List.of())
                .withEffect(delay);
        MixerState state = new MixerState(List.of(masterChannel, drumsChannel), master);
        assertEquals(List.of(delay), state.channel(drums).withVolume(0.7).effects());
        assertEquals(List.of(masterEffect), state.removeChannel(drums).channel(master).effects());
        assertTrue(new MixerChannel(UUID.randomUUID(), "Legacy", 1, 0, false, false, List.of())
                .effects().isEmpty(), "The original constructor remains backwards compatible");
    }

    @Test void updatingEffectParametersPreservesItsChainSlot() {
        MixerEffect eq = MixerEffect.eq(1000.0, 2.0, 0.5);
        MixerEffect delay = MixerEffect.delay(200.0, 0.3, 0.25);
        MixerEffect reverb = MixerEffect.reverb(0.6, 0.2);
        MixerChannel channel = new MixerChannel(UUID.randomUUID(), "Bus", 1, 0, false, false, List.of())
                .withEffect(eq).withEffect(delay).withEffect(reverb);
        MixerChannel updated = channel.replaceEffect(delay.withDelayMs(450.0));
        assertEquals(List.of(eq, delay.withDelayMs(450.0), reverb), updated.effects());
        assertEquals(List.of(eq, delay, reverb), channel.effects());
        assertThrows(IllegalArgumentException.class, () -> channel.replaceEffect(MixerEffect.eq(400.0, 1.0, 0.5)));
    }
    @Test void effectChainsCanBeReorderedWithoutChangingEffectIdentity() {
        MixerEffect eq = MixerEffect.eq(1000.0, 2.0, 0.5);
        MixerEffect delay = MixerEffect.delay(200.0, 0.3, 0.25);
        MixerEffect reverb = MixerEffect.reverb(0.6, 0.2);
        MixerChannel channel = new MixerChannel(UUID.randomUUID(), "Bus", 1, 0, false, false, List.of())
                .withEffect(eq).withEffect(delay).withEffect(reverb);
        MixerChannel moved = channel.moveEffect(reverb.id(), 0);
        assertEquals(List.of(reverb, eq, delay), moved.effects());
        assertEquals(List.of(eq, delay, reverb), channel.effects(), "Original immutable chain remains unchanged");
        assertThrows(IllegalArgumentException.class, () -> channel.moveEffect(UUID.randomUUID(), 0));
        assertThrows(IndexOutOfBoundsException.class, () -> channel.moveEffect(eq.id(), 3));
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

    @Test void canAddAndRemoveSendsWithoutMutatingOriginalGraph() {
        UUID master = UUID.randomUUID();
        UUID lead = UUID.randomUUID();
        var initial = new MixerState(List.of(
                new MixerChannel(master, "Master", 1, 0, false, false, List.of()),
                new MixerChannel(lead, "Lead", 1, 0, false, false, List.of())
        ), master);

        var routed = initial.withSend(lead, new MixerSend(master, 0.5, false));
        assertEquals(0.5, routed.channel(lead).sends().getFirst().level());
        assertTrue(initial.channel(lead).sends().isEmpty());

        var removed = routed.withoutSend(lead, master);
        assertTrue(removed.channel(lead).sends().isEmpty());
        assertEquals(1, routed.channel(lead).sends().size());
    }

    @Test void sendParametersCanBeEditedImmutably() {
        UUID target = UUID.randomUUID();
        MixerSend original = new MixerSend(target, 0.4, false);
        MixerSend changed = original.withLevel(0.75).withPreFader(true);
        assertEquals(target, changed.targetChannelId());
        assertEquals(0.75, changed.level());
        assertTrue(changed.preFader());
        assertEquals(0.4, original.level());
        assertFalse(original.preFader());
        assertThrows(IllegalArgumentException.class, () -> original.withLevel(1.1));
    }
    @Test void rejectsSendRoutingThatCreatesFeedback() {
        UUID master = UUID.randomUUID();
        UUID insert = UUID.randomUUID();
        var state = new MixerState(List.of(
                new MixerChannel(master, "Master", 1, 0, false, false,
                        List.of(new MixerSend(insert, 0.5, false))),
                new MixerChannel(insert, "Insert", 1, 0, false, false, List.of())
        ), master);
        assertThrows(IllegalArgumentException.class,
                () -> state.withSend(insert, new MixerSend(master, 0.5, false)));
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

    @Test void rejectsSelfRoutingAndDuplicateChannelIds() {
        UUID master = UUID.randomUUID();
        assertThrows(IllegalArgumentException.class, () -> new MixerState(List.of(
                new MixerChannel(master, "Master", 1, 0, false, false,
                        List.of(new MixerSend(master, 0.5, false)))), master));
        MixerChannel first = new MixerChannel(master, "First", 1, 0, false, false, List.of());
        MixerChannel duplicate = new MixerChannel(master, "Second", 1, 0, false, false, List.of());
        assertThrows(IllegalArgumentException.class, () -> new MixerState(List.of(first, duplicate), master));
    }

    @Test void removingChannelAlsoRemovesEveryIncomingSend() {
        UUID master = UUID.randomUUID(), bus = UUID.randomUUID(), drums = UUID.randomUUID(), bass = UUID.randomUUID();
        MixerState state = new MixerState(List.of(
                new MixerChannel(master, "Master", 1, 0, false, false, List.of()),
                new MixerChannel(bus, "Bus", 1, 0, false, false, List.of()),
                new MixerChannel(drums, "Drums", 1, 0, false, false, List.of(new MixerSend(bus, 0.5, false))),
                new MixerChannel(bass, "Bass", 1, 0, false, false, List.of(new MixerSend(bus, 0.7, true)))
        ), master);
        MixerState updated = state.removeChannel(bus);
        assertTrue(updated.channel(drums).sends().isEmpty());
        assertTrue(updated.channel(bass).sends().isEmpty());
        assertEquals(4, state.channels().size(), "Removing a channel must not mutate the source graph");
    }

    @Test void replacingSendKeepsChannelEffectsAndOtherControls() {
        UUID master = UUID.randomUUID(), bus = UUID.randomUUID(), returnId = UUID.randomUUID();
        MixerEffect eq = MixerEffect.eq(900, 2, 0.4);
        MixerChannel source = new MixerChannel(bus, "Bus", 0.8, -0.2, false, true, List.of(), List.of(eq));
        MixerState state = new MixerState(List.of(
                new MixerChannel(master, "Master", 1, 0, false, false, List.of()), source,
                new MixerChannel(returnId, "Return", 1, 0, false, false, List.of())
        ), master);
        MixerChannel updated = state.withSend(bus, new MixerSend(returnId, 0.6, true)).channel(bus);
        assertEquals(List.of(eq), updated.effects());
        assertEquals(0.8, updated.volume());
        assertEquals(-0.2, updated.pan());
        assertTrue(updated.solo());
        assertEquals(returnId, updated.sends().getFirst().targetChannelId());
    }

    @Test void immutableGraphSnapshotsDoNotShareMutableChannelLists() {
        UUID master = UUID.randomUUID(), insert = UUID.randomUUID();
        var input = new java.util.ArrayList<MixerChannel>();
        input.add(new MixerChannel(master, "Master", 1, 0, false, false, List.of()));
        MixerState state = new MixerState(input, master);
        input.add(new MixerChannel(insert, "Insert", 1, 0, false, false, List.of()));
        assertEquals(1, state.channels().size());
        assertThrows(UnsupportedOperationException.class, () -> state.channels().clear());
    }

    @Test void addingSendThatWouldCreateLongerFeedbackCycleIsRejected() {
        UUID master = UUID.randomUUID(), a = UUID.randomUUID(), b = UUID.randomUUID(), c = UUID.randomUUID();
        MixerState state = new MixerState(List.of(
                new MixerChannel(master, "Master", 1, 0, false, false, List.of()),
                new MixerChannel(a, "A", 1, 0, false, false, List.of(new MixerSend(b, 1, false))),
                new MixerChannel(b, "B", 1, 0, false, false, List.of(new MixerSend(c, 1, false))),
                new MixerChannel(c, "C", 1, 0, false, false, List.of())
        ), master);
        assertThrows(IllegalArgumentException.class,
                () -> state.withSend(c, new MixerSend(a, 0.5, false)));
        assertTrue(state.channel(c).sends().isEmpty());
    }

}
