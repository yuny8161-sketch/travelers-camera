package com.framebound.world;

import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;

public final class PhotoImageStorage {
    private static final Logger LOGGER = LoggerFactory.getLogger("framebound-storage");
    public static final int MAX_IMAGE_BYTES = com.framebound.network.PhotoTransfer.MAX_BYTES;

    private PhotoImageStorage() {
    }

    public static boolean isValidPng(byte[] bytes) {
        if (bytes == null || bytes.length < 8 || bytes.length > MAX_IMAGE_BYTES) {
            return false;
        }
        return (bytes[0] & 0xFF) == 0x89
                && (bytes[1] & 0xFF) == 0x50
                && (bytes[2] & 0xFF) == 0x4E
                && (bytes[3] & 0xFF) == 0x47
                && (bytes[4] & 0xFF) == 0x0D
                && (bytes[5] & 0xFF) == 0x0A
                && (bytes[6] & 0xFF) == 0x1A
                && (bytes[7] & 0xFF) == 0x0A;
    }

    public static boolean isValidPhoto(byte[] bytes) {
        if (!isValidPng(bytes) || bytes.length < 33) return false;
        var header = java.nio.ByteBuffer.wrap(bytes);
        int w = header.getInt(16), h = header.getInt(20);
        return header.getInt(8) == 13 && header.getInt(12) == 0x49484452
                && w > 0 && w <= 1920 && h > 0 && h <= 1080;
    }

    private static Path resolvePhotoPath(MinecraftServer server, UUID photoId) {
        return server.getWorldPath(LevelResource.ROOT)
                .resolve("data")
                .resolve("framebound_photos")
                .resolve(photoId + ".png");
    }

    public static boolean saveImage(MinecraftServer server, UUID photoId, byte[] pngBytes) {
        if (!isValidPhoto(pngBytes)) {
            return false;
        }
        Path path = resolvePhotoPath(server, photoId);
        try {
            Files.createDirectories(path.getParent());
            Files.write(path, pngBytes);
            return true;
        } catch (IOException e) {
            LOGGER.error("Failed to save photo image {}", photoId, e);
            return false;
        }
    }

    public static Optional<byte[]> loadImage(MinecraftServer server, UUID photoId) {
        Path path = resolvePhotoPath(server, photoId);
        if (!Files.isRegularFile(path)) {
            return Optional.empty();
        }
        try {
            byte[] bytes = Files.readAllBytes(path);
            return isValidPhoto(bytes) ? Optional.of(bytes) : Optional.empty();
        } catch (IOException e) {
            LOGGER.error("Failed to read photo image {}", photoId, e);
            return Optional.empty();
        }
    }

    public static void deleteImage(MinecraftServer server, UUID photoId) {
        Path path = resolvePhotoPath(server, photoId);
        try {
            Files.deleteIfExists(path);
        } catch (IOException e) {
            LOGGER.warn("Failed to delete photo image {}", photoId, e);
        }
        PhotoPanoramaStorage.deletePanorama(server, photoId);
    }
}
