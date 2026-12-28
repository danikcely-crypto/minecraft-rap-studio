package com.danikcely.mrs.core.mixer;

import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class MixerAudioProcessorTest {
    @Test void appliesChannelAndMasterGain() {
        UUID masterId = UUID.randomUUID();
        UUID vocalId = UUID.randomUUID();
        MixerChannel master = new MixerChannel(masterId, "Master", 0.5, 0, false, false, List.of());
        MixerChannel vocal = new MixerChannel(vocalId, "Vocal", 0.5, 0, false, false, List.of());
        MixerState state = new MixerState(List.of(master, vocal), masterId);
        float[] audio = {1.0f, -1.0f};
        MixerAudioProcessor.processStereo(audio, state, vocal);
        assertEquals(0.25f, audio[0], 0.0001f);
        assertEquals(-0.25f, audio[1], 0.0001f);
    }

    @Test void hardPanSilencesOppositeSide() {
        UUID masterId = UUID.randomUUID();
        UUID channelId = UUID.randomUUID();
        MixerChannel master = new MixerChannel(masterId, "Master", 1, 0, false, false, List.of());
        MixerChannel right = new MixerChannel(channelId, "Right", 1, 1, false, false, List.of());
        float[] audio = {0.5f, 0.5f};
        MixerAudioProcessor.processStereo(audio, new MixerState(List.of(master, right), masterId), right);
        assertEquals(0.0f, audio[0], 0.0001f);
        assertEquals(0.5f * (float)Math.sqrt(2.0), audio[1], 0.0001f);
    }

    @Test void muteAndSoloSilenceNonAudibleChannels() {
        UUID masterId = UUID.randomUUID();
        UUID oneId = UUID.randomUUID();
        UUID twoId = UUID.randomUUID();
        MixerChannel master = new MixerChannel(masterId, "Master", 1, 0, false, false, List.of());
        MixerChannel one = new MixerChannel(oneId, "One", 1, 0, false, false, List.of());
        MixerChannel two = new MixerChannel(twoId, "Two", 1, 0, false, true, List.of());
        MixerState state = new MixerState(List.of(master, one, two), masterId);
        float[] audio = {0.7f, 0.7f};
        MixerAudioProcessor.processStereo(audio, state, one);
        assertArrayEquals(new float[]{0, 0}, audio);
    }

    @Test void masterBusAppliesGainAndMuteWithoutReapplyingSoloFiltering() {
        UUID masterId = UUID.randomUUID();
        UUID insertId = UUID.randomUUID();
        MixerChannel master = new MixerChannel(masterId, "Master", 0.25, 0, false, false, List.of());
        MixerChannel insert = new MixerChannel(insertId, "Insert", 1, 0, false, false, List.of());
        MixerState state = new MixerState(List.of(master, insert), masterId);
        float[] audio = {0.8f, -0.8f};
        MixerAudioProcessor.processMasterStereo(audio, state);
        assertArrayEquals(new float[]{0.2f, -0.2f}, audio, 0.0001f);

        MixerState muted = state.replaceChannel(master.withMute(true));
        float[] silence = {0.8f, -0.8f};
        MixerAudioProcessor.processMasterStereo(silence, muted);
        assertArrayEquals(new float[]{0, 0}, silence);

        MixerState insertSolo = state.replaceChannel(insert.withSolo(true));
        float[] soloMix = {0.8f, -0.8f};
        MixerAudioProcessor.processMasterStereo(soloMix, insertSolo);
        assertArrayEquals(new float[]{0.8f, -0.8f}, soloMix,
                "Solo filtering happens at the lane stage, not again on the master bus");
    }

    @Test void clampsOutputAndRejectsOddBufferLength() {
        UUID masterId = UUID.randomUUID();
        UUID channelId = UUID.randomUUID();
        MixerChannel master = new MixerChannel(masterId, "Master", 2, 0, false, false, List.of());
        MixerChannel channel = new MixerChannel(channelId, "Channel", 2, 0, false, false, List.of());
        MixerState state = new MixerState(List.of(master, channel), masterId);
        float[] audio = {1, -1};
        MixerAudioProcessor.processStereo(audio, state, channel);
        assertArrayEquals(new float[]{1, -1}, audio);
        assertThrows(IllegalArgumentException.class,
                () -> MixerAudioProcessor.processStereo(new float[]{1}, state, channel));
    }
}
