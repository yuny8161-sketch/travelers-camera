package com.framebound.client.render;

import com.framebound.FrameboundMod;
import com.framebound.PhotoFrameSize;
import com.framebound.FrameStyle;
import com.framebound.PhotoMetadata;
import com.framebound.client.CameraViewfinderClient;
import com.framebound.client.ClientPanoramaManager;
import com.framebound.client.ClientPhotoTextureManager;
import com.framebound.client.FrameLivePlayerClientCache;
import com.framebound.client.FrameboundVfxClient;
import com.framebound.entity.PhotoFrameEntity;
import com.framebound.network.MemoryAtmospherePayload;
import com.framebound.world.PortalDepthMath;
import com.framebound.world.PortalProjectionMath;
import com.framebound.world.VisualSpectacleMath;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.util.LightCoordsUtil;
import com.framebound.client.render.SceneBuffers;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.List;
import java.util.UUID;

/**
 * Renders the wall-mounted wooden/brass photo frame in either classic flat painting mode
 * or shader-compatible 3D stereo panorama window + live player projection mode.
 */
public class PhotoFrameEntityRenderer extends EntityRenderer<PhotoFrameEntity, PhotoFrameEntityRenderer.State> {
    private static final Identifier FRAME_WOOD_TEX =
            Identifier.fromNamespaceAndPath(FrameboundMod.MOD_ID, "textures/entity/photo_frame_wood.png");
    private static final Identifier EMPTY_CANVAS_TEX =
            Identifier.fromNamespaceAndPath(FrameboundMod.MOD_ID, "textures/entity/photo_frame_canvas.png");

    private static final float DEPTH_HALF = 0.03125f;

    private static final float PHOTO_ASPECT = 16.0f / 9.0f;
    private static final int PANO_SUBDIVISIONS = 4;

    private final PortalPlayerProjector playerProjector;

