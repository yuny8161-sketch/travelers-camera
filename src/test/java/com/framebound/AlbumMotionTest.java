package com.framebound;

import com.framebound.world.AlbumMotion;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AlbumMotionTest {
    @Test void releaseClaspThenOpenThenRevealControls() {
        var motion = new AlbumMotion(0);
        assertEquals(new AlbumMotion.Pose(0,0,0), motion.pose(0));
        assertEquals(new AlbumMotion.Pose(1,0,0), motion.pose(150));
        assertEquals(.5f, motion.pose(375).opening(), .001f);
        assertEquals(new AlbumMotion.Pose(1,1,0), motion.pose(600));
        assertEquals(new AlbumMotion.Pose(1,1,1), motion.pose(750));
        motion.close(750);
        assertEquals(.5f, motion.pose(1000).opening(), .001f);
        assertEquals(new AlbumMotion.Pose(0,0,0), motion.pose(1250));
        assertFalse(motion.ended(1250));
        assertTrue(motion.ended(1310));
    }

    @Test void escapeReversesWithoutJumpingOrRestarting() {
        for (int at : new int[]{45,150,290,375,610,710,750}) {
            var motion = new AlbumMotion(0);
            var before = motion.pose(at);
            motion.close(at);
            assertEquals(before, motion.pose(at));
            motion.close(at+50);
            assertTrue(motion.ended(at+560));
            for (int t=at;t<at+560;t++) {
                var state = motion.pose(t);
                if (state.opening()>0) assertEquals(1, state.latch());
                if (state.controls()>0) assertEquals(1, state.opening());
            }
        }
    }

    @Test void smallWindowsKeepClicksAligned() {
        for (int w : new int[]{320, 365, 480, 853}) {
            float scale = AlbumMotion.fit(w, 240, 368, 232);
            assertTrue(scale <= 1 && scale * 380 <= w + .001 && scale * 244 <= 240.001);
            for (int offset : new int[]{-170, 0, 156}) {
                assertEquals(w/2 + offset, AlbumMotion.unscale(w/2 + offset * scale, w/2, scale), .001);
            }
        }
    }
}
