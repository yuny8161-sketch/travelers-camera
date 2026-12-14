package com.framebound.client;

import com.framebound.ClientBridge;
import com.mojang.blaze3d.systems.RenderSystem;
import com.framebound.client.gui.TravelSettingsScreen;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import com.framebound.ModBlockEntities;
import com.framebound.ModEntities;
import com.framebound.ModItems;
import com.framebound.client.gui.AlbumScreen;
import com.framebound.client.gui.CameraSettingsScreen;
import com.framebound.client.gui.SinglePhotoScreen;
import com.framebound.client.render.AlbumStandBlockEntityRenderer;
import com.framebound.client.render.PhotoGlowLayer;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityFeatureRendererRegistrationCallback;
import com.framebound.client.render.FrameboundWorldVfxRenderer;
import com.framebound.client.render.PaintingViewpointEntityRenderer;
import com.framebound.client.render.PhotoFrameEntityRenderer;
import com.framebound.entity.PhotoFrameEntity;
import com.framebound.network.MemoryAtmospherePayload;
import com.framebound.network.ModPayloads;
import com.framebound.network.ReturnStatusPayload;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.BlockEntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

public class FrameboundClientMod implements ClientModInitializer {
    private static final KeyMapping TRAVEL_KEY = KeyBindingHelper.registerKeyBinding(new KeyMapping(
            "key.framebound.travel", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_K, "key.categories.framebound"));
    public static final KeyMapping CAMERA_SETTINGS_KEY = KeyBindingHelper.registerKeyBinding(
            new KeyMapping(
                    "key.framebound.camera_settings",
                    InputConstants.Type.KEYSYM,
                    GLFW.GLFW_KEY_C,
                    "key.categories.framebound"
            )
    );

    public static final KeyMapping TOGGLE_PORTAL_KEY = KeyBindingHelper.registerKeyBinding(
            new KeyMapping(
                    "key.framebound.toggle_portal_view",
                    InputConstants.Type.KEYSYM,
                    GLFW.GLFW_KEY_V,
                    "key.categories.framebound"
            )
    );

