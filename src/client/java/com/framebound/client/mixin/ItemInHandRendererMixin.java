package com.framebound.client.mixin;

import com.framebound.client.HeldGearClient;

import com.framebound.client.PhotoEntryTransitionClient;
import com.framebound.client.CameraViewfinderClient;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Cancels first-person hand/item rendering at ItemInHandRenderer level so neither
 * vanilla nor Iris Shaders renders the player's arm/camera into panorama frames.
 */
@Mixin(ItemInHandRenderer.class)
public abstract class ItemInHandRendererMixin {
    @Inject(method = "renderHandsWithItems", at = @At("HEAD"), cancellable = true)
    private void framebound$hideHandsDuringCapture(
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource.BufferSource bufferSource,
            LocalPlayer player,
            int light,
            CallbackInfo ci
    ) {
        if (PhotoEntryTransitionClient.hideHands() || CameraViewfinderClient.isActive() || CameraViewfinderClient.isPanoramaCapturing()) {
            ci.cancel();
        } else if (HeldGearClient.draw(poseStack,bufferSource,light)) {
            ci.cancel();
        }
    }
}
