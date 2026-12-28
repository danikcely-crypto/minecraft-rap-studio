package com.danikcely.mrs.audio.api;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AudioFormatSpecTest {
    @Test void acceptsSupportedStudioFormat() {
        assertDoesNotThrow(() -> new AudioFormatSpec(48000, 2, 24, 256));
    }
    @Test void rejectsNonPowerOfTwoBuffer() {
        assertThrows(IllegalArgumentException.class, () -> new AudioFormatSpec(48000, 2, 24, 192));
    }
}
