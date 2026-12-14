package com.framebound.client;

import com.framebound.CameraSettings;
import com.framebound.ModItems;
import com.framebound.PhotoFilter;
import com.framebound.PhotoKind;
import com.framebound.item.CameraItem;
import com.framebound.network.ModPayloads;
import com.framebound.network.PhotoTransfer;
import com.framebound.world.CreatureSnapshotHelper;
import com.framebound.world.MemorySnapshotBuilder;
import com.framebound.world.PortalDepthMath;
import com.mojang.blaze3d.platform.NativeImage;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.UUID;

public final class CameraViewfinderClient {
    private static final Logger LOGGER = LoggerFactory.getLogger("framebound-camera");

    private static boolean active = false;
    private static InteractionHand activeHand = InteractionHand.MAIN_HAND;
    private static float zoom = 1.0f;
    private static boolean capturePending = false;
    private static PhotoShotHud shot;
    private static long focusStart;

    // Live viewfinder creature scan state (for LIVING mode)
    static int focusedEntityId() { return focusedEntityId; }
    private static int focusedEntityId = -1;
    private static String focusedName = "";
    private static boolean focusedRare = false;
    private static int sceneMobCount = 0;

    // 5-face panorama capture state machine (authentic original shader colors)
    private static boolean panoCapturing = false;
    private static boolean disabledRenderHand = false;
    private static UUID panoPhotoId = null;
    private static float panoBaseYaw = 0.0f;
    private static Vec3 panoEyePos = null;
    private static int panoFaceIndex = 0;
    private static int panoSettleFrames = 0;
    private static final NativeImage[] PANO_FACE_IMAGES = new NativeImage[PortalDepthMath.FACE_COUNT];

    private CameraViewfinderClient() {
    }

    public static boolean isActive() {
        return active;
    }

    public static boolean isPanoramaCapturing() {
        return panoCapturing;
    }

    public static Vec3 getPanoramaEyePos() {
        return panoEyePos;
    }

    public static float getPanoramaYaw() {
        return switch (panoFaceIndex) {
            case PortalDepthMath.FACE_LEFT -> panoBaseYaw - 90.0f;
            case PortalDepthMath.FACE_RIGHT -> panoBaseYaw + 90.0f;
            case PortalDepthMath.FACE_BACK -> panoBaseYaw + 180.0f;
            default -> panoBaseYaw;
        };
    }

    public static float getPanoramaPitch() {
        return switch (panoFaceIndex) {
            case PortalDepthMath.FACE_UP -> -90.0f;
            case PortalDepthMath.FACE_DOWN -> 90.0f;
            default -> 0.0f;
        };
    }

    public static double getPanoramaVerticalFov() {
        Minecraft mc = Minecraft.getInstance();
        int w = mc.gameRenderer.mainRenderTarget().width;
        int h = mc.gameRenderer.mainRenderTarget().height;
        if (w <= 0 || h <= 0 || w >= h) {
            return 90.0;
        }
        return Math.toDegrees(2.0 * Math.atan((double) h / w));
    }

    public static float getZoom() {
        return PortraitClient.zoom(SelfieClient.active() ? 1.0f : zoom);
    }

    public static void deactivate() {
        active = false;
        PortraitClient.resetPreview();
        SelfieClient.exit();
        capturePending = false;
        zoom = 1.0f;
        resetCreatureScan();
    }

    private static void resetCreatureScan() {
        focusedEntityId = -1;
        focusedName = "";
        focusedRare = false;
        sceneMobCount = 0;
    }

