package com.danikcely.mrs.core.mixer;

import java.util.Objects;
import java.util.UUID;

/** Immutable parameters for one insert or master-bus DSP effect. */
public record MixerEffect(UUID id, Type type, boolean enabled, double wet,
                          double frequencyHz, double gainDb, double delayMs,
                          double feedback, double roomSize) {
    public enum Type { EQ, LOW_SHELF, HIGH_SHELF, DELAY, REVERB, CHORUS, TREMOLO, STEREO_WIDTH, AUTO_PAN, LIMITER, DC_BLOCKER, COMPRESSOR, GATE, SATURATION, BIT_CRUSHER, DE_ESSER, HIGH_PASS }

    public MixerEffect {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(type, "type");
        if (!Double.isFinite(wet) || wet < 0.0 || wet > 1.0)
            throw new IllegalArgumentException("Effect wet amount must be between 0 and 1.");
        boolean modulation = type == Type.CHORUS || type == Type.TREMOLO || type == Type.AUTO_PAN;
        double minimumRate = modulation ? 0.05 : 20.0;
        double maximumRate = modulation ? 20.0 : 20000.0;
        if (!Double.isFinite(frequencyHz) || frequencyHz < minimumRate || frequencyHz > maximumRate)
            throw new IllegalArgumentException("Effect frequency/rate is outside its supported range.");
        if (!Double.isFinite(gainDb) || gainDb < -24.0 || gainDb > 24.0)
            throw new IllegalArgumentException("EQ gain must be between -24 and 24 dB.");
        if (!Double.isFinite(delayMs) || delayMs < 1.0 || delayMs > 2000.0)
            throw new IllegalArgumentException("Delay time must be between 1 and 2000 ms.");
        if (!Double.isFinite(feedback) || feedback < 0.0 || feedback > 0.95)
            throw new IllegalArgumentException("Delay feedback must be between 0 and 0.95.");
        if (!Double.isFinite(roomSize) || roomSize < 0.0 || roomSize > 1.0)
            throw new IllegalArgumentException("Reverb room size must be between 0 and 1.");
    }

    /** Chorus: modulation rate in Hz and depth in roomSize (0..1). */
    public static MixerEffect chorus(double rateHz, double depth, double wet) {
        return new MixerEffect(UUID.randomUUID(), Type.CHORUS, true, wet, rateHz, 0.0, 18.0, 0.25, depth);
    }

    /** Tremolo: modulation rate in Hz and depth in roomSize (0..1). */
    public static MixerEffect tremolo(double rateHz, double depth, double wet) {
        return new MixerEffect(UUID.randomUUID(), Type.TREMOLO, true, wet, rateHz, 0.0, 250.0, 0.25, depth);
    }

    /** Auto pan: modulation rate in Hz and depth in roomSize (0..1). */
    public static MixerEffect autoPan(double rateHz, double depth, double wet) {
        return new MixerEffect(UUID.randomUUID(), Type.AUTO_PAN, true, wet, rateHz, 0.0, 250.0, 0.25, depth);
    }

    /** Stereo width: roomSize is the normalized width amount (0..1 => 0..2). */
    public static MixerEffect stereoWidth(double width, double wet) {
        return new MixerEffect(UUID.randomUUID(), Type.STEREO_WIDTH, true, wet, 1000.0, 0.0, 250.0, 0.25, width);
    }

    /** Two-pole Butterworth high-pass filter. frequencyHz stores the cutoff. */
    public static MixerEffect highPass(double cutoffHz, double wet) {
        return new MixerEffect(UUID.randomUUID(), Type.HIGH_PASS, true, wet,
                cutoffHz, 0.0, 250.0, 0.25, 0.5);
    }

    /** Parametric peaking EQ. The legacy 3-argument factory keeps its original Q of 0.707. */
    public static MixerEffect eq(double frequencyHz, double gainDb, double wet) {
        return eq(frequencyHz, gainDb, 0.7071067811865476, wet);
    }

    /**
     * Parametric peaking EQ with a user-selectable resonance. Q is stored in the
     * existing roomSize field using a logarithmic 0.25..2.0 mapping, so .mcrap
     * archives retain the setting without a schema/version migration.
     */
    public static MixerEffect eq(double frequencyHz, double gainDb, double q, double wet) {
        validateEqQ(q);
        return new MixerEffect(UUID.randomUUID(), Type.EQ, true, wet,
                frequencyHz, gainDb, 250.0, 0.25, encodeEqQ(q));
    }

    public static MixerEffect lowShelf(double frequencyHz, double gainDb, double slope, double wet) {
        return shelf(Type.LOW_SHELF, frequencyHz, gainDb, slope, wet);
    }

    public static MixerEffect highShelf(double frequencyHz, double gainDb, double slope, double wet) {
        return shelf(Type.HIGH_SHELF, frequencyHz, gainDb, slope, wet);
    }

    private static MixerEffect shelf(Type type, double frequencyHz, double gainDb, double slope, double wet) {
        if (type != Type.LOW_SHELF && type != Type.HIGH_SHELF)
            throw new IllegalArgumentException("A shelf filter type is required.");
        if (!Double.isFinite(slope) || slope < 0.25 || slope > 1.0)
            throw new IllegalArgumentException("Shelf slope must be between 0.25 and 1.0.");
        double encodedSlope = (slope - 0.25) / 0.75;
        return new MixerEffect(UUID.randomUUID(), type, true, wet,
                frequencyHz, gainDb, 250.0, 0.25, encodedSlope);
    }

    private void requireShelf() {
        if (type != Type.LOW_SHELF && type != Type.HIGH_SHELF)
            throw new IllegalStateException("Slope is only available on a shelf filter.");
    }

    public double shelfSlope() {
        requireShelf();
        return 0.25 + roomSize * 0.75;
    }

    public MixerEffect withShelfSlope(double value) {
        requireShelf();
        if (!Double.isFinite(value) || value < 0.25 || value > 1.0)
            throw new IllegalArgumentException("Shelf slope must be between 0.25 and 1.0.");
        return withRoomSize((value - 0.25) / 0.75);
    }



    private static void validateEqQ(double q) {
        if (!Double.isFinite(q) || q < 0.25 || q > 2.0)
            throw new IllegalArgumentException("EQ Q must be between 0.25 and 2.0.");
    }

    private static double encodeEqQ(double q) {
        return Math.log(q / 0.25) / Math.log(8.0);
    }

    private void requireEq() {
        if (type != Type.EQ) throw new IllegalStateException("Q is only available on a parametric EQ effect.");
    }

    public double eqQ() {
        requireEq();
        return 0.25 * Math.pow(8.0, roomSize);
    }

    public MixerEffect withEqQ(double value) {
        requireEq();
        validateEqQ(value);
        return withRoomSize(encodeEqQ(value));
    }

    public static MixerEffect delay(double delayMs, double feedback, double wet) {
        return new MixerEffect(UUID.randomUUID(), Type.DELAY, true, wet,
                1000.0, 0.0, delayMs, feedback, 0.5);
    }

    public static MixerEffect reverb(double roomSize, double wet) {
        return new MixerEffect(UUID.randomUUID(), Type.REVERB, true, wet,
                1000.0, 0.0, 250.0, 0.25, roomSize);
    }

    /** Compressor with the legacy 10 ms attack; gainDb is threshold and feedback encodes ratio. */
    public static MixerEffect compressor(double thresholdDb, double ratio, double releaseMs, double wet) {
        return compressor(thresholdDb, ratio, 10.0, releaseMs, wet);
    }

    /**
     * Compressor with adjustable attack and release. Attack is packed into the
     * existing roomSize field using a logarithmic 0.1..1000 ms mapping; 0.5
     * remains the original 10 ms default for old project archives.
     */
    public static MixerEffect compressor(double thresholdDb, double ratio, double attackMs,
                                         double releaseMs, double wet) {
        validateCompressorThresholdAndRatio(thresholdDb, ratio);
        validateCompressorAttack(attackMs);
        validateCompressorRelease(releaseMs);
        return new MixerEffect(UUID.randomUUID(), Type.COMPRESSOR, true, wet, 1000.0, thresholdDb,
                releaseMs, (ratio - 1.0) / 19.0, encodeCompressorAttack(attackMs));
    }

    private static void validateCompressorThresholdAndRatio(double thresholdDb, double ratio) {
        if (!Double.isFinite(thresholdDb) || thresholdDb < -24.0 || thresholdDb > 0.0)
            throw new IllegalArgumentException("Compressor threshold must be between -24 and 0 dBFS.");
        if (!Double.isFinite(ratio) || ratio < 1.0 || ratio > 20.0)
            throw new IllegalArgumentException("Compressor ratio must be between 1:1 and 20:1.");
    }

    private static void validateCompressorAttack(double attackMs) {
        if (!Double.isFinite(attackMs) || attackMs < 0.1 || attackMs > 1000.0)
            throw new IllegalArgumentException("Compressor attack must be between 0.1 and 1000 ms.");
    }

    private static void validateCompressorRelease(double releaseMs) {
        if (!Double.isFinite(releaseMs) || releaseMs < 1.0 || releaseMs > 1000.0)
            throw new IllegalArgumentException("Compressor release must be between 1 and 1000 ms.");
    }

    private static double encodeCompressorAttack(double attackMs) {
        return Math.log(attackMs / 0.1) / Math.log(10000.0);
    }

    private void requireCompressor() {
        if (type != Type.COMPRESSOR)
            throw new IllegalStateException("Attack is only available on a compressor effect.");
    }

    public double compressorAttackMs() {
        requireCompressor();
        return 0.1 * Math.pow(10000.0, roomSize);
    }

    public MixerEffect withCompressorAttackMs(double value) {
        requireCompressor();
        validateCompressorAttack(value);
        return withRoomSize(encodeCompressorAttack(value));
    }

    /**
     * Gate settings are packed into legacy fields so existing .mcrap files remain compatible:
     * roomSize = threshold (-80..0 dB), feedback = hysteresis (0..24 dB),
     * frequencyHz = log-mapped attack (0.1..200 ms), delayMs = release (1..2000 ms).
     * The gate floor is fixed at -60 dB.
     */
    public static MixerEffect gate(double thresholdDb, double hysteresisDb, double attackMs, double releaseMs, double wet) {
        validateGateSettings(thresholdDb, hysteresisDb, attackMs, releaseMs);
        return new MixerEffect(UUID.randomUUID(), Type.GATE, true, wet,
                encodeGateAttackMs(attackMs), 0.0, releaseMs, hysteresisDb / 24.0 * 0.95,
                (thresholdDb + 80.0) / 80.0);
    }

    private static void validateGateSettings(double thresholdDb, double hysteresisDb, double attackMs, double releaseMs) {
        if (!Double.isFinite(thresholdDb) || thresholdDb < -80.0 || thresholdDb > 0.0)
            throw new IllegalArgumentException("Gate threshold must be between -80 and 0 dBFS.");
        if (!Double.isFinite(hysteresisDb) || hysteresisDb < 0.0 || hysteresisDb > 24.0)
            throw new IllegalArgumentException("Gate hysteresis must be between 0 and 24 dB.");
        if (!Double.isFinite(attackMs) || attackMs < 0.1 || attackMs > 200.0)
            throw new IllegalArgumentException("Gate attack must be between 0.1 and 200 ms.");
        if (!Double.isFinite(releaseMs) || releaseMs < 1.0 || releaseMs > 2000.0)
            throw new IllegalArgumentException("Gate release must be between 1 and 2000 ms.");
    }

    private static double encodeGateAttackMs(double attackMs) {
        return 20.0 * Math.pow(1000.0, (attackMs - 0.1) / 199.9);
    }

    private void requireGate() {
        if (type != Type.GATE) throw new IllegalStateException("Gate parameters are only available on a gate effect.");
    }

    public double gateThresholdDb() { requireGate(); return -80.0 + roomSize * 80.0; }
    public double gateHysteresisDb() { requireGate(); return feedback / 0.95 * 24.0; }
    public double gateAttackMs() { requireGate(); return 0.1 + Math.log(frequencyHz / 20.0) / Math.log(1000.0) * 199.9; }
    public double gateReleaseMs() { requireGate(); return delayMs; }

    public MixerEffect withGateThresholdDb(double value) {
        requireGate();
        validateGateSettings(value, gateHysteresisDb(), gateAttackMs(), delayMs);
        return withRoomSize((value + 80.0) / 80.0);
    }

    public MixerEffect withGateHysteresisDb(double value) {
        requireGate();
        validateGateSettings(gateThresholdDb(), value, gateAttackMs(), delayMs);
        return withFeedback(value / 24.0 * 0.95);
    }

    public MixerEffect withGateAttackMs(double value) {
        requireGate();
        validateGateSettings(gateThresholdDb(), gateHysteresisDb(), value, delayMs);
        return withFrequencyHz(encodeGateAttackMs(value));
    }

    public MixerEffect withGateReleaseMs(double value) {
        requireGate();
        validateGateSettings(gateThresholdDb(), gateHysteresisDb(), gateAttackMs(), value);
        return withDelayMs(value);
    }

    /**
     * Saturation parameters occupy existing serialized fields: drive in gainDb, output trim in feedback,
     * and asymmetric shaper bias in roomSize shifted by 0.5.
     */
    public static MixerEffect saturation(double driveDb, double bias, double outputDb, double wet) {
        if (!Double.isFinite(driveDb) || driveDb < 0.0 || driveDb > 24.0)
            throw new IllegalArgumentException("Saturation drive must be between 0 and 24 dB.");
        if (!Double.isFinite(bias) || bias < -0.5 || bias > 0.5)
            throw new IllegalArgumentException("Saturation bias must be between -0.5 and 0.5.");
        if (!Double.isFinite(outputDb) || outputDb < -24.0 || outputDb > 24.0)
            throw new IllegalArgumentException("Saturation output trim must be between -24 and 24 dB.");
        return new MixerEffect(UUID.randomUUID(), Type.SATURATION, true, wet, 1000.0, driveDb,
                250.0, (outputDb + 24.0) / 48.0 * 0.95, bias + 0.5);
    }

    private void requireSaturation() {
        if (type != Type.SATURATION) throw new IllegalStateException("Saturation parameters require a saturation effect.");
    }

    public double saturationDriveDb() { requireSaturation(); return gainDb; }
    public double saturationBias() { requireSaturation(); return roomSize - 0.5; }
    public double saturationOutputDb() { requireSaturation(); return -24.0 + feedback / 0.95 * 48.0; }

    public MixerEffect withSaturationDriveDb(double value) {
        requireSaturation();
        if (!Double.isFinite(value) || value < 0.0 || value > 24.0)
            throw new IllegalArgumentException("Saturation drive must be between 0 and 24 dB.");
        return withGainDb(value);
    }

    public MixerEffect withSaturationBias(double value) {
        requireSaturation();
        if (!Double.isFinite(value) || value < -0.5 || value > 0.5)
            throw new IllegalArgumentException("Saturation bias must be between -0.5 and 0.5.");
        return withRoomSize(value + 0.5);
    }

    public MixerEffect withSaturationOutputDb(double value) {
        requireSaturation();
        if (!Double.isFinite(value) || value < -24.0 || value > 24.0)
            throw new IllegalArgumentException("Saturation output trim must be between -24 and 24 dB.");
        return withFeedback((value + 24.0) / 48.0 * 0.95);
    }

    /** Bit-crusher parameters occupy existing fields: roomSize maps bit depth 4..24,
     * feedback maps sample-hold factor 1..64, and gainDb stores output trim. */
    public static MixerEffect bitCrusher(int bitDepth, int downsampleFactor, double outputDb, double wet) {
        if (bitDepth < 4 || bitDepth > 24)
            throw new IllegalArgumentException("Bit-crusher depth must be between 4 and 24 bits.");
        if (downsampleFactor < 1 || downsampleFactor > 64)
            throw new IllegalArgumentException("Bit-crusher hold factor must be between 1 and 64.");
        if (!Double.isFinite(outputDb) || outputDb < -24.0 || outputDb > 24.0)
            throw new IllegalArgumentException("Bit-crusher output trim must be between -24 and 24 dB.");
        return new MixerEffect(UUID.randomUUID(), Type.BIT_CRUSHER, true, wet, 1000.0, outputDb,
                250.0, (downsampleFactor - 1) / 63.0 * 0.95, (bitDepth - 4) / 20.0);
    }

    private void requireBitCrusher() {
        if (type != Type.BIT_CRUSHER) throw new IllegalStateException("Bit-crusher parameters require a bit-crusher effect.");
    }

    public int bitCrusherBitDepth() { requireBitCrusher(); return (int) Math.round(4.0 + roomSize * 20.0); }
    public int bitCrusherDownsampleFactor() { requireBitCrusher(); return (int) Math.round(1.0 + feedback / 0.95 * 63.0); }

    public MixerEffect withBitCrusherBitDepth(int value) {
        requireBitCrusher();
        if (value < 4 || value > 24) throw new IllegalArgumentException("Bit depth must be between 4 and 24.");
        return withRoomSize((value - 4) / 20.0);
    }

    public MixerEffect withBitCrusherDownsampleFactor(int value) {
        requireBitCrusher();
        if (value < 1 || value > 64) throw new IllegalArgumentException("Downsample factor must be between 1 and 64.");
        return withFeedback((value - 1) / 63.0 * 0.95);
    }

    public MixerEffect withBitCrusherOutputDb(double value) {
        requireBitCrusher();
        if (!Double.isFinite(value) || value < -24.0 || value > 24.0)
            throw new IllegalArgumentException("Bit-crusher output trim must be between -24 and 24 dB.");
        return withGainDb(value);
    }

    /**
     * Vocal de-esser: frequencyHz is the high-frequency split point (2.5–12 kHz),
     * gainDb is maximum attenuation (0–24 dB), feedback maps threshold (-48–0 dBFS),
     * and delayMs stores release (5–500 ms).
     */
    public static MixerEffect deEsser(double frequencyHz, double thresholdDb, double reductionDb,
                                      double releaseMs, double wet) {
        validateDeEsserSettings(frequencyHz, thresholdDb, reductionDb, releaseMs);
        return new MixerEffect(UUID.randomUUID(), Type.DE_ESSER, true, wet, frequencyHz,
                reductionDb, releaseMs, (thresholdDb + 48.0) / 48.0 * 0.95, 0.5);
    }

    private static void validateDeEsserSettings(double frequencyHz, double thresholdDb,
                                                double reductionDb, double releaseMs) {
        if (!Double.isFinite(frequencyHz) || frequencyHz < 2500.0 || frequencyHz > 12000.0)
            throw new IllegalArgumentException("De-esser frequency must be between 2500 and 12000 Hz.");
        if (!Double.isFinite(thresholdDb) || thresholdDb < -48.0 || thresholdDb > 0.0)
            throw new IllegalArgumentException("De-esser threshold must be between -48 and 0 dBFS.");
        if (!Double.isFinite(reductionDb) || reductionDb < 0.0 || reductionDb > 24.0)
            throw new IllegalArgumentException("De-esser reduction must be between 0 and 24 dB.");
        if (!Double.isFinite(releaseMs) || releaseMs < 5.0 || releaseMs > 500.0)
            throw new IllegalArgumentException("De-esser release must be between 5 and 500 ms.");
    }

    private void requireDeEsser() {
        if (type != Type.DE_ESSER) throw new IllegalStateException("Parameters require a de-esser effect.");
    }

    public double deEsserThresholdDb() { requireDeEsser(); return -48.0 + feedback / 0.95 * 48.0; }
    public double deEsserReductionDb() { requireDeEsser(); return gainDb; }
    public double deEsserReleaseMs() { requireDeEsser(); return delayMs; }

    public MixerEffect withDeEsserFrequencyHz(double value) {
        requireDeEsser();
        validateDeEsserSettings(value, deEsserThresholdDb(), gainDb, delayMs);
        return withFrequencyHz(value);
    }

    public MixerEffect withDeEsserThresholdDb(double value) {
        requireDeEsser();
        validateDeEsserSettings(frequencyHz, value, gainDb, delayMs);
        return withFeedback((value + 48.0) / 48.0 * 0.95);
    }

    public MixerEffect withDeEsserReductionDb(double value) {
        requireDeEsser();
        validateDeEsserSettings(frequencyHz, deEsserThresholdDb(), value, delayMs);
        return withGainDb(value);
    }

    public MixerEffect withDeEsserReleaseMs(double value) {
        requireDeEsser();
        validateDeEsserSettings(frequencyHz, deEsserThresholdDb(), gainDb, value);
        return withDelayMs(value);
    }

    /** DC blocker: frequencyHz stores the high-pass cutoff. */
    public static MixerEffect dcBlocker(double cutoffHz, double wet) {
        return new MixerEffect(UUID.randomUUID(), Type.DC_BLOCKER, true, wet, cutoffHz, 0.0, 250.0, 0.25, 0.5);
    }

    /** 4x-interpolated true-peak limiter with 1 ms look-ahead by default. */
    public static MixerEffect limiter(double ceilingDb, double releaseMs, double wet) {
        return limiter(ceilingDb, releaseMs, 1.0, wet);
    }

    /** True-peak limiter with configurable offline look-ahead (0.1..10 ms). */
    public static MixerEffect limiter(double ceilingDb, double releaseMs, double lookAheadMs, double wet) {
        if (!Double.isFinite(ceilingDb) || ceilingDb < -24.0 || ceilingDb > 0.0)
            throw new IllegalArgumentException("Limiter ceiling must be between -24 and 0 dBFS.");
        if (!Double.isFinite(releaseMs) || releaseMs < 1.0 || releaseMs > 1000.0)
            throw new IllegalArgumentException("Limiter release must be between 1 and 1000 ms.");
        validateLimiterLookAhead(lookAheadMs);
        return new MixerEffect(UUID.randomUUID(), Type.LIMITER, true, wet,
                lookAheadMs * 1000.0, ceilingDb, releaseMs, 0.0, 0.5);
    }

    private static void validateLimiterLookAhead(double value) {
        if (!Double.isFinite(value) || value < 0.1 || value > 10.0)
            throw new IllegalArgumentException("Limiter look-ahead must be between 0.1 and 10 ms.");
    }

    public double limiterLookAheadMs() {
        if (type != Type.LIMITER) throw new IllegalStateException("Look-ahead is only available on a limiter effect.");
        return frequencyHz / 1000.0;
    }

    public MixerEffect withLimiterLookAheadMs(double value) {
        if (type != Type.LIMITER) throw new IllegalStateException("Look-ahead is only available on a limiter effect.");
        validateLimiterLookAhead(value);
        return withFrequencyHz(value * 1000.0);
    }

    public MixerEffect withEnabled(boolean value) {
        return new MixerEffect(id, type, value, wet, frequencyHz, gainDb, delayMs, feedback, roomSize);
    }

    public MixerEffect withWet(double value) {
        return new MixerEffect(id, type, enabled, value, frequencyHz, gainDb, delayMs, feedback, roomSize);
    }

    public MixerEffect withFrequencyHz(double value) {
        return new MixerEffect(id, type, enabled, wet, value, gainDb, delayMs, feedback, roomSize);
    }

    public MixerEffect withGainDb(double value) {
        return new MixerEffect(id, type, enabled, wet, frequencyHz, value, delayMs, feedback, roomSize);
    }

    public MixerEffect withDelayMs(double value) {
        return new MixerEffect(id, type, enabled, wet, frequencyHz, gainDb, value, feedback, roomSize);
    }

    public MixerEffect withFeedback(double value) {
        return new MixerEffect(id, type, enabled, wet, frequencyHz, gainDb, delayMs, value, roomSize);
    }

    public MixerEffect withRoomSize(double value) {
        return new MixerEffect(id, type, enabled, wet, frequencyHz, gainDb, delayMs, feedback, value);
    }
}
