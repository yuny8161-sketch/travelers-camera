package com.framebound.client.mixin;

import com.framebound.client.HeldGearClient;
import com.framebound.client.CameraViewfinderClient;
import com.framebound.client.PortraitClient;

import com.framebound.client.PhotoEntryTransitionClient;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
abstract class TravelUseMixin {
    @Inject(method="pickBlockOrEntity", at=@At("HEAD"), cancellable=true)
    private void framebound$autofocus(CallbackInfo ci) {
        if (CameraViewfinderClient.isActive() && PortraitClient.enabled()) {
            PortraitClient.auto();
            ci.cancel();
        }
    }

    @Inject(method="startUseItem", at=@At("HEAD"), cancellable=true)
    private void framebound$travel(CallbackInfo ci) {
        if (PhotoEntryTransitionClient.busy() || HeldGearClient.interceptUse()) ci.cancel();
    }
}
