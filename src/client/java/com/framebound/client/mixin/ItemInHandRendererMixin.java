package com.framebound.client.mixin;

import com.framebound.client.HeldGearClient;

import com.framebound.client.PhotoEntryTransitionClient;
import com.framebound.client.CameraViewfinderClient;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import com.framebound.client.render.SceneBuffers;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Cancels first-person hand/item rendering at ItemInHandRenderer level so neither
 * vanilla nor Iris Shaders renders the player's arm/camera into panorama frames.
 */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
public abstract class ItemInHandRendererMixin {
    @Inject(method = "submitHandsWithItems", at = @At("HEAD"), cancellable = true)
    private void framebound$hideHandsDuringCapture(
            float partialTick,
            PoseStack poseStack,
            net.minecraft.client.renderer.SubmitNodeCollector nodes, net.minecraft.client.renderer.state.level.PlayerRenderState player, net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState hands,
            CallbackInfo ci
    ) {
        if (com.framebound.client.TravelClient.playing() || PhotoEntryTransitionClient.hideHands() || CameraViewfinderClient.isActive() || CameraViewfinderClient.isPanoramaCapturing()) {
            ci.cancel();
        } else if (HeldGearClient.draw(poseStack,new SceneBuffers(nodes),net.minecraft.util.LightCoordsUtil.FULL_BRIGHT)) {
            ci.cancel();
        }
    }
}
