package com.framebound.client.mixin;

import com.framebound.client.MemoryAtmosphereClient;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ClientLevel.class)
public abstract class ClientLevelMixin {
    @Inject(method = "effects", at = @At("HEAD"), cancellable = true)
    private void framebound$overrideMemoryEffects(CallbackInfoReturnable<DimensionSpecialEffects> cir) {
        DimensionSpecialEffects override = MemoryAtmosphereClient.getDimensionEffectsOverride((ClientLevel) (Object) this);
        if (override != null) {
            cir.setReturnValue(override);
        }
    }

    @Inject(method = "getSkyColor", at = @At("HEAD"), cancellable = true)
    private void framebound$overrideMemorySkyColor(Vec3 pos, float partialTick, CallbackInfoReturnable<Vec3> cir) {
        Vec3 override = MemoryAtmosphereClient.getSkyColorOverride((ClientLevel) (Object) this, pos);
        if (override != null) {
            cir.setReturnValue(override);
        }
    }

    @Inject(method = "getCloudColor", at = @At("HEAD"), cancellable = true)
    private void framebound$overrideMemoryCloudColor(float partialTick, CallbackInfoReturnable<Vec3> cir) {
        Vec3 override = MemoryAtmosphereClient.getSkyColorOverride((ClientLevel) (Object) this, null);
        if (override != null) {
            cir.setReturnValue(override);
        }
    }

    @Inject(method = "getStarBrightness", at = @At("HEAD"), cancellable = true)
    private void framebound$suppressOverworldStarsInOtherDimensionPaintings(float partialTick, CallbackInfoReturnable<Float> cir) {
        ClientLevel self = (ClientLevel) (Object) this;
        if (MemoryAtmosphereClient.shouldFreezeAtmosphere(self)
                && (MemoryAtmosphereClient.isActiveEndAtmosphere() || MemoryAtmosphereClient.isActiveNetherAtmosphere())) {
            cir.setReturnValue(0.0f);
        }
    }
}
