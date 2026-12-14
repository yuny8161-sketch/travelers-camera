package com.framebound;

import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PhotoFrameSizeTest {
    @Test
    void frameSizeDimensionsCyclingAndSerializationWork() {
        assertEquals(9, PhotoFrameSize.values().length);

        assertEquals(1, PhotoFrameSize.SMALL.widthBlocks());
        assertEquals(1, PhotoFrameSize.SMALL.heightBlocks());
        assertEquals(2, PhotoFrameSize.WIDE.widthBlocks());
        assertEquals(1, PhotoFrameSize.WIDE.heightBlocks());
        assertEquals(1, PhotoFrameSize.TALL.widthBlocks());
        assertEquals(2, PhotoFrameSize.TALL.heightBlocks());
        assertEquals(2, PhotoFrameSize.SQUARE.widthBlocks());
        assertEquals(2, PhotoFrameSize.SQUARE.heightBlocks());
        assertEquals(3, PhotoFrameSize.GALLERY.widthBlocks());
        assertEquals(2, PhotoFrameSize.GALLERY.heightBlocks());
        assertEquals(4, PhotoFrameSize.MURAL.widthBlocks());
        assertEquals(2, PhotoFrameSize.MURAL.heightBlocks());
        assertEquals(3, PhotoFrameSize.GRAND_SQUARE.widthBlocks());
        assertEquals(3, PhotoFrameSize.GRAND_SQUARE.heightBlocks());
        assertEquals(4, PhotoFrameSize.PANORAMA.widthBlocks());
        assertEquals(3, PhotoFrameSize.PANORAMA.heightBlocks());
        assertEquals(5, PhotoFrameSize.EPIC_SCROLL.widthBlocks());
        assertEquals(3, PhotoFrameSize.EPIC_SCROLL.heightBlocks());

        assertEquals(PhotoFrameSize.WIDE, PhotoFrameSize.SMALL.next());
        assertEquals(PhotoFrameSize.TALL, PhotoFrameSize.WIDE.next());
        assertEquals(PhotoFrameSize.SQUARE, PhotoFrameSize.TALL.next());
        assertEquals(PhotoFrameSize.GALLERY, PhotoFrameSize.SQUARE.next());
        assertEquals(PhotoFrameSize.MURAL, PhotoFrameSize.GALLERY.next());
        assertEquals(PhotoFrameSize.GRAND_SQUARE, PhotoFrameSize.MURAL.next());
        assertEquals(PhotoFrameSize.PANORAMA, PhotoFrameSize.GRAND_SQUARE.next());
        assertEquals(PhotoFrameSize.EPIC_SCROLL, PhotoFrameSize.PANORAMA.next());
        assertEquals(PhotoFrameSize.SMALL, PhotoFrameSize.EPIC_SCROLL.next());

        assertEquals(PhotoFrameSize.WIDE, PhotoFrameSize.byName("unknown"));
        assertEquals(PhotoFrameSize.GALLERY, PhotoFrameSize.byName("3x2"));
        assertEquals(PhotoFrameSize.EPIC_SCROLL, PhotoFrameSize.byName("5x3"));

        JsonElement json = PhotoFrameSize.CODEC.encodeStart(JsonOps.INSTANCE, PhotoFrameSize.EPIC_SCROLL).getOrThrow();
        assertEquals("5x3", json.getAsString());
        assertEquals(PhotoFrameSize.EPIC_SCROLL, PhotoFrameSize.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow());
    }
}
