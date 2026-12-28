package com.danikcely.mrs.audio;

import com.danikcely.mrs.audio.api.AudioFormatSpec;
import org.junit.jupiter.api.Test;

import javax.sound.sampled.AudioFormat;
import static org.junit.jupiter.api.Assertions.*;

class JavaSoundAudioEngineTest {
    @Test void buildsLittleEndianPcmFormat() {
        AudioFormat format = JavaSoundAudioEngine.toJavaFormat(new AudioFormatSpec(48000, 2, 24, 256));
        assertEquals(48000, format.getSampleRate());
        assertEquals(2, format.getChannels());
        assertEquals(24, format.getSampleSizeInBits());
        assertEquals(6, format.getFrameSize());
        assertFalse(format.isBigEndian());
    }

    @Test void encodesSignedSixteenBitPcm() {
        byte[] output = new byte[6];
        JavaSoundAudioEngine.encodePcm(new float[]{-1.0f, 0.0f, 1.0f}, 16, output);
        assertArrayEquals(new byte[]{0, (byte) 0x80, 0, 0, (byte) 0xff, 0x7f}, output);
    }

    @Test void encodesSignedTwentyFourBitPcm() {
        byte[] output = new byte[6];
        JavaSoundAudioEngine.encodePcm(new float[]{-1.0f, 1.0f}, 24, output);
        assertArrayEquals(new byte[]{0, 0, (byte) 0x80, (byte) 0xff, (byte) 0xff, 0x7f}, output);
    }

    @Test void rejectsNonFiniteSamples() {
        assertThrows(IllegalArgumentException.class,
                () -> JavaSoundAudioEngine.encodePcm(new float[]{Float.NaN}, 16, new byte[2]));
    }
}
