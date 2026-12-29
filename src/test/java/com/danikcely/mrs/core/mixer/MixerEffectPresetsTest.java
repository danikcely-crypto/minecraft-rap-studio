package com.danikcely.mrs.core.mixer;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class MixerEffectPresetsTest {
    @Test void addsVocalChainInSignalFlowOrderWithConservativeStartingValues() {
        MixerChannel empty = new MixerChannel(UUID.randomUUID(), "Lead Vocal", 1.0, 0.0,
                false, false, List.of());
        MixerChannel vocal = MixerEffectPresets.addVocalChain(empty);

        assertEquals(List.of(MixerEffect.Type.GATE, MixerEffect.Type.HIGH_PASS, MixerEffect.Type.EQ,
                        MixerEffect.Type.COMPRESSOR, MixerEffect.Type.DE_ESSER,
                        MixerEffect.Type.SATURATION),
                vocal.effects().stream().map(MixerEffect::type).toList());
        assertEquals(-48.0, vocal.effects().get(0).gateThresholdDb(), 0.0001);
        assertEquals(85.0, vocal.effects().get(1).frequencyHz(), 0.0001);
        assertEquals(240.0, vocal.effects().get(2).frequencyHz(), 0.0001);
        assertEquals(-18.0, vocal.effects().get(3).gainDb(), 0.0001);
        assertEquals(6500.0, vocal.effects().get(4).frequencyHz(), 0.0001);
        assertEquals(3.0, vocal.effects().get(5).saturationDriveDb(), 0.0001);
        assertEquals(empty.id(), vocal.id());
        assertEquals(empty.name(), vocal.name());
    }

    @Test void vocalPresetIsIdempotentAndDoesNotDuplicateEffects() {
        MixerChannel empty = new MixerChannel(UUID.randomUUID(), "Double", 1.0, 0.0,
                false, false, List.of());
        MixerChannel first = MixerEffectPresets.addVocalChain(empty);
        MixerChannel second = MixerEffectPresets.addVocalChain(first);

        assertSame(first, second, "Applying the same starter chain twice should be a no-op");
        assertEquals(6, second.effects().size());
    }

    @Test void masterChainAddsGlueCompressionBeforeTruePeakLimiting() {
        MixerChannel empty = new MixerChannel(UUID.randomUUID(), "Master", 1.0, 0.0,
                false, false, List.of());
        MixerChannel master = MixerEffectPresets.addMasterChain(empty);

        assertEquals(List.of(MixerEffect.Type.COMPRESSOR, MixerEffect.Type.LIMITER),
                master.effects().stream().map(MixerEffect::type).toList());
        assertEquals(-8.0, master.effects().get(0).gainDb(), 0.0001);
        assertEquals(25.0, master.effects().get(0).compressorAttackMs(), 0.0001);
        assertEquals(-1.0, master.effects().get(1).gainDb(), 0.0001);
        assertEquals(1.0, master.effects().get(1).limiterLookAheadMs(), 0.0001);
    }

    @Test void masterChainIsIdempotent() {
        MixerChannel empty = new MixerChannel(UUID.randomUUID(), "Master", 1.0, 0.0,
                false, false, List.of());
        MixerChannel first = MixerEffectPresets.addMasterChain(empty);
        assertSame(first, MixerEffectPresets.addMasterChain(first));
    }

    @Test void masterChainInsertsMissingCompressorBeforeExistingLimiterWithoutReplacingIt() {
        MixerEffect delay = MixerEffect.delay(320.0, 0.2, 0.15);
        MixerEffect customLimiter = MixerEffect.limiter(-3.0, 240.0, 5.0, 0.75);
        MixerChannel original = new MixerChannel(UUID.randomUUID(), "Master", 1.0, 0.0,
                false, false, List.of()).withEffects(List.of(delay, customLimiter));

        MixerChannel updated = MixerEffectPresets.addMasterChain(original);

        assertEquals(List.of(MixerEffect.Type.DELAY, MixerEffect.Type.COMPRESSOR, MixerEffect.Type.LIMITER),
                updated.effects().stream().map(MixerEffect::type).toList());
        assertSame(delay, updated.effects().get(0));
        assertSame(customLimiter, updated.effects().get(2));
        assertEquals(5.0, updated.effects().get(2).limiterLookAheadMs(), 0.0001);
    }

    @Test void vocalPresetPreservesExistingEffectsAndTheirUserSettingsAndRelativeOrder() {
        MixerEffect customEq = MixerEffect.eq(420.0, -8.0, 0.65);
        MixerEffect delay = MixerEffect.delay(320.0, 0.2, 0.15);
        MixerChannel channel = new MixerChannel(UUID.randomUUID(), "Adlibs", 0.8, -0.2,
                true, false, List.of()).withEffects(List.of(delay, customEq));

        MixerChannel updated = MixerEffectPresets.addVocalChain(channel);

        assertEquals(7, updated.effects().size());
        assertTrue(updated.effects().indexOf(delay) < updated.effects().indexOf(customEq),
                "Existing effects must retain their relative order");
        assertEquals(delay, updated.effects().stream()
                .filter(effect -> effect.type() == MixerEffect.Type.DELAY).findFirst().orElseThrow());
        assertEquals(customEq, updated.effects().stream()
                .filter(effect -> effect.type() == MixerEffect.Type.EQ).findFirst().orElseThrow());
        assertEquals(List.of(MixerEffect.Type.DELAY, MixerEffect.Type.GATE, MixerEffect.Type.HIGH_PASS, MixerEffect.Type.EQ,
                        MixerEffect.Type.COMPRESSOR, MixerEffect.Type.DE_ESSER, MixerEffect.Type.SATURATION),
                updated.effects().stream().map(MixerEffect::type).toList());
        assertTrue(updated.muted());
        assertEquals(channel.volume(), updated.volume());
        assertEquals(channel.pan(), updated.pan());
    }
}
