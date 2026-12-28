package com.danikcely.mrs.core.sampler;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** MIDI-driven polyphonic sampler renderer. Output is additive interleaved stereo float PCM. */
public final class PolyphonicSampler {
    private final SamplerInstrument instrument;
    private final Map<UUID, SamplePcmData> samples;
    private final double outputRate;
    private final int maxVoices;
    private final AdsrEnvelope envelope;
    private final List<SamplerVoice> voices = new ArrayList<>();

    public PolyphonicSampler(SamplerInstrument instrument, Map<UUID, SamplePcmData> samples,
                             double outputRate, int maxVoices) {
        this(instrument, samples, outputRate, maxVoices, instrument.envelope());
    }

    public PolyphonicSampler(SamplerInstrument instrument, Map<UUID, SamplePcmData> samples,
                             double outputRate, int maxVoices, AdsrEnvelope envelope) {
        this.instrument = Objects.requireNonNull(instrument);
        this.samples = Map.copyOf(Objects.requireNonNull(samples));
        if (!Double.isFinite(outputRate) || outputRate < 8000 || outputRate > 384000)
            throw new IllegalArgumentException("Output rate must be between 8 and 384 kHz.");
        if (maxVoices < 1 || maxVoices > 512) throw new IllegalArgumentException("Voice limit must be 1..512.");
        this.outputRate = outputRate;
        this.maxVoices = maxVoices;
        this.envelope = Objects.requireNonNull(envelope);
        for (SampleRegion region : instrument.regions())
            if (!this.samples.containsKey(region.assetId()))
                throw new IllegalArgumentException("Missing PCM data for sample asset " + region.assetId());
    }

    public synchronized boolean noteOn(UUID noteId, int pitch, int velocity) {
        Objects.requireNonNull(noteId);
        if (pitch < 0 || pitch > 127 || velocity < 1 || velocity > 127)
            throw new IllegalArgumentException("MIDI pitch must be 0..127 and velocity 1..127.");
        SampleRegion selected = instrument.regions().stream()
                .filter(region -> pitch >= region.lowKey() && pitch <= region.highKey()
                        && velocity >= region.lowVelocity() && velocity <= region.highVelocity())
                .findFirst().orElse(null);
        if (selected == null) return false;
        if (voices.size() >= maxVoices) voices.remove(0);
        voices.add(new SamplerVoice(noteId, pitch, velocity, selected,
                samples.get(selected.assetId()), outputRate, envelope));
        return true;
    }

    public synchronized void noteOff(UUID noteId) {
        Objects.requireNonNull(noteId);
        voices.stream().filter(voice -> voice.noteId().equals(noteId)).forEach(SamplerVoice::noteOff);
    }

    public synchronized void allNotesOff() { voices.forEach(SamplerVoice::noteOff); }

    public synchronized void render(float[] stereoOutput, int frameCount) {
        render(stereoOutput, 0, frameCount);
    }

    public synchronized void render(float[] stereoOutput, int offsetFrames, int frameCount) {
        Objects.requireNonNull(stereoOutput);
        if (offsetFrames < 0 || frameCount < 0
                || (long) stereoOutput.length < ((long) offsetFrames + frameCount) * 2)
            throw new IllegalArgumentException("Output buffer is too small for requested stereo frame range.");
        for (SamplerVoice voice : voices) voice.render(stereoOutput, offsetFrames, frameCount);
        for (Iterator<SamplerVoice> iterator = voices.iterator(); iterator.hasNext();)
            if (iterator.next().isDone()) iterator.remove();
    }

    public synchronized int activeVoiceCount() { return voices.size(); }
    public int maxVoices() { return maxVoices; }
}
