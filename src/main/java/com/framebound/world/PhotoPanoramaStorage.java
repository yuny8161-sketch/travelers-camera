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

/**
 * Persists optional 5-face panorama atlases and compact terrain depth maps
 * alongside captured photos for the 3D perspective window mode.
 */
public final class PhotoPanoramaStorage {
    private static final Logger LOGGER = LoggerFactory.getLogger("framebound-pano-storage");
    public static final int MAX_DEPTH_BYTES = 32_768;

    private PhotoPanoramaStorage() {
    }

    private static Path resolvePanoPath(MinecraftServer server, UUID photoId) {
        return server.getWorldPath(LevelResource.ROOT)
                .resolve("data")
                .resolve("framebound_photos")
                .resolve(photoId + "_pano.png");
    }

    private static Path resolveDepthPath(MinecraftServer server, UUID photoId) {
        return server.getWorldPath(LevelResource.ROOT)
                .resolve("data")
                .resolve("framebound_photos")
                .resolve(photoId + "_depth.bin");
    }

    public static boolean savePanorama(MinecraftServer server, UUID photoId, byte[] panoPngBytes, byte[] depthBytes) {
        if (!PhotoImageStorage.isValidPng(panoPngBytes)) {
            return false;
        }
        if (depthBytes != null && depthBytes.length > MAX_DEPTH_BYTES) {
            return false;
        }
        Path panoPath = resolvePanoPath(server, photoId);
        Path depthPath = resolveDepthPath(server, photoId);
        try {
            Files.createDirectories(panoPath.getParent());
            Files.write(panoPath, panoPngBytes);
            if (depthBytes != null && depthBytes.length > 0) {
                Files.write(depthPath, depthBytes);
            } else {
                Files.deleteIfExists(depthPath);
            }
            return true;
        } catch (IOException e) {
            LOGGER.error("Failed to save panorama for {}", photoId, e);
            return false;
        }
    }

    public static Optional<byte[]> loadPanoramaPng(MinecraftServer server, UUID photoId) {
        Path path = resolvePanoPath(server, photoId);
        if (!Files.isRegularFile(path)) {
            return Optional.empty();
        }
        try {
            byte[] bytes = Files.readAllBytes(path);
            return PhotoImageStorage.isValidPng(bytes) ? Optional.of(bytes) : Optional.empty();
        } catch (IOException e) {
            LOGGER.error("Failed to read panorama for {}", photoId, e);
            return Optional.empty();
        }
    }

    public static byte[] loadDepthBytes(MinecraftServer server, UUID photoId) {
        Path path = resolveDepthPath(server, photoId);
        if (!Files.isRegularFile(path)) {
            return new byte[0];
        }
        try {
            byte[] bytes = Files.readAllBytes(path);
            if (bytes.length > MAX_DEPTH_BYTES) {
                return new byte[0];
            }
            return bytes;
        } catch (IOException e) {
            LOGGER.error("Failed to read depth map for {}", photoId, e);
            return new byte[0];
        }
    }

    public static void deletePanorama(MinecraftServer server, UUID photoId) {
        try {
            Files.deleteIfExists(resolvePanoPath(server, photoId));
            Files.deleteIfExists(resolveDepthPath(server, photoId));
        } catch (IOException e) {
            LOGGER.warn("Failed to delete panorama files for {}", photoId, e);
        }
    }
}
