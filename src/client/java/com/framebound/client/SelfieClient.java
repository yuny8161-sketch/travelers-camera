package com.framebound.client;

import com.framebound.world.SelfiePose;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;


public final class SelfieClient {
    static KeyMapping TOGGLE, RESET;

    static void register() {
        TOGGLE = bind("selfie", com.mojang.blaze3d.platform.InputConstants.KEY_B);
        RESET = bind("selfie_reset", com.mojang.blaze3d.platform.InputConstants.KEY_R);
    }
    private static CameraType previous;
    private static SelfiePose pose;
    static float subjectDepth = 2.65f;

    private static KeyMapping bind(String name, int key) {
        return KeyMappingHelper.registerKeyMapping(new KeyMapping("key.framebound." + name,
                InputConstants.Type.KEYBOARD, key, com.framebound.client.FrameboundClientMod.CATEGORY));
    }

    public static boolean active() {
        return pose != null && !CameraViewfinderClient.isPanoramaCapturing();
    }

    // previous stays set through all panorama faces, even after the viewfinder closes.
    public static boolean hideHeldItems(Entity entity) {
        return previous != null && entity == Minecraft.getInstance().player;
    }

    public static SelfiePose pose() { return pose; }

    static void tick(Minecraft mc) {
        if (active() && (mc.options.getCameraType() != CameraType.THIRD_PERSON_FRONT
                || mc.getCameraEntity() != mc.player)) exit();
        while (TOGGLE.consumeClick()) {
            if (!CameraViewfinderClient.isActive() || mc.player == null || mc.gui.screen() != null
                    || mc.getCameraEntity() != mc.player) continue;
            if (active()) {
                exit();
            } else {
                previous = mc.options.getCameraType();
                pose = SelfiePose.front(mc.player.getYRot());
                mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
            }
        }
        while (RESET.consumeClick()) {
            if (active()) pose = SelfiePose.front(mc.player.getYRot());
        }
        if (!active() || !mc.isWindowActive()) return;
        long window = mc.getWindow().handle();
        int x = axis(window, com.mojang.blaze3d.platform.InputConstants.KEY_RIGHT, com.mojang.blaze3d.platform.InputConstants.KEY_LEFT);
        int y = axis(window, com.mojang.blaze3d.platform.InputConstants.KEY_UP, com.mojang.blaze3d.platform.InputConstants.KEY_DOWN);
        if (x != 0 || y != 0) pose = pose.move(0, x * .022, y * .022);
    }

    private static int axis(long window, int plus, int minus) {
        return (InputConstants.isKeyDown(plus) ? 1 : 0)
                - (InputConstants.isKeyDown(minus) ? 1 : 0);
    }

    static void exit() {
        pose = null;
        if (!CameraViewfinderClient.isPanoramaCapturing()) restore();
    }

    // Keep the avatar visible until every panorama face has been captured.
    static void restore() {
        if (pose != null || previous == null) return;
        var options = Minecraft.getInstance().options;
        if (options.getCameraType() == CameraType.THIRD_PERSON_FRONT) options.setCameraType(previous);
        previous = null;
    }

    public static void orbit(double dx, double dy) {
        pose = pose.turn(dx * .15, dy * .15);
    }

    public static void dolly(double delta) {
        pose = pose.move(-delta * .25, 0, 0);
    }

    public static Vec3 position(Entity entity, BlockGetter level, float partialTick) {
        Vec3 eye = entity.getEyePosition(partialTick);
        Vec3 target = entity.getPosition(partialTick).add(0, entity.getBbHeight() * (.57 + .14 * (CameraViewfinderClient.getZoom() - 1)), 0);
        Vec3 delta = pose.position(target).subtract(eye);
        double length = delta.length();
        double allowed = length;
        for (int i = 0; i <= 8; i++) {
            Vec3 start = i == 8 ? eye : eye.add((i & 1) == 0 ? -.1 : .1,
                    (i & 2) == 0 ? -.1 : .1, (i & 4) == 0 ? -.1 : .1);
            var hit = level.clip(new ClipContext(start, start.add(delta),
                    ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, entity));
            if (hit.getType() != HitResult.Type.MISS)
                allowed = Math.min(allowed, Math.max(0, start.distanceTo(hit.getLocation()) - .12));
        }
        Vec3 camera = eye.add(delta.normalize().scale(allowed));
        subjectDepth = (float)Math.max(.3, target.subtract(camera).dot(pose.look()));
        return camera;
    }
}
