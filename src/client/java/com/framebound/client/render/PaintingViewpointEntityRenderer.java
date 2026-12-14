package com.framebound.client.render;

import com.framebound.FrameboundMod;
import com.framebound.ModItems;
import com.framebound.client.CameraViewfinderClient;
import com.framebound.client.FrameLivePlayerClientCache;
import com.framebound.entity.PaintingViewpointEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.util.LightCoordsUtil;
import com.framebound.client.render.SceneBuffers;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.List;
import java.util.UUID;

/**
 * Renders the in-painting external window / camera viewpoint in 100% Iris+Sodium shader-safe
 * vanilla render layers, and projects outside wall observers back into the Origin Window.
 */
public class PaintingViewpointEntityRenderer extends EntityRenderer<PaintingViewpointEntity, PaintingViewpointEntityRenderer.State> {
    private static final Identifier CANVAS_TEX =
            Identifier.fromNamespaceAndPath(FrameboundMod.MOD_ID, "textures/entity/photo_frame_canvas.png");

    private final PortalPlayerProjector playerProjector;

    public PaintingViewpointEntityRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.playerProjector = new PortalPlayerProjector(context);
    }

    public Identifier getTextureLocation(PaintingViewpointEntity entity) {
        return CANVAS_TEX;
    }

    public static final class State extends net.minecraft.client.renderer.entity.state.EntityRenderState {
        PaintingViewpointEntity source;
        float partial;
    }
    @Override public State createRenderState(){return new State();}
    @Override public void extractRenderState(PaintingViewpointEntity source,State state,float partial){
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
            PaintingViewpointEntity entity,
            float entityYaw,
            float partialTick,
            PoseStack poseStack,
            SceneBuffers bufferSource,
            int packedLight
    ) {
        if (CameraViewfinderClient.isPanoramaCapturing()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        int displayMode = entity.getDisplayMode();
        boolean holdingCamera = mc.player != null
                && (mc.player.getMainHandItem().is(ModItems.CAMERA) || mc.player.getOffhandItem().is(ModItems.CAMERA));
        if (displayMode == PaintingViewpointEntity.DISPLAY_HIDDEN && !holdingCamera) {
            return;
        }

        boolean origin = entity.isOriginWindow();
        float halfW = origin ? 1.15f : 0.55f;
        float halfH = origin ? 0.72f : 0.40f;
        float border = origin ? 0.055f : 0.045f;
        boolean activeCam = entity.isActiveCamera();
        int observerCount = entity.getObserverCount();

        int r;
        int g;
        int b;
        if (activeCam) {
            r = 88;
            g = 235;
            b = 178;
        } else if (observerCount > 0 && origin) {
            r = 110;
            g = 225;
            b = 255;
        } else if (origin) {
            r = 224;
            g = 185;
            b = 102;
        } else {
            r = 128;
            g = 205;
            b = 245;
        }

        poseStack.pushPose();
        poseStack.rotate(Axis.YP.rotationDegrees(-entity.getYRot()));
        PoseStack.Pose pose = poseStack.last();
        Matrix4f mat = pose.pose();
        int fullLight = LightCoordsUtil.FULL_BRIGHT;

        if (displayMode == PaintingViewpointEntity.DISPLAY_HIDDEN) {
            // Ghostly camera indicator only visible while holding Brass Camera
            renderCornerBrackets(bufferSource, pose, mat, halfW, halfH, border, 0.22f, r, g, b, 90, fullLight);
            poseStack.popPose();
            return;
        }

        if (displayMode == PaintingViewpointEntity.DISPLAY_FULL) {
            // Double-sided glowing bezel strips + translucent portal pane + forward FOV guide rails
            VertexConsumer solid = bufferSource.getBuffer(net.minecraft.client.renderer.rendertype.RenderTypes.entitySolid(CANVAS_TEX));
            renderDoubleSidedBezel(solid, pose, mat, halfW, halfH, border, r, g, b, fullLight);

            VertexConsumer glass = bufferSource.getBuffer(net.minecraft.client.renderer.rendertype.RenderTypes.entityTranslucent(CANVAS_TEX));
            int glassAlpha = origin ? (observerCount > 0 ? 64 : 42) : 52;
            doubleSidedQuad(glass, pose, mat,
                    -halfW + border, halfH - border, 0.0f,
                    -halfW + border, -halfH + border, 0.0f,
                    halfW - border, -halfH + border, 0.0f,
                    halfW - border, halfH - border, 0.0f,
                    r, g, b, glassAlpha, fullLight);

            renderFrustumGuideRails(glass, pose, mat, halfW, halfH, origin ? 0.65f : 0.45f, r, g, b, 115, fullLight);

            // Project outside wall observers back into the Origin Window so inside & outside friends see each other
            if (origin) {
                UUID vpId = entity.getViewpointUuid();
                List<FrameLivePlayerClientCache.InterpolatedPlayer> observers =
                        FrameLivePlayerClientCache.getInterpolatedObservers(vpId);
                if (!observers.isEmpty()) {
                    Vec3 camPos = Minecraft.getInstance().gameRenderer.mainCamera() != null
                            ? Minecraft.getInstance().gameRenderer.mainCamera().position()
                            : mc.gameRenderer.mainCamera().position();
                    Vec3 entityPos = entity.position();
                    Vector3f eyeLocal = new Vector3f(
                            (float) (camPos.x - entityPos.x),
                            (float) (camPos.y - entityPos.y),
                            (float) (camPos.z - entityPos.z)
                    );
                    Axis.YP.rotationDegrees(entity.getYRot()).transform(eyeLocal);
                    if (eyeLocal.z > 0.05f) {
                        playerProjector.renderPlayerList(
                                observers,
                                null,
                                eyeLocal,
                                2.4f,
                                0.0f,
                                0.0f,
                                1.0f,
                                halfW - border,
                                halfH - border,
                                0.005f,
                                pose,
                                mat,
                                bufferSource,
                                fullLight
                        );
                    }
                }
            }
        } else {
            // Minimal mode: crisp corner brackets only
            renderCornerBrackets(bufferSource, pose, mat, halfW, halfH, border, 0.28f, r, g, b, 220, fullLight);
        }

        poseStack.popPose();

        double distSq = this.entityRenderDispatcher.distanceToSqr(entity);
        if (distSq <= 144.0) {
            renderFloatingLabel(entity, poseStack, bufferSource, halfH, activeCam, observerCount, fullLight);
        }
    }

    private void renderFloatingLabel(
            PaintingViewpointEntity entity,
            PoseStack poseStack,
            SceneBuffers bufferSource,
            float halfH,
            boolean activeCam,
            int observerCount,
            int light
    ) {
        MutableComponent text = entity.isOriginWindow()
                ? Component.translatable("label.framebound.origin_window").withStyle(ChatFormatting.GOLD)
                : Component.translatable("label.framebound.camera_node", entity.getLabel()).withStyle(ChatFormatting.AQUA);
        if (activeCam) {
            text = text.append(Component.literal(" "))
                    .append(Component.translatable("label.framebound.camera_tracking").withStyle(ChatFormatting.GREEN));
        }
        if (entity.isOriginWindow() && observerCount > 0) {
            text = text.append(Component.literal(" "))
                    .append(Component.translatable("label.framebound.window_watched", observerCount)
                            .withStyle(ChatFormatting.AQUA));
        }

        poseStack.pushPose();
        poseStack.translate(0.0f, halfH + 0.28f, 0.0f);
        poseStack.rotate(Minecraft.getInstance().gameRenderer.mainCamera().rotation());
        poseStack.scale(0.020f, -0.020f, 0.020f);
        Matrix4f mat = poseStack.last().pose();
        Font font = this.getFont();
        float x = -font.width(text) * 0.5f;
        int bgColor = (int) (Minecraft.getInstance().options.getBackgroundOpacity(0.28f) * 255.0f) << 24;
        bufferSource.collector().submitText(poseStack,x,0,text.getVisualOrderText(),false,Font.DisplayMode.NORMAL,light,0xFFFFFFFF,bgColor,0);
        poseStack.popPose();
    }

    private static void renderDoubleSidedBezel(
            VertexConsumer vc, PoseStack.Pose pose, Matrix4f mat,
            float halfW, float halfH, float border,
            int r, int g, int b, int light
    ) {
        float innerW = halfW - border;
        float innerH = halfH - border;
        doubleSidedQuad(vc, pose, mat,
                -halfW, halfH, 0f, -halfW, innerH, 0f, halfW, innerH, 0f, halfW, halfH, 0f,
                r, g, b, 255, light);
        doubleSidedQuad(vc, pose, mat,
                -halfW, -innerH, 0f, -halfW, -halfH, 0f, halfW, -halfH, 0f, halfW, -innerH, 0f,
                r, g, b, 255, light);
        doubleSidedQuad(vc, pose, mat,
                -halfW, innerH, 0f, -halfW, -innerH, 0f, -innerW, -innerH, 0f, -innerW, innerH, 0f,
                r, g, b, 255, light);
        doubleSidedQuad(vc, pose, mat,
                innerW, innerH, 0f, innerW, -innerH, 0f, halfW, -innerH, 0f, halfW, innerH, 0f,
                r, g, b, 255, light);
    }

    private static void renderCornerBrackets(
            SceneBuffers bufferSource, PoseStack.Pose pose, Matrix4f mat,
            float halfW, float halfH, float t, float len,
            int r, int g, int b, int alpha, int light
    ) {
        VertexConsumer vc = bufferSource.getBuffer(net.minecraft.client.renderer.rendertype.RenderTypes.entityTranslucent(CANVAS_TEX));
        // Top-left
        doubleSidedQuad(vc, pose, mat, -halfW, halfH, 0f, -halfW, halfH - t, 0f,
                -halfW + len, halfH - t, 0f, -halfW + len, halfH, 0f, r, g, b, alpha, light);
        doubleSidedQuad(vc, pose, mat, -halfW, halfH, 0f, -halfW, halfH - len, 0f,
                -halfW + t, halfH - len, 0f, -halfW + t, halfH, 0f, r, g, b, alpha, light);
        // Top-right
        doubleSidedQuad(vc, pose, mat, halfW - len, halfH, 0f, halfW - len, halfH - t, 0f,
                halfW, halfH - t, 0f, halfW, halfH, 0f, r, g, b, alpha, light);
        doubleSidedQuad(vc, pose, mat, halfW - t, halfH, 0f, halfW - t, halfH - len, 0f,
                halfW, halfH - len, 0f, halfW, halfH, 0f, r, g, b, alpha, light);
        // Bottom-left
        doubleSidedQuad(vc, pose, mat, -halfW, -halfH + t, 0f, -halfW, -halfH, 0f,
                -halfW + len, -halfH, 0f, -halfW + len, -halfH + t, 0f, r, g, b, alpha, light);
        doubleSidedQuad(vc, pose, mat, -halfW, -halfH + len, 0f, -halfW, -halfH, 0f,
                -halfW + t, -halfH, 0f, -halfW + t, -halfH + len, 0f, r, g, b, alpha, light);
        // Bottom-right
        doubleSidedQuad(vc, pose, mat, halfW - len, -halfH + t, 0f, halfW - len, -halfH, 0f,
                halfW, -halfH, 0f, halfW, -halfH + t, 0f, r, g, b, alpha, light);
        doubleSidedQuad(vc, pose, mat, halfW - t, -halfH + len, 0f, halfW - t, -halfH, 0f,
                halfW, -halfH, 0f, halfW, -halfH + len, 0f, r, g, b, alpha, light);
    }

    private static void renderFrustumGuideRails(
            VertexConsumer vc, PoseStack.Pose pose, Matrix4f mat,
            float halfW, float halfH, float reachZ,
            int r, int g, int b, int alpha, int light
    ) {
        float w = 0.022f;
        float flareW = halfW + 0.12f;
        float flareH = halfH + 0.08f;
        // 4 subtle thin slanted corner beams extending along +Z (direction the camera looks into the scenery)
        doubleSidedQuad(vc, pose, mat,
                -halfW, halfH, 0f, -halfW, halfH - w, 0f,
                -flareW, flareH - w, reachZ, -flareW, flareH, reachZ, r, g, b, alpha, light);
        doubleSidedQuad(vc, pose, mat,
                halfW, halfH, 0f, halfW, halfH - w, 0f,
                flareW, flareH - w, reachZ, flareW, flareH, reachZ, r, g, b, alpha, light);
        doubleSidedQuad(vc, pose, mat,
                -halfW, -halfH + w, 0f, -halfW, -halfH, 0f,
                -flareW, -flareH, reachZ, -flareW, -flareH + w, reachZ, r, g, b, alpha, light);
        doubleSidedQuad(vc, pose, mat,
                halfW, -halfH + w, 0f, halfW, -halfH, 0f,
                flareW, -flareH, reachZ, flareW, -flareH + w, reachZ, r, g, b, alpha, light);
    }

    private static void doubleSidedQuad(
            VertexConsumer vc, PoseStack.Pose pose, Matrix4f mat,
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            float x2, float y2, float z2,
            float x3, float y3, float z3,
            int r, int g, int b, int a, int light
    ) {
        vc.addVertex(mat, x0, y0, z0).setColor(r, g, b, a).setUv(0f, 0f)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0f, 0f, 1f);
        vc.addVertex(mat, x1, y1, z1).setColor(r, g, b, a).setUv(0f, 1f)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0f, 0f, 1f);
        vc.addVertex(mat, x2, y2, z2).setColor(r, g, b, a).setUv(1f, 1f)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0f, 0f, 1f);
        vc.addVertex(mat, x3, y3, z3).setColor(r, g, b, a).setUv(1f, 0f)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0f, 0f, 1f);

        vc.addVertex(mat, x3, y3, z3).setColor(r, g, b, a).setUv(1f, 0f)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0f, 0f, -1f);
        vc.addVertex(mat, x2, y2, z2).setColor(r, g, b, a).setUv(1f, 1f)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0f, 0f, -1f);
        vc.addVertex(mat, x1, y1, z1).setColor(r, g, b, a).setUv(0f, 1f)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0f, 0f, -1f);
        vc.addVertex(mat, x0, y0, z0).setColor(r, g, b, a).setUv(0f, 0f)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0f, 0f, -1f);
    }
}
