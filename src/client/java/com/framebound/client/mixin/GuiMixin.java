package com.framebound.client.mixin;

import com.framebound.client.HeldGearClient;

import com.framebound.client.PhotoEntryTransitionClient;
import com.framebound.client.CameraViewfinderClient;
import com.framebound.client.FrameboundVfxClient;
import com.framebound.client.MemoryAtmosphereClient;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(net.minecraft.client.gui.Hud.class)
public abstract class GuiMixin {
    @Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
    private void framebound$renderViewfinderHud(GuiGraphicsExtractor guiGraphics, DeltaTracker deltaTracker, CallbackInfo ci) {
        if (CameraViewfinderClient.isPanoramaCapturing()) {
            CameraViewfinderClient.renderShutterVeil(guiGraphics);
            ci.cancel();
        } else if (PhotoEntryTransitionClient.active()) {
            if (net.minecraft.client.Minecraft.getInstance().gui.screen() == null)
                PhotoEntryTransitionClient.render(guiGraphics);
            ci.cancel();
        } else if (com.framebound.client.TravelClient.playing()) {
            ci.cancel();
        } else if (CameraViewfinderClient.isActive()) {
            CameraViewfinderClient.renderViewfinderOverlay(guiGraphics);
            HeldGearClient.finderVeil(guiGraphics);
            ci.cancel();
        } else if (HeldGearClient.active()) {
            HeldGearClient.finderVeil(guiGraphics);
            ci.cancel();
        }
    }

    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void framebound$renderFlashAndBanner(GuiGraphicsExtractor guiGraphics, DeltaTracker deltaTracker, CallbackInfo ci) {
        if (!CameraViewfinderClient.isActive() && !CameraViewfinderClient.isPanoramaCapturing()) {
            float partialTick = deltaTracker.getGameTimeDeltaPartialTick(false);
            CameraViewfinderClient.renderShot(guiGraphics);
            FrameboundVfxClient.renderHudTransitions(guiGraphics, partialTick);
            MemoryAtmosphereClient.renderEdgeVignette(guiGraphics);
            MemoryAtmosphereClient.renderMemoryLockBadge(guiGraphics);
            MemoryAtmosphereClient.renderArrivalBanner(guiGraphics);
        }
    }
}