    public PhotoFrameEntityRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.playerProjector = new PortalPlayerProjector(context);
    }

    public Identifier getTextureLocation(PhotoFrameEntity entity) {
        return FrameOrnaments.surface(entity.getFrameStyle(), FRAME_WOOD_TEX);
    }

    public static final class State extends net.minecraft.client.renderer.entity.state.EntityRenderState {
        PhotoFrameEntity source;
        float partial;
    }
    @Override public State createRenderState(){return new State();}
    @Override public void extractRenderState(PhotoFrameEntity source,State state,float partial){
        super.extractRenderState(source,state,partial);
        state.source=source;
        state.partial=partial;
    }
    @Override public void submit(State state, PoseStack stack,net.minecraft.client.renderer.SubmitNodeCollector nodes,
                                 net.minecraft.client.renderer.state.level.CameraRenderState camera){
        super.submit(state,stack,nodes,camera);
        render(state.source,state.source.getYRot(),state.partial,stack,new SceneBuffers(nodes),state.lightCoords);
    }
    private void render(
            PhotoFrameEntity entity,
            float entityYaw,
            float partialTick,
            PoseStack poseStack,
            SceneBuffers bufferSource,
            int packedLight
    ) {
        

        PhotoFrameSize size = entity.getFrameSize();
        float halfW = size.widthBlocks() * 0.5f;
        float halfH = size.heightBlocks() * 0.5f;
        FrameStyle style = entity.getFrameStyle();
        float border = style.border(size);
        float innerHalfW = Math.max(0.1f, halfW - border);
        float innerHalfH = Math.max(0.1f, halfH - border);

        poseStack.pushPose();
        poseStack.rotate(Axis.YP.rotationDegrees(-entity.getYRot()));

        PoseStack.Pose pose = poseStack.last();
        Matrix4f mat = pose.pose();

        // Outer & back wooden frame
        VertexConsumer wood = bufferSource.getBuffer(net.minecraft.client.renderer.rendertype.RenderTypes.entitySolid(getTextureLocation(entity)));
        int frameLight = packedLight;
        // Back face
        quad(wood, pose, mat, halfW, -halfH, -DEPTH_HALF, -halfW, -halfH, -DEPTH_HALF,
                -halfW, halfH, -DEPTH_HALF, halfW, halfH, -DEPTH_HALF,
                0f, 0f, 1f, 1f, 0f, 0f, -1f, frameLight);
        // Side edges
        quad(wood, pose, mat, -halfW, halfH, -DEPTH_HALF, halfW, halfH, -DEPTH_HALF,
                halfW, halfH, DEPTH_HALF, -halfW, halfH, DEPTH_HALF,
                0f, 0f, 1f, 0.25f, 0f, 1f, 0f, frameLight);
        quad(wood, pose, mat, -halfW, -halfH, DEPTH_HALF, halfW, -halfH, DEPTH_HALF,
                halfW, -halfH, -DEPTH_HALF, -halfW, -halfH, -DEPTH_HALF,
                0f, 0f, 1f, 0.25f, 0f, -1f, 0f, frameLight);
        quad(wood, pose, mat, -halfW, halfH, -DEPTH_HALF, -halfW, halfH, DEPTH_HALF,
                -halfW, -halfH, DEPTH_HALF, -halfW, -halfH, -DEPTH_HALF,
                0f, 0f, 0.25f, 1f, -1f, 0f, 0f, frameLight);
        quad(wood, pose, mat, halfW, halfH, DEPTH_HALF, halfW, halfH, -DEPTH_HALF,
                halfW, -halfH, -DEPTH_HALF, halfW, -halfH, DEPTH_HALF,
                0f, 0f, 0.25f, 1f, 1f, 0f, 0f, frameLight);

        // Front frame bezel strips (top, bottom, left, right)
        float zFront = DEPTH_HALF;
        quad(wood, pose, mat, -halfW, halfH, zFront, -halfW, innerHalfH, zFront,
                halfW, innerHalfH, zFront, halfW, halfH, zFront,
                0f, 0f, 1f, 0.25f, 0f, 0f, 1f, frameLight);
        quad(wood, pose, mat, -halfW, -innerHalfH, zFront, -halfW, -halfH, zFront,
                halfW, -halfH, zFront, halfW, -innerHalfH, zFront,
                0f, 0.75f, 1f, 1f, 0f, 0f, 1f, frameLight);
        quad(wood, pose, mat, -halfW, innerHalfH, zFront, -halfW, -innerHalfH, zFront,
                -innerHalfW, -innerHalfH, zFront, -innerHalfW, innerHalfH, zFront,
                0f, 0.25f, 0.25f, 0.75f, 0f, 0f, 1f, frameLight);
        quad(wood, pose, mat, innerHalfW, innerHalfH, zFront, innerHalfW, -innerHalfH, zFront,
                halfW, -innerHalfH, zFront, halfW, innerHalfH, zFront,
                0.75f, 0.25f, 1f, 0.75f, 0f, 0f, 1f, frameLight);

        if (style != FrameStyle.WOOD) {
            new FrameOrnaments(bufferSource, pose, frameLight, halfW, halfH, border, zFront, entity, partialTick)
                    .draw(style, entity.isTrackPlayers(), FrameLivePlayerClientCache.isTrackingActive(entity.getId()));
        }

        // Inner canvas or captured photo
        PhotoMetadata photo = entity.getPhotoMetadata();
        Identifier photoTex = photo != null ? ClientPhotoTextureManager.getOrRequest(photo.photoId()) : null;
        float zCanvas = DEPTH_HALF - 0.004f;

        if (photo != null && (photoTex != null || entity.isPortalView())) {
            int blockL = Math.max(LightCoordsUtil.block(packedLight), 11);
            int skyL = LightCoordsUtil.sky(packedLight);
            int galleryLight = LightCoordsUtil.pack(blockL, skyL);

            if (entity.isPortalView()) {
                Vec3 camPos = Minecraft.getInstance().gameRenderer.mainCamera() != null
                        ? Minecraft.getInstance().gameRenderer.mainCamera().position()
                        : Minecraft.getInstance().gameRenderer.mainCamera().position();
                Vec3 entityPos = entity.position();
                Vector3f eyeLocal = new Vector3f(
                        (float) (camPos.x - entityPos.x),
                        (float) (camPos.y - entityPos.y),
                        (float) (camPos.z - entityPos.z)
                );
                Axis.YP.rotationDegrees(entity.getYRot()).transform(eyeLocal);

                if (eyeLocal.z > zCanvas + 0.03f) {

                    UUID activePano = FrameLivePlayerClientCache.getActivePanoramaId(entity.getId());
                    UUID panoId = (activePano != null && !MemoryAtmospherePayload.EMPTY_UUID.equals(activePano))
                            ? activePano : photo.photoId();
                    Identifier atlasTex = ClientPanoramaManager.getAtlasOrRequest(panoId);
                    if (atlasTex == null && !panoId.equals(photo.photoId())) {
                        atlasTex = ClientPanoramaManager.getAtlasOrRequest(photo.photoId());
                        if (atlasTex != null) {
                            panoId = photo.photoId();
                        }
                    }
                    int faceCount = ClientPanoramaManager.getFaceCount(panoId);
                    List<FrameLivePlayerClientCache.InterpolatedPlayer> players =
                            FrameLivePlayerClientCache.getInterpolatedPlayers(entity.getId());

                    PortalProjectionMath.GimbalPose gimbal = PortalProjectionMath.GimbalPose.NEUTRAL;
                    if (entity.isTrackPlayers()) {
                        PortalProjectionMath.GimbalPose target = PortalProjectionMath.GimbalPose.NEUTRAL;
                        if (!players.isEmpty()) {
                            FrameLivePlayerClientCache.InterpolatedPlayer lead = players.get(0);
                            target = PortalProjectionMath.computeGimbalTarget(
                                    lead.relRight(), lead.relUp(), lead.relForward(),
                                    faceCount >= PortalDepthMath.FACE_COUNT
                            );
                        }
                        gimbal = FrameLivePlayerClientCache.stepGimbal(entity.getId(), target);
                    }

                    float panoDepth = PortalProjectionMath.windowDepth(innerHalfW, innerHalfH, gimbal);
                    if (atlasTex != null) {
                        renderStereoPanorama(
                                bufferSource.getBuffer(net.minecraft.client.renderer.rendertype.RenderTypes.entitySolid(atlasTex)),
                                pose, mat, eyeLocal, panoDepth, faceCount,
                                gimbal, innerHalfW, innerHalfH, zCanvas, galleryLight
                        );
                    } else if (photoTex != null) {
                        renderParallaxFallback(
                                bufferSource.getBuffer(net.minecraft.client.renderer.rendertype.RenderTypes.entitySolid(photoTex)),
                                pose, mat, eyeLocal, innerHalfW, innerHalfH, zCanvas, galleryLight
                        );
                    }
                    playerProjector.renderPlayers(
                            entity.getId(),
                            ClientPanoramaManager.getDepth(panoId),
                            eyeLocal,
                            panoDepth,
                            gimbal.yawDeg(),
                            gimbal.pitchDeg(),
                            gimbal.zoom(),
                            innerHalfW,
                            innerHalfH,
                            zCanvas + 0.002f,
                            pose,
                            mat,
                            bufferSource,
                            galleryLight
                    );
                } else if (photoTex != null) {
                    renderFlatPhoto(bufferSource, pose, mat, photoTex, innerHalfW, innerHalfH, zCanvas, galleryLight);
                }
                if (style == FrameStyle.WOOD && !CameraViewfinderClient.isPanoramaCapturing()) renderPortalCornerTicks(
                        bufferSource, pose, mat, halfW, halfH, zFront + 0.001f, galleryLight,
                        entity.isBridgePortal(), entity.isTrackPlayers(),
                        FrameLivePlayerClientCache.isTrackingActive(entity.getId())
                );
            } else if (photoTex != null) {
                renderFlatPhoto(bufferSource, pose, mat, photoTex, innerHalfW, innerHalfH, zCanvas, galleryLight);
            }

            if (!CameraViewfinderClient.isPanoramaCapturing() && !entity.isBridgePortal()) {
                renderFrameGlowHalo(entity, bufferSource, pose, mat, halfW, halfH, innerHalfW, innerHalfH, zFront);
                renderCanvasRipple(entity, partialTick, bufferSource, pose, mat, innerHalfW, innerHalfH, zCanvas);
            }
        } else {
            VertexConsumer empty = bufferSource.getBuffer(net.minecraft.client.renderer.rendertype.RenderTypes.entitySolid(EMPTY_CANVAS_TEX));
            quad(empty, pose, mat,
                    -innerHalfW, innerHalfH, zCanvas,
                    -innerHalfW, -innerHalfH, zCanvas,
                    innerHalfW, -innerHalfH, zCanvas,
                    innerHalfW, innerHalfH, zCanvas,
                    0f, 0f, 1f, 1f, 0f, 0f, 1f, frameLight);
        }

        poseStack.popPose();
    }

    private static void renderFlatPhoto(
            SceneBuffers bufferSource,
            PoseStack.Pose pose,
            Matrix4f mat,
            Identifier photoTex,
            float innerHalfW,
            float innerHalfH,
            float zCanvas,
            int galleryLight
    ) {
        float targetAspect = innerHalfW / innerHalfH;
        float u0 = 0.0f;
        float u1 = 1.0f;
        float v0 = 0.0f;
        float v1 = 1.0f;
        if (targetAspect > PHOTO_ASPECT) {
            float scale = PHOTO_ASPECT / targetAspect;
            v0 = 0.5f - scale * 0.5f;
            v1 = 0.5f + scale * 0.5f;
        } else if (targetAspect < PHOTO_ASPECT) {
            float scale = targetAspect / PHOTO_ASPECT;
            u0 = 0.5f - scale * 0.5f;
            u1 = 0.5f + scale * 0.5f;
        }

        VertexConsumer canvas = bufferSource.getBuffer(net.minecraft.client.renderer.rendertype.RenderTypes.entitySolid(photoTex));
        quad(canvas, pose, mat,
                -innerHalfW, innerHalfH, zCanvas,
                -innerHalfW, -innerHalfH, zCanvas,
                innerHalfW, -innerHalfH, zCanvas,
                innerHalfW, innerHalfH, zCanvas,
                u0, v0, u1, v1, 0f, 0f, 1f, galleryLight);
    }

    private static void renderParallaxFallback(
            VertexConsumer canvas,
            PoseStack.Pose pose,
            Matrix4f mat,
            Vector3f eyeLocal,
            float innerHalfW,
            float innerHalfH,
            float zCanvas,
            int galleryLight
    ) {
        float targetAspect = innerHalfW / innerHalfH;
        float uSpan = targetAspect < PHOTO_ASPECT ? targetAspect / PHOTO_ASPECT : 1.0f;
        float vSpan = targetAspect > PHOTO_ASPECT ? PHOTO_ASPECT / targetAspect : 1.0f;
        float shiftX = Mth.clamp(-eyeLocal.x / Math.max(0.5f, eyeLocal.z) * 0.08f, -0.06f, 0.06f);
        float shiftY = Mth.clamp(eyeLocal.y / Math.max(0.5f, eyeLocal.z) * 0.08f, -0.06f, 0.06f);
        float margin = 0.07f;
        float u0 = Mth.clamp(0.5f - uSpan * (0.5f - margin) + shiftX, 0.0f, 1.0f);
        float u1 = Mth.clamp(0.5f + uSpan * (0.5f - margin) + shiftX, 0.0f, 1.0f);
        float v0 = Mth.clamp(0.5f - vSpan * (0.5f - margin) + shiftY, 0.0f, 1.0f);
        float v1 = Mth.clamp(0.5f + vSpan * (0.5f - margin) + shiftY, 0.0f, 1.0f);
        quad(canvas, pose, mat,
                -innerHalfW, innerHalfH, zCanvas,
                -innerHalfW, -innerHalfH, zCanvas,
                innerHalfW, -innerHalfH, zCanvas,
                innerHalfW, innerHalfH, zCanvas,
                u0, v0, u1, v1, 0f, 0f, 1f, galleryLight);
    }

    private static void renderStereoPanorama(
            VertexConsumer atlasConsumer,
            PoseStack.Pose pose,
            Matrix4f mat,
            Vector3f eyeLocal,
            float boxDepth,
            int faceCount,
            PortalProjectionMath.GimbalPose gimbal,
            float innerHalfW,
            float innerHalfH,
            float zCanvas,
            int galleryLight
    ) {
        float d = boxDepth * Math.max(1.0f, gimbal.zoom());
        float zDeep = -d;
        float zNear = +d;

        // FRONT (z = -d)
        renderSubdividedFace(atlasConsumer, pose, mat, eyeLocal, faceCount, gimbal,
                innerHalfW, innerHalfH, zCanvas, galleryLight,
                PortalDepthMath.FACE_FRONT,
                -d, +d, zDeep, 0.0f, 0.0f,
                -d, -d, zDeep, 0.0f, 1.0f,
                +d, -d, zDeep, 1.0f, 1.0f,
                +d, +d, zDeep, 1.0f, 0.0f);

        // LEFT (x = -d, z from +d back to -d)
        renderSubdividedFace(atlasConsumer, pose, mat, eyeLocal, faceCount, gimbal,
                innerHalfW, innerHalfH, zCanvas, galleryLight,
                PortalDepthMath.FACE_LEFT,
                -d, +d, zNear, 0.0f, 0.0f,
                -d, -d, zNear, 0.0f, 1.0f,
                -d, -d, zDeep, 1.0f, 1.0f,
                -d, +d, zDeep, 1.0f, 0.0f);

        // RIGHT (x = +d, z from -d forward to +d)
        renderSubdividedFace(atlasConsumer, pose, mat, eyeLocal, faceCount, gimbal,
                innerHalfW, innerHalfH, zCanvas, galleryLight,
                PortalDepthMath.FACE_RIGHT,
                +d, +d, zDeep, 0.0f, 0.0f,
                +d, -d, zDeep, 0.0f, 1.0f,
                +d, -d, zNear, 1.0f, 1.0f,
                +d, +d, zNear, 1.0f, 0.0f);

        // UP (y = +d, z from +d back to -d)
        renderSubdividedFace(atlasConsumer, pose, mat, eyeLocal, faceCount, gimbal,
                innerHalfW, innerHalfH, zCanvas, galleryLight,
                PortalDepthMath.FACE_UP,
                -d, +d, zNear, 0.0f, 0.0f,
                -d, +d, zDeep, 0.0f, 1.0f,
                +d, +d, zDeep, 1.0f, 1.0f,
                +d, +d, zNear, 1.0f, 0.0f);

        // DOWN (y = -d, z from -d forward to +d)
        renderSubdividedFace(atlasConsumer, pose, mat, eyeLocal, faceCount, gimbal,
                innerHalfW, innerHalfH, zCanvas, galleryLight,
                PortalDepthMath.FACE_DOWN,
                -d, -d, zDeep, 0.0f, 0.0f,
                -d, -d, zNear, 0.0f, 1.0f,
                +d, -d, zNear, 1.0f, 1.0f,
                +d, -d, zDeep, 1.0f, 0.0f);

        // BACK (z = +d, x from +d to -d so seam matches RIGHT u=1 and LEFT u=0)
        if (faceCount >= PortalDepthMath.FACE_COUNT) {
            renderSubdividedFace(atlasConsumer, pose, mat, eyeLocal, faceCount, gimbal,
                    innerHalfW, innerHalfH, zCanvas, galleryLight,
                    PortalDepthMath.FACE_BACK,
                    +d, +d, zNear, 0.0f, 0.0f,
                    +d, -d, zNear, 0.0f, 1.0f,
                    -d, -d, zNear, 1.0f, 1.0f,
                    -d, +d, zNear, 1.0f, 0.0f);
        }
    }

    private static void renderSubdividedFace(
            VertexConsumer vc,
            PoseStack.Pose pose,
            Matrix4f mat,
            Vector3f eyeLocal,
            int faceCount,
            PortalProjectionMath.GimbalPose gimbal,
            float innerHalfW,
            float innerHalfH,
            float zCanvas,
            int light,
            int faceIndex,
            float x00, float y00, float z00, float u00, float v00,
            float x01, float y01, float z01, float u01, float v01,
            float x11, float y11, float z11, float u11, float v11,
            float x10, float y10, float z10, float u10, float v10
    ) {
        int steps = PANO_SUBDIVISIONS;
        boolean hasRot = Math.abs(gimbal.yawDeg()) > 0.01f || Math.abs(gimbal.pitchDeg()) > 0.01f;
        for (int iy = 0; iy < steps; iy++) {
            float ty0 = (float) iy / steps;
            float ty1 = (float) (iy + 1) / steps;
            for (int ix = 0; ix < steps; ix++) {
                float tx0 = (float) ix / steps;
                float tx1 = (float) (ix + 1) / steps;

                PortalProjectionMath.VertexUV a = bilerpAtlas(faceIndex, faceCount, gimbal, hasRot, zCanvas, tx0, ty0,
                        x00, y00, z00, u00, v00, x01, y01, z01, u01, v01,
                        x11, y11, z11, u11, v11, x10, y10, z10, u10, v10);
                PortalProjectionMath.VertexUV b = bilerpAtlas(faceIndex, faceCount, gimbal, hasRot, zCanvas, tx0, ty1,
                        x00, y00, z00, u00, v00, x01, y01, z01, u01, v01,
                        x11, y11, z11, u11, v11, x10, y10, z10, u10, v10);
                PortalProjectionMath.VertexUV c = bilerpAtlas(faceIndex, faceCount, gimbal, hasRot, zCanvas, tx1, ty1,
                        x00, y00, z00, u00, v00, x01, y01, z01, u01, v01,
                        x11, y11, z11, u11, v11, x10, y10, z10, u10, v10);
                PortalProjectionMath.VertexUV d = bilerpAtlas(faceIndex, faceCount, gimbal, hasRot, zCanvas, tx1, ty0,
                        x00, y00, z00, u00, v00, x01, y01, z01, u01, v01,
                        x11, y11, z11, u11, v11, x10, y10, z10, u10, v10);

                List<PortalProjectionMath.VertexUV> clipped = PortalProjectionMath.clipPolygonBehindWindow(
                        List.of(a, b, c, d),
                        eyeLocal.x, eyeLocal.y, eyeLocal.z,
                        innerHalfW, innerHalfH, zCanvas
                );
                if (clipped.size() >= 3) {
                    emitClippedPolygon(vc, pose, mat, clipped, light);
                }
            }
        }
    }

    private static PortalProjectionMath.VertexUV bilerpAtlas(
            int faceIndex, int faceCount, PortalProjectionMath.GimbalPose gimbal, boolean hasRot, float zCanvas,
            float tx, float ty,
            float x00, float y00, float z00, float u00, float v00,
            float x01, float y01, float z01, float u01, float v01,
            float x11, float y11, float z11, float u11, float v11,
            float x10, float y10, float z10, float u10, float v10
    ) {
        float w00 = (1.0f - tx) * (1.0f - ty);
        float w01 = (1.0f - tx) * ty;
        float w11 = tx * ty;
        float w10 = tx * (1.0f - ty);

        float x = x00 * w00 + x01 * w01 + x11 * w11 + x10 * w10;
        float y = y00 * w00 + y01 * w01 + y11 * w11 + y10 * w10;
        float z = z00 * w00 + z01 * w01 + z11 * w11 + z10 * w10;
        if (hasRot) {
            PortalProjectionMath.Vec3f r = PortalProjectionMath.rotateGimbal(
                    x, y, z, gimbal.yawDeg(), gimbal.pitchDeg());
            x = r.x();
            y = r.y();
            z = r.z();
        }
        z += zCanvas;

        float u = u00 * w00 + u01 * w01 + u11 * w11 + u10 * w10;
        float v = v00 * w00 + v01 * w01 + v11 * w11 + v10 * w10;

        float padU = 0.002f + u * 0.996f;
        float padV = 0.002f + v * 0.996f;
        float atlasU = (faceIndex + padU) / (float) Math.max(1, faceCount);
        return new PortalProjectionMath.VertexUV(x, y, z, atlasU, padV);
    }

    private static void emitClippedPolygon(
            VertexConsumer vc,
            PoseStack.Pose pose,
            Matrix4f mat,
            List<PortalProjectionMath.VertexUV> verts,
            int light
    ) {
        int n = verts.size();
        PortalProjectionMath.VertexUV v0 = verts.get(0);
        for (int i = 1; i < n - 1; i += 2) {
            PortalProjectionMath.VertexUV v1 = verts.get(i);
            PortalProjectionMath.VertexUV v2 = verts.get(i + 1);
            PortalProjectionMath.VertexUV v3 = (i + 2 < n) ? verts.get(i + 2) : v2;

            vc.addVertex(mat, v0.x(), v0.y(), v0.z()).setColor(255, 255, 255, 255).setUv(v0.u(), v0.v())
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0f, 0f, 1f);
            vc.addVertex(mat, v1.x(), v1.y(), v1.z()).setColor(255, 255, 255, 255).setUv(v1.u(), v1.v())
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0f, 0f, 1f);
            vc.addVertex(mat, v2.x(), v2.y(), v2.z()).setColor(255, 255, 255, 255).setUv(v2.u(), v2.v())
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0f, 0f, 1f);
            vc.addVertex(mat, v3.x(), v3.y(), v3.z()).setColor(255, 255, 255, 255).setUv(v3.u(), v3.v())
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0f, 0f, 1f);
        }
    }

    private static void renderPortalCornerTicks(
            SceneBuffers bufferSource,
            PoseStack.Pose pose,
            Matrix4f mat,
            float halfW,
            float halfH,
            float zTick,
            int light,
            boolean isBridgePortal,
            boolean isTrackingMode,
            boolean trackingActive
    ) {
        VertexConsumer vc = bufferSource.getBuffer(net.minecraft.client.renderer.rendertype.RenderTypes.entitySolid(EMPTY_CANVAS_TEX));
        float t = 0.045f;
        float len = 0.14f;
        int r = isBridgePortal ? 168 : (isTrackingMode ? 88 : 224);
        int g = isBridgePortal ? 228 : (isTrackingMode ? 226 : 185);
        int b = isBridgePortal ? 255 : (isTrackingMode ? 235 : 102);
        coloredQuad(vc, pose, mat,
                -halfW, halfH, zTick, -halfW, halfH - t, zTick,
                -halfW + len, halfH - t, zTick, -halfW + len, halfH, zTick,
                r, g, b, 255, light);
        coloredQuad(vc, pose, mat,
                halfW - len, halfH, zTick, halfW - len, halfH - t, zTick,
                halfW, halfH - t, zTick, halfW, halfH, zTick,
                r, g, b, 255, light);
        if (isBridgePortal || isTrackingMode) {
            coloredQuad(vc, pose, mat,
                    -halfW, -halfH + t, zTick, -halfW, -halfH, zTick,
                    -halfW + len, -halfH, zTick, -halfW + len, -halfH + t, zTick,
                    r, g, b, 255, light);
            coloredQuad(vc, pose, mat,
                    halfW - len, -halfH + t, zTick, halfW - len, -halfH, zTick,
                    halfW, -halfH, zTick, halfW, -halfH + t, zTick,
                    r, g, b, 255, light);
        }
        if (isTrackingMode) {
            // Subtle recording/tracking LED dot on top bezel right
            long ms = System.currentTimeMillis();
            boolean pulse = !trackingActive || ((ms / 500L) % 2L == 0L);
            int dr = trackingActive ? (pulse ? 72 : 40) : 230;
            int dg = trackingActive ? (pulse ? 245 : 175) : 140;
            int db = trackingActive ? 130 : 80;
            float dx = halfW - 0.19f;
            float dy = halfH - 0.01f;
            coloredQuad(vc, pose, mat,
                    dx - 0.03f, dy, zTick + 0.001f,
                    dx - 0.03f, dy - 0.035f, zTick + 0.001f,
                    dx, dy - 0.035f, zTick + 0.001f,
                    dx, dy, zTick + 0.001f,
                    dr, dg, db, 255, LightCoordsUtil.FULL_BRIGHT);
        }
    }

    private static void coloredQuad(
            VertexConsumer vc,
            PoseStack.Pose pose,
            Matrix4f mat,
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            float x2, float y2, float z2,
            float x3, float y3, float z3,
            int r, int g, int b, int a,
            int light
    ) {
        vc.addVertex(mat, x0, y0, z0).setColor(r, g, b, a).setUv(0f, 0f)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0f, 0f, 1f);
        vc.addVertex(mat, x1, y1, z1).setColor(r, g, b, a).setUv(0f, 0.1f)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0f, 0f, 1f);
        vc.addVertex(mat, x2, y2, z2).setColor(r, g, b, a).setUv(0.1f, 0.1f)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0f, 0f, 1f);
        vc.addVertex(mat, x3, y3, z3).setColor(r, g, b, a).setUv(0.1f, 0f)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0f, 0f, 1f);
    }

    private static void quad(
            VertexConsumer vc,
            PoseStack.Pose pose,
            Matrix4f mat,
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            float x2, float y2, float z2,
            float x3, float y3, float z3,
            float u0, float v0, float u1, float v1,
            float nx, float ny, float nz,
            int light
    ) {
        vc.addVertex(mat, x0, y0, z0).setColor(255, 255, 255, 255).setUv(u0, v0)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
        vc.addVertex(mat, x1, y1, z1).setColor(255, 255, 255, 255).setUv(u0, v1)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
        vc.addVertex(mat, x2, y2, z2).setColor(255, 255, 255, 255).setUv(u1, v1)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
        vc.addVertex(mat, x3, y3, z3).setColor(255, 255, 255, 255).setUv(u1, v0)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
    }

    private void renderFrameGlowHalo(
            PhotoFrameEntity entity,
            SceneBuffers bufferSource,
            PoseStack.Pose pose,
            Matrix4f mat,
            float halfW,
            float halfH,
            float innerHalfW,
            float innerHalfH,
            float zFront
    ) {
        double distSq = this.entityRenderDispatcher.distanceToSqr(entity);
        float baseGlow = VisualSpectacleMath.frameProximityGlow(distSq, entity.isPortalView(), entity.isTrackPlayers());
        if (baseGlow <= 0.01f) {
            return;
        }
        float timeSec = ((entity.level() != null ? entity.level().getGameTime() : 0L) % 24000L) * 0.05f;
        float breathe = 0.84f + 0.16f * (float) Math.sin(timeSec * 1.9 + entity.getId() * 0.7);
        float strength = baseGlow * breathe;

        int r;
        int g;
        int b;
        if (entity.getFrameStyle() != FrameStyle.WOOD) {
            int rgb = entity.getFrameStyle().accent;
            r = rgb >> 16;
            g = (rgb >> 8) & 255;
            b = rgb & 255;
        } else if (entity.isTrackPlayers()) {
            r = 88;
            g = 232;
            b = 216;
        } else if (entity.isPortalView()) {
            r = 128;
            g = 220;
            b = 255;
        } else {
            r = 242;
            g = 198;
            b = 108;
        }

        VertexConsumer addStrip = bufferSource.getBuffer(net.minecraft.client.renderer.rendertype.RenderTypes.eyes(FrameboundWorldVfxRenderer.VFX_ADDITIVE_STRIP));
        float pad = entity.isPortalView() ? 0.14f : 0.09f;
        float zHalo = zFront + 0.002f;
        int alpha = Math.min(220, (int) (strength * (entity.isPortalView() ? 165.0f : 115.0f)));

        // Top, bottom, left, right subtle outer halo strips
        FrameboundWorldVfxRenderer.emitPremulDoubleQuad(addStrip, pose, mat,
                -halfW, halfH + pad, zHalo, -halfW, halfH - 0.02f, zHalo,
                halfW, halfH - 0.02f, zHalo, halfW, halfH + pad, zHalo,
                r, g, b, alpha, 0f, 0f, 1f, 0.5f);
        FrameboundWorldVfxRenderer.emitPremulDoubleQuad(addStrip, pose, mat,
                -halfW, -halfH + 0.02f, zHalo, -halfW, -halfH - pad, zHalo,
                halfW, -halfH - pad, zHalo, halfW, -halfH + 0.02f, zHalo,
                r, g, b, alpha, 0f, 0.5f, 1f, 1f);
        FrameboundWorldVfxRenderer.emitPremulDoubleQuad(addStrip, pose, mat,
                -halfW - pad, halfH, zHalo, -halfW - pad, -halfH, zHalo,
                -halfW + 0.02f, -halfH, zHalo, -halfW + 0.02f, halfH, zHalo,
                r, g, b, alpha, 0f, 0.25f, 0.5f, 0.75f);
        FrameboundWorldVfxRenderer.emitPremulDoubleQuad(addStrip, pose, mat,
                halfW - 0.02f, halfH, zHalo, halfW - 0.02f, -halfH, zHalo,
                halfW + pad, -halfH, zHalo, halfW + pad, halfH, zHalo,
                r, g, b, alpha, 0.5f, 0.25f, 1f, 0.75f);
    }

    private void renderCanvasRipple(
            PhotoFrameEntity entity,
            float partialTick,
            SceneBuffers bufferSource,
            PoseStack.Pose pose,
            Matrix4f mat,
            float innerHalfW,
            float innerHalfH,
            float zCanvas
    ) {
        float progress = FrameboundVfxClient.getFrameRippleProgress(entity.getId(), partialTick);
        if (progress < 0.0f) {
            return;
        }
        int rgb = FrameboundVfxClient.getFrameRippleAccent(entity.getId());
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;

        VertexConsumer addStrip = bufferSource.getBuffer(net.minecraft.client.renderer.rendertype.RenderTypes.eyes(FrameboundWorldVfxRenderer.VFX_ADDITIVE_STRIP));
        VertexConsumer addRing = bufferSource.getBuffer(net.minecraft.client.renderer.rendertype.RenderTypes.eyes(FrameboundWorldVfxRenderer.VFX_ADDITIVE_RING));

        // Soft liquid-gold sheen across painting face
        float sheenAlpha01 = progress < 0.18f
                ? (progress / 0.18f)
                : Math.max(0.0f, 1.0f - (progress - 0.18f) / 0.82f);
        int sheenAlpha = Math.min(170, (int) (sheenAlpha01 * sheenAlpha01 * 145.0f));
        float zRip = zCanvas + 0.008f;
        FrameboundWorldVfxRenderer.emitPremulDoubleQuad(addStrip, pose, mat,
                -innerHalfW, innerHalfH, zRip,
                -innerHalfW, -innerHalfH, zRip,
                innerHalfW, -innerHalfH, zRip,
                innerHalfW, innerHalfH, zRip,
                r, g, b, sheenAlpha, 0f, 0f, 1f, 1f);

        // Staggered expanding circular water-ripple waves clamped cleanly inside bezel
        float maxRadius = Math.min(innerHalfW, innerHalfH) * 0.96f;
        for (int i = 0; i < 3; i++) {
            float localP = (progress - i * 0.16f) / 0.68f;
            if (localP <= 0.0f || localP >= 1.0f) {
                continue;
            }
            float easeR = 1.0f - (float) Math.pow(1.0f - localP, 2.0);
            float rad = Mth.lerp(easeR, maxRadius * 0.15f, maxRadius);
            float ringAlpha01 = localP < 0.2f ? (localP / 0.2f) : (1.0f - (localP - 0.2f) / 0.8f);
            int ringAlpha = Math.min(240, (int) (ringAlpha01 * 230.0f));
            float zr = zRip + 0.002f * (i + 1);
            FrameboundWorldVfxRenderer.emitPremulDoubleQuad(addRing, pose, mat,
                    -rad, rad, zr, -rad, -rad, zr, rad, -rad, zr, rad, rad, zr,
                    r, g, b, ringAlpha, 0f, 0f, 1f, 1f);
        }
    }
}
