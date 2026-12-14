package com.framebound;

import com.framebound.world.PhotoPulse;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PhotoPulseTest {
    @Test void hiddenBeforeOpeningAndAfterFade() {
        for (int length : new int[]{820, 1550, 1900}) {
            assertEquals(0f, PhotoPulse.strength(-100, length));
            assertEquals(0f, PhotoPulse.strength(0, length));
            assertEquals(1f, PhotoPulse.strength(240, length));
            assertEquals(0f, PhotoPulse.strength(length, length));
            assertEquals(0f, PhotoPulse.strength(5000, length));
        }
    }

    @Test void onePeakWithoutRepeatedFlashes() {
        for (int length : new int[]{820, 1550, 1900}) {
            float last = 0;
            for (int i = 1; i <= length; i++) {
                float next = PhotoPulse.strength(i, length);
                assertTrue(next >= 0 && next <= 1);
                assertTrue(i <= 240 ? next >= last : next <= last);
                last = next;
            }
        }
    }
}
