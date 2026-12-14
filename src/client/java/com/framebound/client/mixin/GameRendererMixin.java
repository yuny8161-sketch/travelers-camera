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

@Mixin(Camera.class)
public abstract class GameRendererMixin {
    @Inject(method = "calculateFov", at = @At("RETURN"), cancellable = true)
    private void framebound$applyCameraZoom(float partialTick, CallbackInfoReturnable<Float> cir) {
        if (CameraViewfinderClient.isPanoramaCapturing()) {
            cir.setReturnValue((float)CameraViewfinderClient.getPanoramaVerticalFov());
        } else if (CameraViewfinderClient.isActive()) {
            cir.setReturnValue(cir.getReturnValue() / CameraViewfinderClient.getZoom());
        } else {
            float transitionMult = PhotoEntryTransitionClient.active() ? PhotoEntryTransitionClient.fov() : FrameboundVfxClient.getTransitionFovMultiplier(partialTick);
            if (Math.abs(transitionMult - 1.0f) > 0.0005f) {
                cir.setReturnValue(cir.getReturnValue() * transitionMult);
            }
        }
    }

}
