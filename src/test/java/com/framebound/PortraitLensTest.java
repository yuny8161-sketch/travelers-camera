package com.framebound;

import com.framebound.world.PortraitLens;
import org.junit.jupiter.api.Test;
import java.util.Arrays;
import static org.junit.jupiter.api.Assertions.*;

class PortraitLensTest {
    @Test void lensOrderAndDepth() {
        assertEquals(PortraitLens.STANDARD, PortraitLens.OFF.next());
        assertEquals(PortraitLens.OFF, PortraitLens.OFF.next().next().next().next());
        assertEquals(.05, PortraitLens.depth(0, 512), .0001);
        assertEquals(512, PortraitLens.depth(1, 512), .001);
        int wide = PortraitLens.WIDE.radius(40, 3, 1080, .08f);
        int normal = PortraitLens.STANDARD.radius(40, 3, 1080, .08f);
        int portrait = PortraitLens.PORTRAIT.radius(40, 3, 1080, .08f);
        assertTrue(0 < wide && wide < normal && normal < portrait);
        assertTrue(PortraitLens.PORTRAIT.radius(1, 3, 1080, .08f) < 0);
        assertEquals(0, PortraitLens.PORTRAIT.radius(2.6f, 3, 1080, .52f));
    }

    @Test void sharpSubjectDoesNotBleedIntoBackground() {
        int w = 320, h = 180;
        int[] pixels = new int[w*h];
        float[] z = new float[w*h];
        Arrays.fill(pixels, 0xff243890);
        Arrays.fill(z, 32);
        for (int y = 0; y < h; y++) {
            pixels[y*w+100] = 0xffffffff;
            z[y*w+100] = 2;
        }
        assertArrayEquals(pixels, PortraitLens.PORTRAIT.expose(pixels, z, w, h, 2, .08f));
        assertSame(pixels, PortraitLens.OFF.expose(pixels, z, w, h, 2, .08f));
    }

    @Test void brightSkyCannotBleedIntoSlightlyDefocusedAnimal() {
        int w = 160, h = 90;
        int[] pixels = new int[w*h];
        float[] z = new float[w*h];
        Arrays.fill(pixels, 0xffffddaa);
        Arrays.fill(z, 80);
        for (int y = 0; y < h; ++y) {
            Arrays.fill(pixels, y*w, y*w+w/2, 0xff182030);
            Arrays.fill(z, y*w, y*w+w/2, 2.4f);
        }
        var lens = PortraitLens.PORTRAIT;
        assertTrue(lens.radius(2.4f, 2, h, .08f) > 0);
        assertArrayEquals(pixels, lens.expose(pixels, z, w, h, 2, .08f));
    }

    @Test void highlightSpreadsInCircularDisc() {
        int w = 320, h = 180, i = w*h/2+w/2;
        int[] pixels = new int[w*h];
        float[] z = new float[w*h];
        Arrays.fill(pixels, 0xff000000);
        Arrays.fill(z, 32);
        pixels[i] = 0xffffffff;
        var lens = PortraitLens.PORTRAIT;
        int r = lens.radius(32, 2, h, .08f);
        int[] result = lens.expose(pixels, z, w, h, 2, .08f);
        assertTrue((result[i+r] & 255) > 0);
        assertEquals(result[i+r], result[i+w*r]);
        assertEquals(0xff000000, result[i+r+w*r]);
        assertEquals(0xffffffff, pixels[i]);
    }

    @Test void fullHdUniformFramePreservesBrightness() {
        int[] pixels = new int[1920*1080];
        float[] z = new float[pixels.length];
        Arrays.fill(z, 50);
        Arrays.fill(pixels, 0xfff4edff);
        assertArrayEquals(pixels, PortraitLens.STANDARD.expose(pixels, z, 1920, 1080, 3, .08f));
    }
}
