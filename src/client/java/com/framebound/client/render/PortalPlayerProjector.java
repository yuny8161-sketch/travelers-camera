package com.framebound.client.render;

import com.framebound.client.FrameLivePlayerClientCache;
import com.framebound.network.ModPayloads;
import com.framebound.world.PortalDepthMath;
import com.framebound.world.PortalProjectionMath;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.AbstractClientPlayer;
import com.framebound.client.render.SceneBuffers;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Projects live 3D skinned players standing inside a painting through the wall frame's
 * perspective window (or outside observers back through the in-painting Origin Window),
 * occluded by the captured terrain depth map, transformed by optional gimbal pan/tilt/zoom,
 * and clipped cleanly to the wooden frame opening. Fully compatible with Iris/Sodium shaders.
 */
public final class PortalPlayerProjector {
    private final PlayerModel normalModel;
    private final PlayerModel slimModel;

    public PortalPlayerProjector(EntityRendererProvider.Context context) {
        this.normalModel = new PlayerModel(context.bakeLayer(ModelLayers.PLAYER), false);
        this.slimModel = new PlayerModel(context.bakeLayer(ModelLayers.PLAYER_SLIM), true);
    }

    public void renderPlayers(
            int frameEntityId,
            byte[] depthBytes,
            Vector3f eyeLocal,
            float panoDepth,
            float gimbalYaw,
            float gimbalPitch,
            float gimbalZoom,
            float innerHalfW,
            float innerHalfH,
            float zPlayerPlane,
            PoseStack.Pose framePose,
            Matrix4f frameMat,
            SceneBuffers bufferSource,
            int galleryLight
    ) {
        List<FrameLivePlayerClientCache.InterpolatedPlayer> players =
                FrameLivePlayerClientCache.getInterpolatedPlayers(frameEntityId);
        renderPlayerList(
                players, depthBytes, eyeLocal, panoDepth,
                gimbalYaw, gimbalPitch, gimbalZoom,
                innerHalfW, innerHalfH, zPlayerPlane,
                framePose, frameMat, bufferSource, galleryLight
        );
    }

