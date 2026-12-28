package com.danikcely.mrs.core.sampler;

/** Immutable ADSR settings in seconds and normalized sustain level. */
public record AdsrEnvelope(double attackSeconds, double decaySeconds, double sustainLevel, double releaseSeconds) {
    public static final AdsrEnvelope DEFAULT = new AdsrEnvelope(0.005, 0.12, 0.8, 0.18);
    public AdsrEnvelope {
        if (!Double.isFinite(attackSeconds) || !Double.isFinite(decaySeconds)
                || !Double.isFinite(sustainLevel) || !Double.isFinite(releaseSeconds)
                || attackSeconds < 0 || decaySeconds < 0 || releaseSeconds < 0
                || attackSeconds > 60 || decaySeconds > 60 || releaseSeconds > 60
                || sustainLevel < 0 || sustainLevel > 1)
            throw new IllegalArgumentException("Invalid ADSR settings.");
    }
}
