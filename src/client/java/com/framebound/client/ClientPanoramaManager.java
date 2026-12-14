package com.framebound.client;

import com.framebound.FrameboundMod;
import com.framebound.network.ModPayloads;
import com.framebound.world.PortalDepthMath;
import com.mojang.blaze3d.platform.NativeImage;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Client-side cache for 5-face panorama atlas textures and terrain depth maps.
 */
public final class ClientPanoramaManager {
    private static final Logger LOGGER = LoggerFactory.getLogger("framebound-client-pano");
    private static final Map<UUID, ResourceLocation> ATLAS_TEXTURES = new HashMap<>();
    private static final Map<UUID, Integer> ATLAS_FACE_COUNTS = new HashMap<>();
    private static final Map<UUID, byte[]> DEPTH_CACHE = new HashMap<>();
    private static final Set<UUID> PENDING = new HashSet<>();
    private static final Set<UUID> MISSING = new HashSet<>();

    private ClientPanoramaManager() {
    }

    public static void putLocal(UUID photoId, byte[] atlasPngBytes, byte[] depthBytes) {
        if (photoId == null) {
            return;
        }
        Minecraft.getInstance().execute(() -> registerPanorama(photoId, atlasPngBytes, depthBytes));
    }

    public static void onReceivePanorama(UUID photoId, byte[] atlasPngBytes, byte[] depthBytes) {
        if (photoId == null) {
            return;
        }
        PENDING.remove(photoId);
        if (atlasPngBytes == null || atlasPngBytes.length == 0) {
            MISSING.add(photoId);
            return;
        }
        MISSING.remove(photoId);
        registerPanorama(photoId, atlasPngBytes, depthBytes);
    }

    public static ResourceLocation getAtlasOrRequest(UUID photoId) {
        if (photoId == null) {
            return null;
        }
        ResourceLocation cached = ATLAS_TEXTURES.get(photoId);
        if (cached != null) {
            return cached;
        }
        if (!MISSING.contains(photoId) && PENDING.add(photoId) && Minecraft.getInstance().getConnection() != null) {
            ClientPlayNetworking.send(new ModPayloads.RequestPanoramaPayload(photoId));
        }
        return null;
    }

    public static byte[] getDepth(UUID photoId) {
        return photoId == null ? null : DEPTH_CACHE.get(photoId);
    }

    public static int getFaceCount(UUID photoId) {
        return photoId == null
                ? PortalDepthMath.LEGACY_FACE_COUNT
                : ATLAS_FACE_COUNTS.getOrDefault(photoId, PortalDepthMath.LEGACY_FACE_COUNT);
    }

    private static void registerPanorama(UUID photoId, byte[] atlasPngBytes, byte[] depthBytes) {
        if (atlasPngBytes == null || atlasPngBytes.length == 0) {
            return;
        }
        try (ByteArrayInputStream input = new ByteArrayInputStream(atlasPngBytes)) {
            NativeImage image = NativeImage.read(input);
            int faces = Math.max(
                    PortalDepthMath.LEGACY_FACE_COUNT,
                    Math.min(PortalDepthMath.FACE_COUNT, Math.round((float) image.getWidth() / Math.max(1, image.getHeight())))
            );
            DynamicTexture texture = new DynamicTexture(image);
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath(
                    FrameboundMod.MOD_ID,
                    "pano/" + photoId.toString().replace("-", "")
            );
            Minecraft mc = Minecraft.getInstance();
            ResourceLocation previous = ATLAS_TEXTURES.put(photoId, id);
            if (previous != null && !previous.equals(id)) {
                mc.getTextureManager().release(previous);
            }
            mc.getTextureManager().register(id, texture);
            ATLAS_FACE_COUNTS.put(photoId, faces);
            if (depthBytes != null && depthBytes.length > 0) {
                DEPTH_CACHE.put(photoId, Arrays.copyOf(depthBytes, depthBytes.length));
            } else {
                DEPTH_CACHE.remove(photoId);
            }
            PENDING.remove(photoId);
            MISSING.remove(photoId);
        } catch (IOException e) {
            LOGGER.warn("Failed to decode panorama atlas {}", photoId, e);
        }
    }

    public static void clearAll() {
        Minecraft mc = Minecraft.getInstance();
        for (ResourceLocation id : ATLAS_TEXTURES.values()) {
            mc.getTextureManager().release(id);
        }
        ATLAS_TEXTURES.clear();
        ATLAS_FACE_COUNTS.clear();
        DEPTH_CACHE.clear();
        PENDING.clear();
        MISSING.clear();
    }
}