    public void renderPlayerList(
            List<FrameLivePlayerClientCache.InterpolatedPlayer> players,
            byte[] depthBytes,
            Vector3f eyeLocal,
            float panoDepth,
            float gimbalYaw,
            float gimbalPitch,
            float gimbalZoom,
            float innerHalfW,
            float innerHalfH,
            float zPlayerPlane,
            PoseStack.Pose framePose,
            Matrix4f frameMat,
            SceneBuffers bufferSource,
            int galleryLight
    ) {
        if (players == null || players.isEmpty()) {
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        ClientPacketListener connection = mc.getConnection();
        QuadCollector collector = new QuadCollector();
        PoseStack virtualStack = new PoseStack();
        boolean hasGimbalRot = Math.abs(gimbalYaw) > 0.01f || Math.abs(gimbalPitch) > 0.01f;
        float effectivePanoDepth = panoDepth * Math.max(1.0f, gimbalZoom);

        for (FrameLivePlayerClientCache.InterpolatedPlayer p : players) {
            float rawDist = (float) Math.sqrt(
                    p.relRight() * p.relRight()
                            + p.relUp() * p.relUp()
                            + p.relForward() * p.relForward()
            );
            if (rawDist > 96.0f) {
                continue;
            }

            PortalProjectionMath.Vec3f rotCenter = hasGimbalRot
                    ? PortalProjectionMath.rotateGimbal(
                            p.relRight(), p.relUp() - 0.80f, -p.relForward(), gimbalYaw, gimbalPitch)
                    : new PortalProjectionMath.Vec3f(p.relRight(), p.relUp() - 0.80f, -p.relForward());
            float fwdRot = -rotCenter.z();
            if (fwdRot <= 0.35f || fwdRot > 96.0f) {
                continue;
            }

            PlayerSkin skin = resolveSkin(connection, p.playerId());
            PlayerModel model =
                    skin.model() == net.minecraft.world.entity.player.PlayerModelType.SLIM ? slimModel : normalModel;

            posePlayerModel(model, p);
            collector.clear();

            virtualStack.pushPose();
            // Collect player quads in true viewpoint-local meters (-Z forward, +X right, +Y up relative to eye)
            virtualStack.translate(p.relRight(), p.relUp() - 1.62f, -p.relForward());
            virtualStack.rotate(Axis.YP.rotationDegrees(-p.relBodyYaw()));
            virtualStack.scale(-0.9375f, -0.9375f, 0.9375f);
            virtualStack.translate(0.0f, -1.501f, 0.0f);

            model.renderToBuffer(virtualStack, collector, galleryLight, OverlayTexture.NO_OVERLAY, 0xFFFFFFFF);
            collector.finish();
            virtualStack.popPose();

            List<CollectedQuad> quads = collector.quads;
            if (quads.isEmpty()) {
                continue;
            }

            float zVirtual = PortalProjectionMath.computeRayMatchedPlayerDepth(fwdRot, eyeLocal.z - zPlayerPlane, effectivePanoDepth);
            float zShift = (zPlayerPlane - zVirtual) - rotCenter.z();

            List<ProjectedPoly> projectedPolys = new ArrayList<>(quads.size());
            for (CollectedQuad q : quads) {
                // Depth occlusion test against captured terrain depth map in true camera-origin space
                if (depthBytes != null && depthBytes.length >= PortalDepthMath.DEPTH_HEADER_BYTES + 32) {
                    float cx = 0.25f * (q.v0.x() + q.v1.x() + q.v2.x() + q.v3.x());
                    float cy = 0.25f * (q.v0.y() + q.v1.y() + q.v2.y() + q.v3.y());
                    float cz = 0.25f * (q.v0.z() + q.v1.z() + q.v2.z() + q.v3.z());
                    float terrainDist = PortalDepthMath.sampleDepth(depthBytes, cx, cy, cz);
                    float distOrigin = (float) Math.sqrt(cx * cx + cy * cy + cz * cz);
                    if (distOrigin > terrainDist + 0.65f) {
                        continue;
                    }
                }

                PortalProjectionMath.VertexUV rv0 = transformVertex(q.v0, gimbalYaw, gimbalPitch, hasGimbalRot, zShift);
                PortalProjectionMath.VertexUV rv1 = transformVertex(q.v1, gimbalYaw, gimbalPitch, hasGimbalRot, zShift);
                PortalProjectionMath.VertexUV rv2 = transformVertex(q.v2, gimbalYaw, gimbalPitch, hasGimbalRot, zShift);
                PortalProjectionMath.VertexUV rv3 = transformVertex(q.v3, gimbalYaw, gimbalPitch, hasGimbalRot, zShift);

                float cx = 0.25f * (rv0.x() + rv1.x() + rv2.x() + rv3.x());
                float cy = 0.25f * (rv0.y() + rv1.y() + rv2.y() + rv3.y());
                float cz = 0.25f * (rv0.z() + rv1.z() + rv2.z() + rv3.z());
                float vx = eyeLocal.x - cx;
                float vy = eyeLocal.y - cy;
                float vz = eyeLocal.z - cz;
                float distSq = vx * vx + vy * vy + vz * vz;

                List<PortalProjectionMath.VertexUV> poly = List.of(rv0, rv1, rv2, rv3);
                List<PortalProjectionMath.VertexUV> clipped = PortalProjectionMath.clipPolygonBehindWindow(
                        poly, eyeLocal.x, eyeLocal.y, eyeLocal.z,
                        innerHalfW, innerHalfH, zPlayerPlane
                );
                if (clipped.size() >= 3) {
                    projectedPolys.add(new ProjectedPoly(distSq, q.color, clipped));
                }
            }

            if (projectedPolys.isEmpty()) {
                continue;
            }
            projectedPolys.sort(Comparator.comparingDouble(ProjectedPoly::distSq).reversed());
            VertexConsumer vc = bufferSource.getBuffer(net.minecraft.client.renderer.rendertype.RenderTypes.entityCutout(skin.body().texturePath()));
            for (ProjectedPoly poly : projectedPolys) {
                emitPolygonAsQuads(vc, framePose, frameMat, poly.verts, poly.color, galleryLight);
            }
        }
    }

    private static PortalProjectionMath.VertexUV transformVertex(
            PortalProjectionMath.VertexUV v,
            float gimbalYaw,
            float gimbalPitch,
            boolean hasGimbalRot,
            float zShift
    ) {
        if (!hasGimbalRot) {
            return new PortalProjectionMath.VertexUV(v.x(), v.y(), v.z() + zShift, v.u(), v.v());
        }
        PortalProjectionMath.Vec3f r = PortalProjectionMath.rotateGimbal(v.x(), v.y(), v.z(), gimbalYaw, gimbalPitch);
        return new PortalProjectionMath.VertexUV(r.x(), r.y(), r.z() + zShift, v.u(), v.v());
    }

    private static PlayerSkin resolveSkin(ClientPacketListener connection, java.util.UUID playerId) {
        if (connection != null) {
            PlayerInfo info = connection.getPlayerInfo(playerId);
            if (info != null) {
                return info.getSkin();
            }
        }
        return DefaultPlayerSkin.get(playerId);
    }

    private static void posePlayerModel(
            PlayerModel model,
            FrameLivePlayerClientCache.InterpolatedPlayer p
    ) {
        resetPart(model.head);
        resetPart(model.hat);
        resetPart(model.body);
        resetPart(model.jacket);
        resetPart(model.rightArm);
        resetPart(model.rightSleeve);
        resetPart(model.leftArm);
        resetPart(model.leftSleeve);
        resetPart(model.rightLeg);
        resetPart(model.rightPants);
        resetPart(model.leftLeg);
        resetPart(model.leftPants);

        float headYawDiff = Mth.wrapDegrees(p.relHeadYaw() - p.relBodyYaw());
        model.head.yRot = headYawDiff * Mth.DEG_TO_RAD;
        model.head.xRot = p.headPitch() * Mth.DEG_TO_RAD;

        float walkPos = p.walkPos();
        float walkSpeed = Math.min(1.0f, p.walkSpeed());
        float swingA = Mth.cos(walkPos * 0.6662f) * walkSpeed;
        float swingB = Mth.cos(walkPos * 0.6662f + (float) Math.PI) * walkSpeed;

        model.rightArm.xRot = swingB * 1.0f;
        model.leftArm.xRot = swingA * 1.0f;
        model.rightLeg.xRot = swingA * 1.4f;
        model.leftLeg.xRot = swingB * 1.4f;

        boolean crouching = (p.flags() & ModPayloads.LivePlayerState.FLAG_CROUCHING) != 0;
        
        if (crouching) {
            model.body.xRot = 0.5f;
            model.rightArm.xRot += 0.4f;
            model.leftArm.xRot += 0.4f;
            model.rightLeg.z = 4.0f;
            model.leftLeg.z = 4.0f;
            model.rightLeg.y = 12.2f;
            model.leftLeg.y = 12.2f;
            model.head.y = 4.2f;
            model.body.y = 3.2f;
            model.leftArm.y = 5.2f;
            model.rightArm.y = 5.2f;
        }

        model.hat.loadPose(model.head.storePose());
        model.jacket.loadPose(model.body.storePose());
        model.leftSleeve.loadPose(model.leftArm.storePose());
        model.rightSleeve.loadPose(model.rightArm.storePose());
        model.leftPants.loadPose(model.leftLeg.storePose());
        model.rightPants.loadPose(model.rightLeg.storePose());
    }

    private static void resetPart(ModelPart part) {
        if (part != null) {
            part.resetPose();
        }
    }

    private static void emitPolygonAsQuads(
            VertexConsumer vc,
            PoseStack.Pose pose,
            Matrix4f mat,
            List<PortalProjectionMath.VertexUV> verts,
            int argb,
            int light
    ) {
        int n = verts.size();
        if (n < 3) {
            return;
        }
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;

        PortalProjectionMath.VertexUV v0 = verts.get(0);
        for (int i = 1; i < n - 1; i += 2) {
            PortalProjectionMath.VertexUV v1 = verts.get(i);
            PortalProjectionMath.VertexUV v2 = verts.get(i + 1);
            PortalProjectionMath.VertexUV v3 = (i + 2 < n) ? verts.get(i + 2) : v2;

            putVertex(vc, pose, mat, v0, r, g, b, a, light);
            putVertex(vc, pose, mat, v1, r, g, b, a, light);
            putVertex(vc, pose, mat, v2, r, g, b, a, light);
            putVertex(vc, pose, mat, v3, r, g, b, a, light);
        }
    }

    private static void putVertex(
            VertexConsumer vc,
            PoseStack.Pose pose,
            Matrix4f mat,
            PortalProjectionMath.VertexUV v,
            int r, int g, int b, int a,
            int light
    ) {
        vc.addVertex(mat, v.x(), v.y(), v.z())
                .setColor(r, g, b, a)
                .setUv(v.u(), v.v())
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light)
                .setNormal(pose, 0.0f, 0.0f, 1.0f);
    }

