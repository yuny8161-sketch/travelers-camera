package com.framebound.client.mixin;

import com.framebound.client.PhotoEntryTransitionClient;
import com.framebound.client.CameraViewfinderClient;
import com.framebound.client.FrameboundVfxClient;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    @Inject(method = "getFov", at = @At("RETURN"), cancellable = true)
    private void framebound$applyCameraZoom(Camera camera, float partialTick, boolean useFOVSetting, CallbackInfoReturnable<Double> cir) {
        if (CameraViewfinderClient.isPanoramaCapturing()) {
            cir.setReturnValue(CameraViewfinderClient.getPanoramaVerticalFov());
        } else if (CameraViewfinderClient.isActive()) {
            cir.setReturnValue(cir.getReturnValue() / CameraViewfinderClient.getZoom());
        } else {
            float transitionMult = PhotoEntryTransitionClient.active() ? PhotoEntryTransitionClient.fov() : FrameboundVfxClient.getTransitionFovMultiplier(partialTick);
            if (Math.abs(transitionMult - 1.0f) > 0.0005f) {
                cir.setReturnValue(cir.getReturnValue() * transitionMult);
            }
        }
    }

    @Inject(method = "renderItemInHand", at = @At("HEAD"), cancellable = true)
    private void framebound$hideHandInViewfinder(Camera camera, float partialTick, Matrix4f projectionMatrix, CallbackInfo ci) {
        if (PhotoEntryTransitionClient.hideHands() || com.framebound.client.TravelClient.playing() || CameraViewfinderClient.isActive() || CameraViewfinderClient.isPanoramaCapturing()) {
            ci.cancel();
        }
    }
}
