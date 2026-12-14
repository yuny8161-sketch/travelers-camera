package com.framebound.client.render;

import com.framebound.FrameboundMod;
import com.framebound.client.CameraViewfinderClient;
import com.framebound.client.PhotoAfterglow;
import com.framebound.client.FrameboundVfxClient;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.LightCoordsUtil;
import com.framebound.client.render.SceneBuffers;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.List;

/**
 * Renders shader-safe world-space spectacles under WorldRenderEvents.AFTER_ENTITIES:
 * - Living photo creature summoning viewfinder circles & starlight pillars
 */
public final class FrameboundWorldVfxRenderer {
    public static final Identifier VFX_WHITE =
            Identifier.fromNamespaceAndPath(FrameboundMod.MOD_ID, "textures/vfx/vfx_white.png");
    public static final Identifier VFX_GLOW_STRIP =
            Identifier.fromNamespaceAndPath(FrameboundMod.MOD_ID, "textures/vfx/vfx_glow_strip.png");
    public static final Identifier VFX_ADDITIVE_STRIP =
            Identifier.fromNamespaceAndPath(FrameboundMod.MOD_ID, "textures/vfx/vfx_additive_strip.png");
    public static final Identifier VFX_RING =
            Identifier.fromNamespaceAndPath(FrameboundMod.MOD_ID, "textures/vfx/vfx_ring.png");
    public static final Identifier VFX_ADDITIVE_RING =
            Identifier.fromNamespaceAndPath(FrameboundMod.MOD_ID, "textures/vfx/vfx_additive_ring.png");

    private FrameboundWorldVfxRenderer() {
    }