    private record CollectedQuad(
            PortalProjectionMath.VertexUV v0,
            PortalProjectionMath.VertexUV v1,
            PortalProjectionMath.VertexUV v2,
            PortalProjectionMath.VertexUV v3,
            int color
    ) {
    }

    private record ProjectedPoly(
            float distSq,
            int color,
            List<PortalProjectionMath.VertexUV> verts
    ) {
    }

    private static final class QuadCollector implements VertexConsumer {
        public VertexConsumer setLineWidth(float w){return this;}
        public VertexConsumer setUv3(float u,float v){return this;}
        final List<CollectedQuad> quads = new ArrayList<>(128);
        private final PortalProjectionMath.VertexUV[] buf = new PortalProjectionMath.VertexUV[4];
        private int count = 0;

        private float curX, curY, curZ;
        private float curU, curV;
        private int curColor = 0xFFFFFFFF;
        private boolean hasVertex = false;

        void clear() {
            quads.clear();
            count = 0;
            hasVertex = false;
        }

        void finish() {
            flushPendingVertex();
        }

        private void flushPendingVertex() {
            if (!hasVertex) {
                return;
            }
            hasVertex = false;
            buf[count++] = new PortalProjectionMath.VertexUV(curX, curY, curZ, curU, curV);
            if (count == 4) {
                quads.add(new CollectedQuad(buf[0], buf[1], buf[2], buf[3], curColor));
                count = 0;
            }
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            flushPendingVertex();
            curX = x;
            curY = y;
            curZ = z;
            curU = 0.0f;
            curV = 0.0f;
            curColor = 0xFFFFFFFF;
            hasVertex = true;
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            curColor = ((a & 0xFF) << 24) | ((r & 0xFF) << 16) | ((g & 0xFF) << 8) | (b & 0xFF);
            return this;
        }

        @Override
        public VertexConsumer setColor(int color) {
            curColor = color;
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            curU = u;
            curV = v;
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setNormal(float nx, float ny, float nz) {
            return this;
        }

        @Override
        public void addVertex(
                float x, float y, float z,
                int color, float u, float v,
                int overlay, int light,
                float nx, float ny, float nz
        ) {
            hasVertex = false;
            curColor = color;
            buf[count++] = new PortalProjectionMath.VertexUV(x, y, z, u, v);
            if (count == 4) {
                quads.add(new CollectedQuad(buf[0], buf[1], buf[2], buf[3], curColor));
                count = 0;
            }
        }
    }
}
