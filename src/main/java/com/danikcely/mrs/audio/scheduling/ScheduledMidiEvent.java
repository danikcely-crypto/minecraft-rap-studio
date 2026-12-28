package com.danikcely.mrs.audio.scheduling;

public record ScheduledMidiEvent(long sampleFrame, Type type, int channel, int pitch, int velocity) {
    public ScheduledMidiEvent {
        if (sampleFrame < 0) throw new IllegalArgumentException("Sample frame cannot be negative.");
        if (type == null) throw new NullPointerException("type");
        if (channel < 0 || channel > 15) throw new IllegalArgumentException("Channel must be 0..15.");
        if (pitch < 0 || pitch > 127) throw new IllegalArgumentException("Pitch must be 0..127.");
        if (velocity < 0 || velocity > 127) throw new IllegalArgumentException("Velocity must be 0..127.");
    }
    public enum Type {
        NOTE_OFF(0), NOTE_ON(1);
        private final int order;
        Type(int order) { this.order = order; }
        public int order() { return order; }
    }
}