    public static void render(LevelRenderContext context) {
        if (CameraViewfinderClient.isPanoramaCapturing()
                || context.poseStack() == null
                || new SceneBuffers(context.submitNodeCollector()) == null
                || net.minecraft.client.Minecraft.getInstance().level == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        float partialTick = net.minecraft.client.Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
        Vec3 camPos = context.gameRenderer().mainCamera().position();
        PoseStack poseStack = context.poseStack();
        SceneBuffers consumers = new SceneBuffers(context.submitNodeCollector());
        ClientLevel level = net.minecraft.client.Minecraft.getInstance().level;

        poseStack.pushPose();
        poseStack.translate(-camPos.x, -camPos.y, -camPos.z);

        float pulse = PhotoAfterglow.warp();
        if (pulse > 0 && mc.player != null) {
            Vec3 p = mc.player.getPosition(partialTick);
            float angle = (level.getGameTime() % 120 + partialTick) * Mth.TWO_PI / 120f;
            var pose = poseStack.last();
            var ring = consumers.getBuffer(net.minecraft.client.renderer.rendertype.RenderTypes.entityTranslucentEmissive(VFX_RING));
            emitHorizontalRing(ring, pose, pose.pose(), (float)p.x, (float)p.y + .045f, (float)p.z,
                    1.12f, angle, 178, 105, 255, Math.round(230 * pulse), false);
            emitHorizontalRing(ring, pose, pose.pose(), (float)p.x, (float)p.y + .12f, (float)p.z,
                    .76f, -angle, 228, 192, 255, Math.round(180 * pulse), false);
        }
        renderCreatureSummons(poseStack, consumers, level, partialTick);

        poseStack.popPose();
    }

    private static void renderCreatureSummons(
            PoseStack poseStack,
            SceneBuffers consumers,
            ClientLevel level,
            float partialTick
    ) {
        List<FrameboundVfxClient.CreatureSummon> summons = FrameboundVfxClient.getActiveSummons();
        if (summons.isEmpty()) {
            return;
        }
        float duration = FrameboundVfxClient.getSummonDurationTicks();
        PoseStack.Pose pose = poseStack.last();
        Matrix4f mat = pose.pose();
        VertexConsumer addRing = consumers.getBuffer(net.minecraft.client.renderer.rendertype.RenderTypes.eyes(VFX_ADDITIVE_RING));
        VertexConsumer glowRing = consumers.getBuffer(net.minecraft.client.renderer.rendertype.RenderTypes.entityTranslucentEmissive(VFX_RING));
        VertexConsumer addStrip = consumers.getBuffer(net.minecraft.client.renderer.rendertype.RenderTypes.eyes(VFX_ADDITIVE_STRIP));
        VertexConsumer glowStrip = consumers.getBuffer(net.minecraft.client.renderer.rendertype.RenderTypes.entityTranslucentEmissive(VFX_GLOW_STRIP));
        VertexConsumer white = consumers.getBuffer(net.minecraft.client.renderer.rendertype.RenderTypes.entityTranslucentEmissive(VFX_WHITE));

        for (FrameboundVfxClient.CreatureSummon summon : summons) {
            float progress = Mth.clamp((summon.elapsedTicks + partialTick) / duration, 0.0f, 1.0f);
            float alpha = progress < 0.14f
                    ? progress / 0.14f
                    : (progress < 0.65f ? 1.0f : (1.0f - (progress - 0.65f) / 0.35f));
            if (alpha <= 0.01f) {
                continue;
            }
            Entity live = summon.entityId >= 0 ? level.getEntity(summon.entityId) : null;
            Vec3 pos = live != null && live.isAlive()
                    ? live.getPosition(partialTick)
                    : new Vec3(summon.x, summon.y, summon.z);

            int rgb = summon.accentRgb;
            int r = (rgb >> 16) & 0xFF;
            int g = (rgb >> 8) & 0xFF;
            int b = rgb & 0xFF;

            float baseRadius = Math.max(0.85f, summon.bbWidth * 1.15f);
            float ringR = baseRadius * (0.75f + 0.55f * (1.0f - (float) Math.pow(1.0f - progress, 2.0)));
            float cx = (float) pos.x;
            float cy = (float) pos.y + 0.04f;
            float cz = (float) pos.z;

            int addAlpha = Math.min(255, (int) (alpha * 215));
            int solidAlpha = Math.min(255, (int) (alpha * 150));

            // Ground rotating viewfinder circle + counter-rotating brass corner brackets
            float rot1 = progress * 2.4f;
            emitHorizontalRing(addRing, pose, mat, cx, cy, cz, ringR, rot1, r, g, b, addAlpha, true);
            emitHorizontalRing(glowRing, pose, mat, cx, cy + 0.01f, cz, ringR * 0.72f, -rot1 * 1.4f, 255, 226, 132, solidAlpha, false);
            emitGroundCornerBrackets(white, pose, mat, cx, cy + 0.015f, cz, ringR * 0.92f, rot1 * 0.6f, 255, 232, 150, solidAlpha);

            // Condensing vertical 8-sided starlight pillar
            float pillarH = Math.max(2.2f, summon.bbHeight * 2.4f + 1.4f) * (1.0f - 0.25f * progress);
            float pillarRBottom = baseRadius * (0.62f * (1.0f - 0.55f * progress));
            float pillarRTop = pillarRBottom * (0.35f + 0.65f * progress);
            float riseY = cy + progress * 0.8f;

            int sides = 8;
            for (int i = 0; i < sides; i++) {
                double a0 = (i / (double) sides) * Math.PI * 2.0 + rot1 * 0.5;
                double a1 = ((i + 1) / (double) sides) * Math.PI * 2.0 + rot1 * 0.5;
                float bx0 = (float) (cx + Math.cos(a0) * pillarRBottom);
                float bz0 = (float) (cz + Math.sin(a0) * pillarRBottom);
                float bx1 = (float) (cx + Math.cos(a1) * pillarRBottom);
                float bz1 = (float) (cz + Math.sin(a1) * pillarRBottom);

                float tx0 = (float) (cx + Math.cos(a0) * pillarRTop);
                float tz0 = (float) (cz + Math.sin(a0) * pillarRTop);
                float tx1 = (float) (cx + Math.cos(a1) * pillarRTop);
                float tz1 = (float) (cz + Math.sin(a1) * pillarRTop);

                emitPremulDoubleQuad(
                        addStrip, pose, mat,
                        tx0, riseY + pillarH, tz0, bx0, riseY, bz0,
                        bx1, riseY, bz1, tx1, riseY + pillarH, tz1,
                        r, g, b, (int) (addAlpha * 0.65f), 0f, 0f, 1f, 1f
                );
                emitDoubleQuad(
                        glowStrip, pose, mat,
                        tx0, riseY + pillarH, tz0, bx0, riseY, bz0,
                        bx1, riseY, bz1, tx1, riseY + pillarH, tz1,
                        255, 240, 190, (int) (solidAlpha * 0.35f), 0f, 0f, 1f, 1f
                );
            }
        }
    }

    private static void emitHorizontalRing(
            VertexConsumer vc,
            PoseStack.Pose pose,
            Matrix4f mat,
            float cx,
            float cy,
            float cz,
            float radius,
            float rotRad,
            int r,
            int g,
            int b,
            int alpha,
            boolean premultiplyForAdditive
    ) {
        float cos = (float) Math.cos(rotRad);
        float sin = (float) Math.sin(rotRad);
        float rx = radius * (cos - sin);
        float rz = radius * (sin + cos);
        float lx = radius * (-cos - sin);
        float lz = radius * (-sin + cos);

        // Corners rotated by rotRad: (+cos - (-sin)) etc via four quadrants
        float x0 = cx - cos * radius - (-sin) * radius;
        float z0 = cz - sin * radius - cos * radius;
        float x1 = cx - cos * radius + (-sin) * radius;
        float z1 = cz - sin * radius + cos * radius;
        float x2 = cx + cos * radius + (-sin) * radius;
        float z2 = cz + sin * radius + cos * radius;
        float x3 = cx + cos * radius - (-sin) * radius;
        float z3 = cz + sin * radius - cos * radius;
        // unused local vars rx/lx avoided cleanly: compute directly above
        if (premultiplyForAdditive) {
            emitPremulDoubleQuad(vc, pose, mat,
                    x0, cy, z0, x1, cy, z1, x2, cy, z2, x3, cy, z3,
                    r, g, b, alpha, 0f, 0f, 1f, 1f);
        } else {
            emitDoubleQuad(vc, pose, mat,
                    x0, cy, z0, x1, cy, z1, x2, cy, z2, x3, cy, z3,
                    r, g, b, alpha, 0f, 0f, 1f, 1f);
        }
    }

    private static void emitGroundCornerBrackets(
            VertexConsumer vc,
            PoseStack.Pose pose,
            Matrix4f mat,
            float cx,
            float cy,
            float cz,
            float halfSize,
            float rotRad,
            int r,
            int g,
            int b,
            int alpha
    ) {
        float len = halfSize * 0.42f;
        float thick = Math.max(0.05f, halfSize * 0.08f);
        float cos = (float) Math.cos(rotRad);
        float sin = (float) Math.sin(rotRad);
        for (int corner = 0; corner < 4; corner++) {
            float sx = (corner == 0 || corner == 3) ? -1.0f : 1.0f;
            float sz = (corner < 2) ? -1.0f : 1.0f;
            emitRotatedLocalRect(vc, pose, mat, cx, cy, cz, cos, sin,
                    sx * halfSize, sx * (halfSize - len * sx),
                    sz * halfSize, sz * (halfSize - thick * sz),
                    r, g, b, alpha);
            emitRotatedLocalRect(vc, pose, mat, cx, cy, cz, cos, sin,
                    sx * halfSize, sx * (halfSize - thick * sx),
                    sz * halfSize, sz * (halfSize - len * sz),
                    r, g, b, alpha);
        }
    }

    private static void emitRotatedLocalRect(
            VertexConsumer vc,
            PoseStack.Pose pose,
            Matrix4f mat,
            float cx, float cy, float cz,
            float cos, float sin,
            float lx0, float lx1, float lz0, float lz1,
            int r, int g, int b, int alpha
    ) {
        float x0 = cx + lx0 * cos - lz0 * sin;
        float z0 = cz + lx0 * sin + lz0 * cos;
        float x1 = cx + lx0 * cos - lz1 * sin;
        float z1 = cz + lx0 * sin + lz1 * cos;
        float x2 = cx + lx1 * cos - lz1 * sin;
        float z2 = cz + lx1 * sin + lz1 * cos;
        float x3 = cx + lx1 * cos - lz0 * sin;
        float z3 = cz + lx1 * sin + lz0 * cos;
        emitDoubleQuad(vc, pose, mat,
                x0, cy, z0, x1, cy, z1, x2, cy, z2, x3, cy, z3,
                r, g, b, alpha, 0f, 0f, 1f, 1f);
    }

    public static void emitDoubleQuad(
            VertexConsumer vc,
            PoseStack.Pose pose,
            Matrix4f mat,
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            float x2, float y2, float z2,
            float x3, float y3, float z3,
            int r, int g, int b, int a,
            float u0, float v0, float u1, float v1
    ) {
        if (a <= 0) {
            return;
        }
        int light = LightCoordsUtil.FULL_BRIGHT;
        vc.addVertex(mat, x0, y0, z0).setColor(r, g, b, a).setUv(u0, v0)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0f, 1f, 0f);
        vc.addVertex(mat, x1, y1, z1).setColor(r, g, b, a).setUv(u0, v1)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0f, 1f, 0f);
        vc.addVertex(mat, x2, y2, z2).setColor(r, g, b, a).setUv(u1, v1)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0f, 1f, 0f);
        vc.addVertex(mat, x3, y3, z3).setColor(r, g, b, a).setUv(u1, v0)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0f, 1f, 0f);

        vc.addVertex(mat, x3, y3, z3).setColor(r, g, b, a).setUv(u1, v0)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0f, -1f, 0f);
        vc.addVertex(mat, x2, y2, z2).setColor(r, g, b, a).setUv(u1, v1)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0f, -1f, 0f);
        vc.addVertex(mat, x1, y1, z1).setColor(r, g, b, a).setUv(u0, v1)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0f, -1f, 0f);
        vc.addVertex(mat, x0, y0, z0).setColor(r, g, b, a).setUv(u0, v0)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0f, -1f, 0f);
    }

    public static void emitPremulDoubleQuad(
            VertexConsumer vc,
            PoseStack.Pose pose,
            Matrix4f mat,
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            float x2, float y2, float z2,
            float x3, float y3, float z3,
            int r, int g, int b, int a,
            float u0, float v0, float u1, float v1
    ) {
        float scale = clampByte(a) / 255.0f;
        int pr = clampByte(r * scale);
        int pg = clampByte(g * scale);
        int pb = clampByte(b * scale);
        emitDoubleQuad(vc, pose, mat,
                x0, y0, z0, x1, y1, z1, x2, y2, z2, x3, y3, z3,
                pr, pg, pb, clampByte(a), u0, v0, u1, v1);
    }

    private static int clampByte(float v) {
        return Math.max(0, Math.min(255, Math.round(v)));
    }
}