    public static void cancelPanoramaCapture() {
        shot = null;
        PhotoAfterglow.clear();
        panoCapturing = false;
        SelfieClient.restore();
        if (disabledRenderHand) {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.gameRenderer != null) {

            }
            disabledRenderHand = false;
        }
        panoPhotoId = null;
        panoEyePos = null;
        panoFaceIndex = 0;
        panoSettleFrames = 0;
        for (int i = 0; i < PANO_FACE_IMAGES.length; i++) {
            if (PANO_FACE_IMAGES[i] != null) {
                PANO_FACE_IMAGES[i].close();
                PANO_FACE_IMAGES[i] = null;
            }
        }
    }

    public static void onCameraRightClick(InteractionHand hand) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.gui.screen() != null || panoCapturing || MemoryAtmosphereClient.isInMemoryWorld(mc.level)) {
            deactivate();
            return;
        }
        if (!active) {
            shot = null;
            PhotoAfterglow.clear();
            focusStart = net.minecraft.util.Util.getMillis();
            active = true;
            activeHand = hand;
            zoom = 1.0f;
            mc.player.playSound(SoundEvents.SPYGLASS_USE, 0.7f, 1.25f);
        } else if (!capturePending) {
            activeHand = hand;
            capturePending = true;
        }
    }

    public static void shutter() {
        var mc=Minecraft.getInstance();
        if (!active || capturePending || mc.player==null || mc.player.isShiftKeyDown()
                || !mc.player.getItemInHand(activeHand).is(ModItems.CAMERA)) return;
        capturePending=true;
    }

    public static void adjustZoom(double scrollDelta) {
        if (!active) {
            return;
        }
        focusStart = net.minecraft.util.Util.getMillis();
        zoom = Math.max(1.0f, Math.min(4.0f, zoom + (float) scrollDelta * 0.25f));
    }

    public static void tick(Minecraft mc) {
        if (!active) {
            return;
        }
        Player player = mc.player;
        if (player == null || !player.isAlive() || mc.level == null || mc.gui.screen() != null || player.isShiftKeyDown() || MemoryAtmosphereClient.isInMemoryWorld(mc.level)) {
            deactivate();
            return;
        }
        ItemStack stack = player.getItemInHand(activeHand);
        if (!stack.is(ModItems.CAMERA)) {
            deactivate();
            return;
        }
        if (com.mojang.blaze3d.platform.InputConstants.isKeyDown(com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE)) {
            deactivate();
            return;
        }
        if (CameraItem.getMode(stack) == PhotoKind.LIVING) {
            updateCreatureScan(mc, player, CameraItem.getSettings(stack));
        } else {
            resetCreatureScan();
        }
    }

    private static void updateCreatureScan(Minecraft mc, Player player, CameraSettings settings) {
        if (mc.level == null) {
            resetCreatureScan();
            return;
        }
        double r = Math.max(settings.forwardRange(), settings.coreRadius()) + 4.0;
        AABB box = player.getBoundingBox().inflate(r);
        java.util.List<Mob> mobs = mc.level.getEntitiesOfClass(Mob.class, box, Mob::isAlive);

        int count = 0;
        Mob bestFocus = null;
        double bestDot = Math.cos(Math.toRadians(9.0));
        var camera = mc.gameRenderer.mainCamera();
        boolean selfie = SelfieClient.active();
        Vec3 eye = selfie ? camera.position() : player.getEyePosition();
        Vec3 look = selfie ? SelfieClient.pose().look() : player.getLookAngle().normalize();

        for (Mob mob : mobs) {
            double signed = MemorySnapshotBuilder.signedDistanceInside(
                    mob.getX() - player.getX(),
                    mob.getZ() - player.getZ(),
                    selfie ? camera.yRot() : player.getYRot(),
                    selfie ? camera.xRot() : player.getXRot(),
                    settings.forwardRange(),
                    settings.coreRadius(),
                    settings.effectiveHorizontalAngle()
            );
            if (signed >= -1.0) {
                count++;
            }
            double distSq = mob.distanceToSqr(player);
            if (distSq > 24.0 * 24.0) {
                continue;
            }
            AABB bb = mob.getBoundingBox().inflate(0.25);
            boolean directHit = bb.clip(eye, eye.add(look.scale(24.0))).isPresent();
            Vec3 center = mob.getBoundingBox().getCenter();
            double dist = center.distanceTo(eye);
            double dot = dist > 0.1 ? center.subtract(eye).scale(1.0 / dist).dot(look) : 1.0;
            if (!directHit && dot < bestDot) {
                continue;
            }
            BlockHitResult wallHit = mc.level.clip(new ClipContext(
                    eye, center, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, player));
            if (wallHit.getType() != HitResult.Type.MISS
                    && wallHit.getLocation().distanceToSqr(eye) + 0.5 < center.distanceToSqr(eye)) {
                continue;
            }
            double scoreDot = directHit ? Math.max(dot, 0.999) : dot;
            if (scoreDot > bestDot || (directHit && bestFocus == null)) {
                bestDot = scoreDot;
                bestFocus = mob;
            }
        }

        sceneMobCount = count;
        if (bestFocus != null) {
            focusedEntityId = bestFocus.getId();
            focusedName = bestFocus.getDisplayName().getString();
            focusedRare = CreatureSnapshotHelper.isRareVariant(bestFocus);
        } else {
            focusedEntityId = -1;
            focusedName = "";
            focusedRare = false;
        }
    }

    private static boolean pendingRead;
    public static void onWorldRenderEnd() {
        if (pendingRead) return;
        if (panoCapturing) {
            stepPanoramaCapture();
            return;
        }
        if (!capturePending) {
            if (active) PortraitClient.renderPreview();
            return;
        }
        capturePending = false;
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null || mc.getConnection() == null || MemoryAtmosphereClient.isInMemoryWorld(mc.level)) {
            deactivate();
            return;
        }

        ItemStack stack = player.getItemInHand(activeHand);
        PhotoKind mode = stack.is(ModItems.CAMERA) ? CameraItem.getMode(stack) : PhotoKind.MEMORY;
        CameraSettings settings = stack.is(ModItems.CAMERA) ? CameraItem.getSettings(stack) : CameraSettings.DEFAULT;
        PhotoFilter filter = settings.filter() != null ? settings.filter() : PhotoFilter.NONE;

        var target=mc.gameRenderer.mainRenderTarget();
        boolean hd = ClientPlayNetworking.canSend(ModPayloads.PhotoPart.TYPE);
        int units = PhotoTransfer.frameUnits(target.width, target.height);
        if (!hd) units = Math.min(units, 40);
        var exposure=PortraitClient.shutter(units*16,units*9);
        var camera = mc.gameRenderer.mainCamera();
        boolean selfie = SelfieClient.active();
        float yaw = selfie ? camera.yRot() : player.getYRot();
        float pitch = selfie ? camera.xRot() : player.getXRot();
        Vec3 origin = selfie ? camera.position() : player.getEyePosition();
        float baseFov = mc.options.fov().get().floatValue();
        float effectiveFov = Math.max(18.0f, Math.min(115.0f, baseFov / getZoom()));
        int renderDistChunks = mc.options.getEffectiveRenderDistance();
        int subject = focusedEntityId;
        String subjectName = focusedName;
        float shutterZoom=getZoom();
        pendingRead = true;
        Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), full -> mc.execute(() -> {
            pendingRead = false;
            try (full) {
                if (mc.player != player || !active) return;
                int unitsFinal=PhotoTransfer.frameUnits(full.getWidth(),full.getHeight());
                if (!hd) unitsFinal=Math.min(unitsFinal,40);
                byte[] pngBytes = encodeCroppedPng(full, unitsFinal * 16, unitsFinal * 9, filter, exposure);
                if (!hd && pngBytes.length > 480_000)
                    pngBytes = encodeCroppedPng(full, 480, 270, filter, exposure);

                UUID photoId = UUID.randomUUID();
                ClientPhotoTextureManager.putLocal(photoId, pngBytes);
                int total = pngBytes.length;
                byte[] tail = hd ? PhotoTransfer.split(pngBytes, (offset, part) -> ClientPlayNetworking.send(
                        new ModPayloads.PhotoPart(photoId, offset, total, part))) : pngBytes;
                ClientPlayNetworking.send(new ModPayloads.CapturePhotoPayload(
                        photoId,
                        mode,
                        yaw, pitch, shutterZoom,
                        effectiveFov,
                        renderDistChunks,
                        settings,
                        tail,
                        mode == PhotoKind.LIVING ? subject : -1
                ));
                player.playSound(SoundEvents.UI_BUTTON_CLICK.value(), 0.9f, 1.5f);
                player.playSound(SoundEvents.SPYGLASS_STOP_USING, 0.7f, 1.15f);

                // Queue 5-face stereo panorama capture right behind shutter flash
                beginPanoramaCapture(photoId, yaw, origin);
                shot = new PhotoShotHud(photoId, mode, subject,
                        mode == PhotoKind.LIVING && subject >= 0 ? subjectName : "");
            } catch (Exception e) {
                LOGGER.error("Failed to capture photo from render target", e);
            } finally {
                deactivate();
            }
        }));
    }

    public static void startPanoramaRecapture(UUID photoId, float baseYaw, Vec3 eyePos) {
        if (photoId == null || panoCapturing || active) {
            return;
        }
        beginPanoramaCapture(photoId, baseYaw, eyePos);
    }

    private static void beginPanoramaCapture(UUID photoId, float baseYaw, Vec3 eyePos) {
        cancelPanoramaCapture();
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.gameRenderer != null) {

            disabledRenderHand = true;
        }
        panoCapturing = true;
        panoPhotoId = photoId;
        panoBaseYaw = baseYaw;
        panoEyePos = eyePos;
        panoFaceIndex = 0;
        panoSettleFrames = 0;
    }

    private static void stepPanoramaCapture() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.getConnection() == null || panoPhotoId == null) {
            cancelPanoramaCapture();
            return;
        }
        // Let shader TAA settle cleanly before capturing each face (2 frames on face 0 after hiding hand)
        int requiredSettle = (panoFaceIndex == 0) ? 2 : 1;
        if (panoSettleFrames < requiredSettle) {
            panoSettleFrames++;
            return;
        }
        UUID expectedPhoto=panoPhotoId;
        int expectedFace=panoFaceIndex;
        pendingRead = true;
        Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), full -> mc.execute(() -> {
            pendingRead = false;
            try (full) {
                if (!panoCapturing || mc.level == null || !expectedPhoto.equals(panoPhotoId) || expectedFace!=panoFaceIndex) return;
                PANO_FACE_IMAGES[panoFaceIndex] = downsampleSquareFace(full, 256);
            } catch (Exception e) {
                LOGGER.warn("Failed to capture panorama face {}", panoFaceIndex, e);
                cancelPanoramaCapture();
                return;
            }

            panoFaceIndex++;
            panoSettleFrames = 0;

            if (panoFaceIndex >= PortalDepthMath.FACE_COUNT) {
                finishPanoramaCapture(mc);
            }
        }));
    }

    private static void finishPanoramaCapture(Minecraft mc) {
        UUID photoId = panoPhotoId;
        float baseYaw = panoBaseYaw;
        Vec3 eyePos = panoEyePos != null ? panoEyePos : mc.player.getEyePosition();
        try {
            byte[] atlasBytes = encodePanoramaAtlas(PANO_FACE_IMAGES, 256);
            if (atlasBytes.length > 480_000) {
                atlasBytes = encodePanoramaAtlas(PANO_FACE_IMAGES, 192);
            }
            if (atlasBytes.length > 480_000) {
                atlasBytes = encodePanoramaAtlas(PANO_FACE_IMAGES, 128);
            }
            if (atlasBytes.length > 480_000) {
                atlasBytes = encodePanoramaAtlas(PANO_FACE_IMAGES, 96);
            }
            byte[] depthBytes = sampleTerrainDepthMap(mc, eyePos, baseYaw);
            ClientPanoramaManager.putLocal(photoId, atlasBytes, depthBytes);
            ClientPlayNetworking.send(new ModPayloads.UploadPanoramaPayload(photoId, atlasBytes, depthBytes));
        } catch (Exception e) {
            LOGGER.warn("Failed to encode/upload 5-face panorama", e);
        } finally {
            PhotoShotHud completed = shot;
            cancelPanoramaCapture();
            if (completed != null) {
                completed.finish();
                shot = completed;
            }
            FrameboundVfxClient.onPanoramaCaptureFinished();
            PortraitClient.notifyFallback();
        }
    }

    private static NativeImage downsampleSquareFace(NativeImage src, int targetSize) {
        int srcW = src.getWidth();
        int srcH = src.getHeight();
        int cropSize = Math.max(1, Math.min(srcW, srcH));
        int offsetX = (srcW - cropSize) / 2;
        int offsetY = (srcH - cropSize) / 2;

        NativeImage out = new NativeImage(targetSize, targetSize, false);
        for (int y = 0; y < targetSize; y++) {
            int sy0 = Math.min(srcH - 1, offsetY + (y * cropSize) / targetSize);
            int sy1 = Math.min(srcH, Math.max(sy0 + 1, offsetY + ((y + 1) * cropSize) / targetSize));
            for (int x = 0; x < targetSize; x++) {
                int sx0 = Math.min(srcW - 1, offsetX + (x * cropSize) / targetSize);
                int sx1 = Math.min(srcW, Math.max(sx0 + 1, offsetX + ((x + 1) * cropSize) / targetSize));
                long sumC0 = 0;
                long sumC1 = 0;
                long sumC2 = 0;
                int count = 0;
                for (int sy = sy0; sy < sy1; sy++) {
                    for (int sx = sx0; sx < sx1; sx++) {
                        int rgba = net.minecraft.util.ARGB.toABGR(src.getPixel(sx, sy));
                        sumC0 += (rgba & 0xFF);
                        sumC1 += ((rgba >>> 8) & 0xFF);
                        sumC2 += ((rgba >>> 16) & 0xFF);
                        count++;
                    }
                }
                int packed = 0xFF000000
                        | ((int) (sumC2 / count) << 16)
                        | ((int) (sumC1 / count) << 8)
                        | (int) (sumC0 / count);
                out.setPixel(x,y,net.minecraft.util.ARGB.fromABGR(packed));
            }
        }
        return out;
    }

    private static byte[] encodePanoramaAtlas(NativeImage[] faces, int faceSize) throws IOException {
        try (NativeImage atlas = new NativeImage(faceSize * PortalDepthMath.FACE_COUNT, faceSize, false)) {
            for (int f = 0; f < PortalDepthMath.FACE_COUNT; f++) {
                NativeImage src = faces[f];
                if (src == null) {
                    continue;
                }
                int srcSize = src.getWidth();
                int xOffset = f * faceSize;
                for (int y = 0; y < faceSize; y++) {
                    int sy = Math.min(srcSize - 1, (y * srcSize) / faceSize);
                    for (int x = 0; x < faceSize; x++) {
                        int sx = Math.min(srcSize - 1, (x * srcSize) / faceSize);
                        atlas.setPixelABGR(xOffset + x, y, net.minecraft.util.ARGB.toABGR(src.getPixel(sx, sy)));
                    }
                }
            }
            return encodeImage(atlas);
        }
    }

    private static byte[] sampleTerrainDepthMap(Minecraft mc, Vec3 eyePos, float baseYawDeg) {
        byte[] out = new byte[PortalDepthMath.DEPTH_PAYLOAD_BYTES];
        out[0] = (byte) PortalDepthMath.DEPTH_VERSION;
        out[1] = (byte) PortalDepthMath.DEPTH_GRID;
        if (mc.level == null || mc.player == null) {
            java.util.Arrays.fill(out, PortalDepthMath.DEPTH_HEADER_BYTES, out.length, (byte) 255);
            return out;
        }

        double yawRad = Math.toRadians(baseYawDeg);
        double fwdX = -Math.sin(yawRad);
        double fwdZ = Math.cos(yawRad);
        double rightX = -Math.cos(yawRad);
        double rightZ = -Math.sin(yawRad);

        int grid = PortalDepthMath.DEPTH_GRID;
        for (int face = 0; face < PortalDepthMath.FACE_COUNT; face++) {
            for (int gy = 0; gy < grid; gy++) {
                float v = (gy + 0.5f) / grid;
                for (int gx = 0; gx < grid; gx++) {
                    float u = (gx + 0.5f) / grid;
                    PortalDepthMath.Vec3f localDir = PortalDepthMath.faceUvToDirection(face, u, v);
                    // Convert frame-local (+x right, +y up, -z forward) to world unit vector
                    double fwdComp = -localDir.z();
                    double wx = localDir.x() * rightX + fwdComp * fwdX;
                    double wy = localDir.y();
                    double wz = localDir.x() * rightZ + fwdComp * fwdZ;

                    Vec3 end = eyePos.add(
                            wx * PortalDepthMath.DEPTH_MAX_BLOCKS,
                            wy * PortalDepthMath.DEPTH_MAX_BLOCKS,
                            wz * PortalDepthMath.DEPTH_MAX_BLOCKS
                    );
                    BlockHitResult hit = mc.level.clip(new ClipContext(
                            eyePos, end, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, mc.player));
                    float dist = hit.getType() == HitResult.Type.MISS
                            ? Float.POSITIVE_INFINITY
                            : (float) hit.getLocation().distanceTo(eyePos);
                    int idx = PortalDepthMath.DEPTH_HEADER_BYTES + (face * grid + gy) * grid + gx;
                    out[idx] = PortalDepthMath.encodeDepth(dist);
                }
            }
        }
        return out;
    }

    public static void renderShutterVeil(GuiGraphicsExtractor graphics) {
        if (shot != null && shot.render(graphics)) return;
        Minecraft mc = Minecraft.getInstance();
        int w = mc.getWindow().getGuiScaledWidth();
        int h = mc.getWindow().getGuiScaledHeight();
        // Dark matte charcoal aperture veil with thin brass viewfinder trim
        graphics.fill(0, 0, w, h, 0xF20D0A08);
        int margin = 12;
        if (w > margin * 4 && h > margin * 4) {
            int cx = w / 2;
            int cy = h / 2;
            int gold = 0xCCDDB362;
            drawCorner(graphics, margin, margin, 1, 1, gold);
            drawCorner(graphics, w - margin - 1, margin, -1, 1, gold);
            drawCorner(graphics, margin, h - margin - 1, 1, -1, gold);
            drawCorner(graphics, w - margin - 1, h - margin - 1, -1, -1, gold);
            graphics.outline(cx - 26, cy - 26, 52, 52, 0x88DDB362);
        }
        Component msg = Component.translatable("gui.framebound.capturing_panorama");
        graphics.centeredText(mc.font, msg, w / 2, h / 2 + 34, 0xFFF3DFBA);
    }

    private static byte[] encodeCroppedPng(NativeImage src, int targetW, int targetH, PhotoFilter filter, PortraitClient.Depth exposure) throws IOException {
        int srcW = src.getWidth();
        int srcH = src.getHeight();
        double targetAspect = (double) targetW / targetH;
        double srcAspect = (double) srcW / srcH;

        int cropW;
        int cropH;
        if (srcAspect > targetAspect) {
            cropH = srcH;
            cropW = Math.max(1, (int) Math.round(srcH * targetAspect));
        } else {
            cropW = srcW;
            cropH = Math.max(1, (int) Math.round(srcW / targetAspect));
        }
        int offsetX = (srcW - cropW) / 2;
        int offsetY = (srcH - cropH) / 2;

        try (NativeImage scaled = new NativeImage(targetW, targetH, false)) {
            for (int y = 0; y < targetH; y++) {
                float normY = ((y + 0.5f) / targetH) * 2.0f - 1.0f;
                int sy0 = Math.min(srcH - 1, offsetY + (y * cropH) / targetH);
                int sy1 = Math.min(srcH, Math.max(sy0 + 1, offsetY + ((y + 1) * cropH) / targetH));
                for (int x = 0; x < targetW; x++) {
                    int sx0 = Math.min(srcW - 1, offsetX + (x * cropW) / targetW);
                    int sx1 = Math.min(srcW, Math.max(sx0 + 1, offsetX + ((x + 1) * cropW) / targetW));
                    long sumC0 = 0;
                    long sumC1 = 0;
                    long sumC2 = 0;
                    int count = 0;
                    for (int sy = sy0; sy < sy1; sy++) {
                        for (int sx = sx0; sx < sx1; sx++) {
                            int rgba = net.minecraft.util.ARGB.toABGR(src.getPixel(sx, sy));
                            sumC0 += (rgba & 0xFF);
                            sumC1 += ((rgba >>> 8) & 0xFF);
                            sumC2 += ((rgba >>> 16) & 0xFF);
                            count++;
                        }
                    }
                    int avgC0 = (int) (sumC0 / count);
                    int avgC1 = (int) (sumC1 / count);
                    int avgC2 = (int) (sumC2 / count);
                    int packed = 0xFF000000 | (avgC2 << 16) | (avgC1 << 8) | avgC0;
                    if (filter != null && filter != PhotoFilter.NONE) {
                        float normX = ((x + 0.5f) / targetW) * 2.0f - 1.0f;
                        packed = filter.applyToAbgr(packed, normX, normY);
                    }
                    scaled.setPixel(x,y,net.minecraft.util.ARGB.fromABGR(packed));
                }
            }
            PortraitClient.expose(scaled, exposure);
            return encodeImage(scaled);
        }
    }

    public static void renderViewfinderOverlay(GuiGraphicsExtractor graphics) {
        Minecraft mc = Minecraft.getInstance();
        int w = mc.getWindow().getGuiScaledWidth();
        int h = mc.getWindow().getGuiScaledHeight();


        // 16:9 letterbox frame
        int frameW = Math.min(w - 28, (int) ((h - 28) * (16.0 / 9.0)));
        int frameH = (int) (frameW * (9.0 / 16.0));
        int left = (w - frameW) / 2;
        int top = (h - frameH) / 2;
        int right = left + frameW;
        int bottom = top + frameH;

        int maskColor = 0xAA0A0807;
        graphics.fill(0, 0, w, top, maskColor);
        graphics.fill(0, bottom, w, h, maskColor);
        graphics.fill(0, top, left, bottom, maskColor);
        graphics.fill(right, top, w, bottom, maskColor);

        CameraSettings settings = CameraSettings.DEFAULT;
        if (mc.player != null && mc.player.getItemInHand(activeHand).is(ModItems.CAMERA)) {
            settings = CameraItem.getSettings(mc.player.getItemInHand(activeHand));
        }
        PhotoFilter filter = settings.filter() != null ? settings.filter() : PhotoFilter.NONE;
        if (filter != PhotoFilter.NONE && filter.worldTintArgb() != 0) {
            graphics.fill(left, top, right, bottom, filter.worldTintArgb());
        }

        // Rule-of-thirds subtle lines
        int gridColor = 0x38FFF5DF;
        int thirdW = frameW / 3;
        int thirdH = frameH / 3;
        graphics.fill(left + thirdW, top, left + thirdW + 1, bottom, gridColor);
        graphics.fill(left + thirdW * 2, top, left + thirdW * 2 + 1, bottom, gridColor);
        graphics.fill(left, top + thirdH, right, top + thirdH + 1, gridColor);
        graphics.fill(left, top + thirdH * 2, right, top + thirdH * 2 + 1, gridColor);

        // Center focus reticle
        int cx = w / 2;
        int cy = h / 2;
        // Corner brackets
        PhotoKind mode = PhotoKind.MEMORY;
        if (mc.player != null && mc.player.getItemInHand(activeHand).is(ModItems.CAMERA)) {
            mode = CameraItem.getMode(mc.player.getItemInHand(activeHand));
        }
        int accent = 0xFF000000 | mode.accentColor();
        drawCorner(graphics, left, top, 1, 1, accent);
        drawCorner(graphics, right - 1, top, -1, 1, accent);
        drawCorner(graphics, left, bottom - 1, 1, -1, accent);
        drawCorner(graphics, right - 1, bottom - 1, -1, -1, accent);

        float focus = Math.clamp((net.minecraft.util.Util.getMillis() - focusStart) / 230f, 0f, 1f);
        int radius = 10 + Math.round(9 * (1 - focus) * (1 - focus));
        if (mode != PhotoKind.LIVING || focusedEntityId < 0) {
            for (int dx = -1; dx <= 1; dx += 2) {
                for (int dy = -1; dy <= 1; dy += 2) {
                    int x = cx + dx * radius, y = cy + dy * radius;
                    graphics.fill(x, y, x - dx * 6, y - dy, accent);
                    graphics.fill(x, y, x - dx, y - dy * 6, accent);
                }
            }
        }
        graphics.fill(cx, cy, cx + 1, cy + 1, 0xCCFFF5DC);
        graphics.fill(left, bottom, right, h, 0xD4111012);
        graphics.fill(left, bottom, right, bottom + 1, accent);
        // Mode, Range & Zoom badge
        Font font = mc.font;
        Component modeLabel = Component.translatable(mode.translationKey());
        String zoomLabel = SelfieClient.active()
                ? Component.translatable("gui.framebound.selfie.status",
                    String.format(java.util.Locale.ROOT, "%.1f", SelfieClient.pose().distance()),
                    Math.round(SelfieClient.pose().pitch())).getString()
                : String.format("%.2fx", getZoom());
        graphics.text(font, modeLabel, left + 8, top + 8, accent, true);
        int nextLineY = top + 20;
        if (mode.isMemorySlice()) {
            Component rangeLabel = settings.circular()
                    ? Component.translatable("gui.framebound.viewfinder.range_circle", settings.forwardRange())
                    : Component.translatable("gui.framebound.viewfinder.range",
                            settings.forwardRange(), settings.coreRadius(), settings.horizontalAngle());
            graphics.text(font, rangeLabel, left + 8, nextLineY, 0xFFE5DEC9, true);
            nextLineY += 11;
        }
        if (mode == PhotoKind.LIVING) {
            Component mobLine = sceneMobCount > 0
                    ? Component.translatable("gui.framebound.viewfinder.creatures_count", sceneMobCount)
                    : Component.translatable("gui.framebound.viewfinder.creatures_hint");
            graphics.text(font, mobLine, left + 8, nextLineY, 0xFF7CEFA8, true);
            nextLineY += 11;
        }
        if (filter != PhotoFilter.NONE) {
            Component filterLabel = Component.translatable("gui.framebound.viewfinder.filter",
                    Component.translatable(filter.translationKey()));
            graphics.text(font, filterLabel, left + 8, nextLineY, 0xFFF2D492, true);
        }
        if (mode == PhotoKind.LIVING && focusedEntityId >= 0) {
            int lockColor = focusedRare ? 0xFFFFD65A : 0xFF66EE9A;
            graphics.outline(cx - 18, cy - 18, 36, 36, lockColor);
            String rareMark = focusedRare ? Component.translatable("gui.framebound.viewfinder.rare_tag").getString() : "";
            Component lockMsg = Component.translatable("gui.framebound.viewfinder.creature_lock", focusedName + rareMark);
            int lw = font.width(lockMsg) + 12;
            int lx = cx - lw / 2;
            int ly = cy + 24;
            graphics.fill(lx, ly, lx + lw, ly + 13, 0xCC111E17);
            graphics.outline(lx, ly, lw, 13, lockColor);
            graphics.centeredText(font, lockMsg, cx, ly + 2, lockColor);
        }
        graphics.text(font, zoomLabel, right - font.width(zoomLabel) - 8, top + 8, 0xFFF5E6C8, true);

        Component optics = PortraitClient.label();
        int labelY = bottom - (SelfieClient.active() ? 26 : 13);
        float labelScale = Math.min(1f, (frameW - 12f) / Math.max(1, font.width(optics)));
        graphics.pose().pushMatrix();
        graphics.pose().translate(cx, labelY);
        graphics.pose().scale(labelScale, labelScale);
        int half = font.width(optics) / 2 + 4;
        graphics.fill(-half, -2, half, 10, 0xA012110E);
        graphics.centeredText(font, optics, 0, 0, 0xFFFFDF9D);
        graphics.pose().popMatrix();
        if (SelfieClient.active()) {
            Component keys = Component.translatable("gui.framebound.selfie.keys",
                    SelfieClient.RESET.getTranslatedKeyMessage());
            float fit = Math.min(1f, (frameW - 10f) / Math.max(1, font.width(keys)));
            graphics.fill(left + 2, bottom - 14, right - 2, bottom - 1, 0x9812110E);
            graphics.pose().pushMatrix();
            graphics.pose().translate(cx, bottom - 12);
            graphics.pose().scale(fit, fit);
            graphics.centeredText(font, keys, 0, 0, 0xFFF2E4C7);
            graphics.pose().popMatrix();
        }
        Component hint = Component.translatable(SelfieClient.active()
                ? "gui.framebound.selfie.hint" : "gui.framebound.viewfinder.hint",
                SelfieClient.TOGGLE.getTranslatedKeyMessage());
        float hintScale=Math.min(1f,(w-6f)/Math.max(1,font.width(hint)));
        graphics.pose().pushMatrix();
        graphics.pose().translate(w/2,bottom + Math.max(1, (h - bottom - font.lineHeight) / 2));
        graphics.pose().scale(hintScale,hintScale);
        graphics.centeredText(font,hint,0,0,0xFFE6DCCB);
        graphics.pose().popMatrix();
    }

    public static void renderShot(GuiGraphicsExtractor graphics) {
        if (shot != null && (Minecraft.getInstance().gui.screen() != null || !shot.render(graphics))) {
            shot = null;
        }
    }

    private static void drawCorner(GuiGraphicsExtractor g, int x, int y, int dirX, int dirY, int color) {
        int len = 14;
        int thick = 2;
        if (dirX > 0) {
            g.fill(x, y, x + len, y + thick, color);
        } else {
            g.fill(x - len + 1, y, x + 1, y + thick, color);
        }
        if (dirY > 0) {
            g.fill(x, y, x + thick, y + len, color);
        } else {
            g.fill(x, y - len + 1, x + thick, y + 1, color);
        }
    }
    private static byte[] encodeImage(NativeImage image) throws java.io.IOException {
        int w=image.getWidth(), h=image.getHeight();
        var png=new java.awt.image.BufferedImage(w,h,java.awt.image.BufferedImage.TYPE_INT_ARGB);
        png.setRGB(0,0,w,h,image.getPixels(),0,w);
        var output=new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(png,"png",output);
        return output.toByteArray();
    }
}