    @Override
    public void onInitializeClient() {
        SelfieClient.register();
        PortraitClient.register();
        HeldGearClient.register();
        ClientBridge.setHandler(new ClientBridge.Handler() {
            @Override public void wall(com.framebound.entity.PhotoFrameEntity frame) {
                PhotoEntryTransitionClient.beginFromWallFrame(frame,false);
            }
            @Override public void raise(InteractionHand hand, com.framebound.PhotoMetadata photo) {
                PhotoEntryTransitionClient.raise(hand,photo);
            }
            @Override public void lower() { PhotoEntryTransitionClient.lower(); }
            @Override public void home() { PhotoEntryTransitionClient.home(); }

            @Override
            public void openAlbum(InteractionHand hand) {
                HeldGearClient.begin(hand,false);
            }

            @Override
            public void openSinglePhoto(InteractionHand hand) {
                Minecraft.getInstance().setScreen(new SinglePhotoScreen(hand));
            }

            @Override
            public void openStandAlbum(BlockPos pos) {
                Minecraft.getInstance().setScreen(new AlbumScreen(pos));
            }

            @Override
            public void onCameraRightClick(InteractionHand hand) {
                HeldGearClient.begin(hand,true);
            }
        });

        LivingEntityFeatureRendererRegistrationCallback.EVENT.register((type, renderer, helper, context) ->
                helper.register(new PhotoGlowLayer<>(renderer)));
        ClientPlayNetworking.registerGlobalReceiver(ModPayloads.PhotoSubjectsPayload.TYPE, (payload, context) ->
                context.client().execute(() -> PhotoAfterglow.confirm(payload)));
        EntityRendererRegistry.register(ModEntities.SCENE_PROP, com.framebound.client.render.ScenePropRenderer::new);
        EntityRendererRegistry.register(ModEntities.PHOTO_FRAME, PhotoFrameEntityRenderer::new);
        EntityRendererRegistry.register(ModEntities.PAINTING_VIEWPOINT, PaintingViewpointEntityRenderer::new);
        BlockEntityRendererRegistry.register(ModBlockEntities.ALBUM_STAND, AlbumStandBlockEntityRenderer::new);

        ClientPlayNetworking.registerGlobalReceiver(ModPayloads.PhotoPart.TYPE, (part, context) ->
                context.client().execute(() -> ClientPhotoTextureManager.receivePart(part)));
        ClientPlayNetworking.registerGlobalReceiver(ModPayloads.PhotoImageDataPayload.TYPE, (payload, context) ->
                context.client().execute(() -> ClientPhotoTextureManager.onReceiveImage(payload.photoId(), payload.pngBytes()))
        );

        ClientPlayNetworking.registerGlobalReceiver(MemoryAtmospherePayload.TYPE, (payload, context) ->
                context.client().execute(() -> MemoryAtmosphereClient.onAtmosphereSync(payload))
        );

        ClientPlayNetworking.registerGlobalReceiver(ReturnStatusPayload.TYPE, (payload, context) ->
                context.client().execute(() -> MemoryAtmosphereClient.onReturnStatusSync(payload))
        );

        ClientPlayNetworking.registerGlobalReceiver(ModPayloads.PanoramaDataPayload.TYPE, (payload, context) ->
                context.client().execute(() -> ClientPanoramaManager.onReceivePanorama(
                        payload.photoId(), payload.panoPngBytes(), payload.depthBytes()))
        );

        ClientPlayNetworking.registerGlobalReceiver(ModPayloads.FrameLivePlayersPayload.TYPE, (payload, context) ->
                context.client().execute(() -> FrameLivePlayerClientCache.onUpdate(payload))
        );

        ClientPlayNetworking.registerGlobalReceiver(ModPayloads.StartViewpointCapturePayload.TYPE, (payload, context) ->
                context.client().execute(() -> CameraViewfinderClient.startPanoramaRecapture(
                        payload.panoramaId(),
                        payload.captureYaw(),
                        new Vec3(payload.eyeX(), payload.eyeY(), payload.eyeZ())
                ))
        );

        ClientPlayNetworking.registerGlobalReceiver(ModPayloads.ViewpointObserversPayload.TYPE, (payload, context) ->
                context.client().execute(() -> FrameLivePlayerClientCache.onObserversUpdate(payload))
        );

        ClientPlayNetworking.registerGlobalReceiver(ModPayloads.VisualEffectPayload.TYPE, (payload, context) ->
                context.client().execute(() -> FrameboundVfxClient.onVisualEffect(payload))
        );

        ScreenEvents.AFTER_INIT.register((client,screen,w,h) -> {
            if (screen instanceof ReceivingLevelScreen) {
                ScreenEvents.afterRender(screen).register((s,g,x,y,dt) -> { TravelClient.loading(g); PhotoEntryTransitionClient.render(g); });
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            HeldGearClient.tick(client);
            TravelClient.update(client);
            PhotoEntryTransitionClient.tick(client);
            while (TRAVEL_KEY.consumeClick()) {
                if (client.player != null && client.screen == null && !CameraViewfinderClient.isActive()
                        && !CameraViewfinderClient.isPanoramaCapturing()) client.setScreen(new TravelSettingsScreen());
            }
            CameraViewfinderClient.tick(client);
            SelfieClient.tick(client);
            PortraitClient.tick();
            PhotoAfterglow.tick(client);
            MemoryAtmosphereClient.tick();
            while (CAMERA_SETTINGS_KEY.consumeClick()) {
                if (client.player != null && client.screen == null) {
                    InteractionHand cameraHand = null;
                    if (client.player.getMainHandItem().is(ModItems.CAMERA)) {
                        cameraHand = InteractionHand.MAIN_HAND;
                    } else if (client.player.getOffhandItem().is(ModItems.CAMERA)) {
                        cameraHand = InteractionHand.OFF_HAND;
                    }
                    if (cameraHand != null) {
                        CameraViewfinderClient.deactivate();
                        client.setScreen(new CameraSettingsScreen(cameraHand));
                    }
                }
            }
            while (TOGGLE_PORTAL_KEY.consumeClick()) {
                if (client.player != null && client.screen == null) {
                    if (client.crosshairPickEntity instanceof PhotoFrameEntity target
                            && !target.isBridgePortal() && client.player.isShiftKeyDown()) {
                        ClientPlayNetworking.send(new ModPayloads.CycleFrameStylePayload(target.getId()));
                    } else if (client.crosshairPickEntity instanceof PhotoFrameEntity frame
                            && frame.getPhotoMetadata() != null) {
                        ClientPlayNetworking.send(new ModPayloads.ToggleFramePortalPayload(frame.getId()));
                    } else if (MemoryAtmosphereClient.isInMemoryWorld(client.level)
                            && MemoryAtmosphereClient.getActivePhotoId() != null) {
                        ModPayloads.ViewpointAction action = client.player.isShiftKeyDown()
                                ? ModPayloads.ViewpointAction.ADD_CAMERA
                                : ModPayloads.ViewpointAction.MOVE_ORIGIN;
                        ClientPlayNetworking.send(new ModPayloads.ManageViewpointPayload(
                                action,
                                MemoryAtmospherePayload.EMPTY_UUID,
                                client.player.getX(),
                                client.player.getY(),
                                client.player.getZ(),
                                client.player.getYRot()
                        ));
                    }
                }
            }
        });

        WorldRenderEvents.BLOCK_OUTLINE.register(AlbumStandBlockEntityRenderer::outline);
        WorldRenderEvents.AFTER_ENTITIES.register(FrameboundWorldVfxRenderer::render);
        WorldRenderEvents.END.register(context -> CameraViewfinderClient.onWorldRenderEnd());

        // Fabric can disconnect on Netty IO. Texture deletion needs the active GL context.
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) ->
                client.execute(FrameboundClientMod::clearSession));
    }

    private static void clearSession() {
        RenderSystem.assertOnRenderThread();
        CameraViewfinderClient.deactivate();
        HeldGearClient.reset();
        TravelClient.disconnect();
        PhotoEntryTransitionClient.disconnect();
        CameraViewfinderClient.cancelPanoramaCapture();
        MemoryAtmosphereClient.reset();
        FrameboundVfxClient.reset();
        PortraitClient.disconnect();
        com.framebound.client.render.ScenePropRenderer.clear();
        ClientPhotoTextureManager.clearAll();
        ClientPanoramaManager.clearAll();
        FrameLivePlayerClientCache.clearAll();
    }
}

