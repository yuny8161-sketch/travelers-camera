package com.framebound;

import com.framebound.network.PhotoTransfer;
import com.framebound.world.PhotoImageStorage;
import java.util.UUID;
import java.util.Random;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PhotoTransferTest {
    @Test void usesNativeFrameUpToFullHd() {
        assertEquals(120, PhotoTransfer.frameUnits(3840, 2160));
        assertEquals(120, PhotoTransfer.frameUnits(1920, 1080));
        assertEquals(96, PhotoTransfer.frameUnits(1536, 864));
        assertEquals(80, PhotoTransfer.frameUnits(1280, 800));
    }

    @Test void fullHdImagePreservesPixelsAcrossTransfer() throws Exception {
        var image = new BufferedImage(1920, 1080, BufferedImage.TYPE_INT_RGB);
        Random random = new Random(42);
        for (int y = 0; y < 1080; y++)
            for (int x = 0; x < 1920; x++) image.setRGB(x, y, random.nextInt());
        var out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        byte[] png = out.toByteArray();
        assertTrue(png.length > 524288);
        assertTrue(PhotoImageStorage.isValidPhoto(png));
        roundTrip(png);
        png[16] = 1;
        assertFalse(PhotoImageStorage.isValidPhoto(png));
    }

    @Test void handlesSmallAndExactBoundaryImages() {
        for (int size : new int[]{1, PhotoTransfer.CHUNK, PhotoTransfer.CHUNK + 1, PhotoTransfer.MAX_BYTES})
            roundTrip(new byte[size]);
    }

    private void roundTrip(byte[] data) {
        var receiver = new PhotoTransfer();
        UUID id = UUID.randomUUID();
        byte[] tail = PhotoTransfer.split(data, (offset, part) -> receiver.append(id, offset, data.length, part));
        assertTrue(tail.length <= PhotoTransfer.CHUNK);
        assertArrayEquals(data, receiver.finish(id, tail));
    }

    @Test void rejectsMismatchedOrIncompleteTransfers() {
        var receiver = new PhotoTransfer();
        UUID id = UUID.randomUUID();
        int n = PhotoTransfer.CHUNK;
        receiver.append(id, 0, n + 5, new byte[n]);
        assertNull(receiver.finish(UUID.randomUUID(), new byte[5]));
        receiver.append(id, 0, n + 5, new byte[n]);
        assertNull(receiver.finish(id, new byte[4]));
    }
}
