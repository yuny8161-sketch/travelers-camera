package com.framebound;

import com.framebound.world.PortalProjectionMath;
import com.mojang.serialization.JsonOps;
import io.netty.buffer.Unpooled;
import org.junit.jupiter.api.Test;
import java.util.EnumSet;
import static org.junit.jupiter.api.Assertions.*;

class FrameStyleTest {
    @Test void oldOrUnrecognizedStylesUseWood() {
        assertEquals(FrameStyle.WOOD, FrameStyle.byId(""));
        assertEquals(FrameStyle.WOOD, FrameStyle.byId("missing"));
        assertEquals(FrameStyle.WOOD, FrameStyle.fromIndex(-1));
        assertEquals(FrameStyle.WOOD, FrameStyle.fromIndex(500));
    }

    @Test void allStylesCycleAndRoundTrip() {
        var seen = EnumSet.noneOf(FrameStyle.class);
        var style = FrameStyle.WOOD;
        var buf = Unpooled.buffer();
        try {
            for (int i = 0; i < 5; i++) {
                assertTrue(seen.add(style));
                var json = FrameStyle.CODEC.encodeStart(JsonOps.INSTANCE, style).getOrThrow();
                assertEquals(style, FrameStyle.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow());
                FrameStyle.STREAM_CODEC.encode(buf, style);
                assertEquals(style, FrameStyle.STREAM_CODEC.decode(buf));
                style = style.next();
            }
            assertEquals(FrameStyle.WOOD, style);
            assertEquals(EnumSet.allOf(FrameStyle.class), seen);
        } finally {
            buf.release();
        }
    }

    @Test void aperturesFitAllSizes() {
        for (var size : PhotoFrameSize.values()) {
            assertEquals(.068f, FrameStyle.WOOD.border(size));
            for (var style : FrameStyle.values()) {
                float b = style.border(size);
                float x = size.widthBlocks()*.5f - b, y = size.heightBlocks()*.5f - b;
                assertTrue(Math.min(x,y) >= .43f);
                float depth = PortalProjectionMath.windowDepth(x,y,PortalProjectionMath.GimbalPose.NEUTRAL);
                assertTrue(Float.isFinite(depth) && depth > Math.max(x,y));
            }
        }
    }
}
