package com.danikcely.mrs.core.sampler;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class SampleWaveformAnalyzerTest {
    @TempDir Path tempDir;

    @Test void analyzesPcmWaveIntoNormalizedPeakBuckets() throws Exception {
        Path wave = tempDir.resolve("waveform.wav");
        AudioFormat format = new AudioFormat(48000, 16, 1, true, false);
        byte[] pcm = new byte[4800 * 2];
        for (int frame = 0; frame < 4800; frame++) {
            short sample = (short) (Math.sin(frame * Math.PI / 24) * 24000);
            pcm[frame * 2] = (byte) sample;
            pcm[frame * 2 + 1] = (byte) (sample >> 8);
        }
        try (AudioInputStream stream = new AudioInputStream(
                new java.io.ByteArrayInputStream(pcm), format, 4800)) {
            AudioSystem.write(stream, AudioFileFormat.Type.WAVE, wave.toFile());
        }

        var waveform = SampleWaveformAnalyzer.analyze(wave, 48);
        assertEquals(48000, waveform.sampleRate());
        assertEquals(1, waveform.channels());
        assertEquals(4800, waveform.frameCount());
        assertEquals(0.1, waveform.durationSeconds(), 1.0e-6);
        assertEquals(48, waveform.peaks().length);
        assertTrue(waveform.peaks()[0] > 0.6f);
        assertTrue(waveform.peaks()[0] <= 1.0f);
    }

    @Test void validatesBucketCountAndMissingFiles() {
        assertThrows(IllegalArgumentException.class,
                () -> SampleWaveformAnalyzer.analyze(tempDir.resolve("missing.wav"), 0));
        assertThrows(java.io.IOException.class,
                () -> SampleWaveformAnalyzer.analyze(tempDir.resolve("missing.wav"), 32));
    }

    @Test void waveformDefensivelyCopiesPeakData() {
        float[] peaks = {0.1f, 0.5f};
        var waveform = new SampleWaveformAnalyzer.Waveform(48000, 2, 9600, peaks);
        peaks[0] = 1;
        assertEquals(0.1f, waveform.peaks()[0]);
        float[] exposed = waveform.peaks();
        exposed[1] = 0;
        assertEquals(0.5f, waveform.peaks()[1]);
    }
}
