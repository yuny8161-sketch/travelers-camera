package com.framebound;

import com.framebound.world.PhotoShotMath;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PhotoShotMathTest {
    @Test void fastCaptureStillClosesAndHolds() {
        assertEquals(0f, PhotoShotMath.sample(0, -1).closure());
        assertEquals(1f, PhotoShotMath.sample(180, 40).closure());
        assertEquals(0f, PhotoShotMath.sample(445, 40).closure());
        assertTrue(PhotoShotMath.sample(1500, 40).done());
    }

    @Test void slowPanoramaNeverExposesRotatingCamera() {
        var waiting = PhotoShotMath.sample(6000, -1);
        assertEquals(1f, waiting.closure());
        assertEquals(0f, waiting.reveal());
        assertFalse(waiting.done());
        assertEquals(waiting, PhotoShotMath.sample(6000, 6000));
        assertTrue(PhotoShotMath.sample(7300, 6000).done());
    }

    @Test void printSettlesBeforeTuckingAway() {
        for (long t = 0; t <= 1700; t++) {
            var frame = PhotoShotMath.sample(t, 400);
            assertTrue(frame.closure() >= 0 && frame.closure() <= 1);
            if (frame.tuck() > 0) assertEquals(1f, frame.reveal());
            assertEquals(t == 1700, frame.done());
        }
    }
}
