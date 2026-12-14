package com.framebound.client.mixin;

import com.framebound.client.CameraViewfinderClient;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
abstract class FinalWorldCaptureMixin {
    // LevelRenderer has resolved Iris composites. The hand pass has not cleared world depth yet.
    @Inject(method = "render3dHud", at = @At("HEAD"))
    private void framebound$captureWorld(CallbackInfo ci) {
        CameraViewfinderClient.onWorldRenderEnd();
    }
}
