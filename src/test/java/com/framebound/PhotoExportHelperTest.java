package com.framebound;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PhotoExportHelperTest {
    private static final byte[] VALID_PNG_BYTES = new byte[]{
            (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
            0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52
    };

    private static PhotoMetadata makeSamplePhoto(String title) {
        return new PhotoMetadata(
                UUID.randomUUID(),
                PhotoKind.MEMORY,
                title,
                "",
                "minecraft:cherry_grove",
                ResourceLocation.withDefaultNamespace("overworld"),
                0, 64, 0,
                0f, 0f,
                1000L,
                0f, 0f,
                1700000000000L,
                0,
                false
        );
    }

    @Test
    void sanitizeFilenameHandlesUnicodeInvalidCharsReservedNamesAndLength() {
        assertEquals("樱花谷_黄昏", PhotoExportHelper.sanitizeFilename("  樱花谷 / 黄昏:*?<>|  "));
        assertEquals("photo", PhotoExportHelper.sanitizeFilename("   ...___   "));
        String reserved = PhotoExportHelper.sanitizeFilename("CON");
        assertNotEquals("CON", reserved.toUpperCase());
        assertTrue(reserved.startsWith("photo"));

        String longName = "A".repeat(80);
        assertEquals(48, PhotoExportHelper.sanitizeFilename(longName).length());
    }

    @Test
    void exportPngWritesValidPngWithCollisionSuffixesAndRejectsInvalidBytes(@TempDir Path tempDir) throws IOException {
        PhotoMetadata photo = makeSamplePhoto("落樱山谷");
        Path first = PhotoExportHelper.exportPng(tempDir, photo, "落樱山谷:晚霞", VALID_PNG_BYTES);
        assertTrue(Files.isRegularFile(first));
        assertTrue(first.getFileName().toString().endsWith("_落樱山谷_晚霞.png"));
        assertArrayEquals(VALID_PNG_BYTES, Files.readAllBytes(first));

        Path second = PhotoExportHelper.exportPng(tempDir, photo, "落樱山谷:晚霞", VALID_PNG_BYTES);
        assertTrue(Files.isRegularFile(second));
        assertTrue(second.getFileName().toString().endsWith("_落樱山谷_晚霞_2.png"));

        Path third = PhotoExportHelper.exportPng(tempDir, photo, "落樱山谷:晚霞", VALID_PNG_BYTES);
        assertTrue(Files.isRegularFile(third));
        assertTrue(third.getFileName().toString().endsWith("_落樱山谷_晚霞_3.png"));

        assertThrows(IllegalArgumentException.class,
                () -> PhotoExportHelper.exportPng(tempDir, photo, "Bad", new byte[]{1, 2, 3, 4}));
    }
}
