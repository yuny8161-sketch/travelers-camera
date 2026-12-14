package com.framebound.client.mixin;

import com.framebound.client.CameraViewfinderClient;
import net.minecraft.client.MouseHandler;
import com.framebound.client.SelfieClient;
import com.framebound.client.PortraitClient;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {
    @ModifyArgs(method = "turnPlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"))
    private void framebound$orbit(Args args) {
        if (!SelfieClient.active()) return;
        SelfieClient.orbit(args.get(0), args.get(1));
        args.set(0, 0d);
        args.set(1, 0d);
    }

    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
    private void framebound$adjustZoomOnScroll(long windowPointer, double xOffset, double yOffset, CallbackInfo ci) {
        if (CameraViewfinderClient.isActive()) {
            double delta = yOffset != 0.0 ? yOffset : xOffset;
            if (delta != 0.0) {
                if (PortraitClient.enabled() && net.minecraft.client.Minecraft.getInstance().hasControlDown()) PortraitClient.adjust(delta);
                else if (SelfieClient.active()) SelfieClient.dolly(delta);
                else CameraViewfinderClient.adjustZoom(delta);
            }
            ci.cancel();
        }
    }
}
