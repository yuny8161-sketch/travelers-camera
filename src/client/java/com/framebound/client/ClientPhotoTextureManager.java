package com.framebound.client;

import com.framebound.FrameboundMod;
import com.framebound.network.ModPayloads;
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
import java.util.LinkedHashMap;
import com.framebound.network.PhotoTransfer;
import com.framebound.world.PhotoImageStorage;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class ClientPhotoTextureManager {
    private static final Logger LOGGER = LoggerFactory.getLogger("framebound-client-textures");
    private static final Map<UUID, ResourceLocation> CACHE = new LinkedHashMap<>(32, .75f, true);
    private static final PhotoTransfer DOWNLOAD = new PhotoTransfer();
    private static final Map<UUID, Long> LAST_USE = new HashMap<>();
    private static final int CACHE_TARGET = 16;
    private static final Map<UUID, byte[]> PNG_CACHE = new HashMap<>();
    private static final Set<UUID> PENDING = new HashSet<>();

    private ClientPhotoTextureManager() {
    }

    public static void putLocal(UUID photoId, byte[] pngBytes) {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> registerTexture(photoId, pngBytes));
    }

    static ResourceLocation getLocal(UUID photoId) {
        ResourceLocation id = CACHE.get(photoId);
        if (id != null) LAST_USE.put(photoId, net.minecraft.Util.getMillis());
        return id;
    }

    public static ResourceLocation getOrRequest(UUID photoId) {
        ResourceLocation cached = getLocal(photoId);
        if (cached != null) {
            return cached;
        }
        if (PENDING.add(photoId) && Minecraft.getInstance().getConnection() != null) {
            ClientPlayNetworking.send(new ModPayloads.RequestPhotoImagePayload(photoId));
        }
        return null;
    }

    public static byte[] getPngBytes(UUID photoId) {
        byte[] bytes = PNG_CACHE.get(photoId);
        return bytes == null ? null : Arrays.copyOf(bytes, bytes.length);
    }

    public static boolean hasPngBytes(UUID photoId) {
        return PNG_CACHE.containsKey(photoId);
    }

    static void receivePart(ModPayloads.PhotoPart part) {
        if (PENDING.contains(part.photoId()))
            DOWNLOAD.append(part.photoId(), part.offset(), part.total(), part.data());
    }

    public static void onReceiveImage(UUID photoId, byte[] pngBytes) {
        if (PENDING.remove(photoId)) registerTexture(photoId, DOWNLOAD.finish(photoId, pngBytes));
    }

    private static void registerTexture(UUID photoId, byte[] pngBytes) {
        if (!PhotoImageStorage.isValidPhoto(pngBytes)) {
            return;
        }
        try (ByteArrayInputStream input = new ByteArrayInputStream(pngBytes)) {
            NativeImage image = NativeImage.read(input);
            DynamicTexture texture = new DynamicTexture(image);
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath(
                    FrameboundMod.MOD_ID,
                    "photo/" + photoId.toString().replace("-", "")
            );
            Minecraft mc = Minecraft.getInstance();
            ResourceLocation previous = CACHE.put(photoId, id);
            if (previous != null && !previous.equals(id)) {
                mc.getTextureManager().release(previous);
            }
            mc.getTextureManager().register(id, texture);
            PNG_CACHE.put(photoId, Arrays.copyOf(pngBytes, pngBytes.length));
            long now = net.minecraft.Util.getMillis();
            LAST_USE.put(photoId, now);
            // Avoid evicting visible gallery walls and immediately downloading them again.
            while (CACHE.size() > CACHE_TARGET) {
                UUID oldest = CACHE.keySet().iterator().next();
                if (now - LAST_USE.get(oldest) < 5000) break;
                mc.getTextureManager().release(CACHE.remove(oldest));
                LAST_USE.remove(oldest);
                PNG_CACHE.remove(oldest);
            }
        } catch (IOException e) {
            LOGGER.warn("Failed to decode photo texture {}", photoId, e);
        }
    }

    public static void clearAll() {
        Minecraft mc = Minecraft.getInstance();
        for (ResourceLocation id : CACHE.values()) {
            mc.getTextureManager().release(id);
        }
        CACHE.clear();
        PNG_CACHE.clear();
        PENDING.clear();
        DOWNLOAD.reset();
        LAST_USE.clear();
    }
}
