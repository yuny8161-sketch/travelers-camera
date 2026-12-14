package com.framebound.client.mixin;

import com.framebound.client.MemoryAtmosphereClient;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.DimensionType;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Level.class)
public abstract class LevelMixin {
    @Shadow public abstract boolean isClientSide();

    @Inject(method = "getRainLevel", at = @At("HEAD"), cancellable = true)
    private void framebound$freezeRain(float delta, CallbackInfoReturnable<Float> cir) {
        if (this.isClientSide() && MemoryAtmosphereClient.shouldFreezeAtmosphere((Level) (Object) this)) {
            cir.setReturnValue(MemoryAtmosphereClient.getRainLevel());
        }
    }

    @Inject(method = "getThunderLevel", at = @At("HEAD"), cancellable = true)
    private void framebound$freezeThunder(float delta, CallbackInfoReturnable<Float> cir) {
        if (this.isClientSide() && MemoryAtmosphereClient.shouldFreezeAtmosphere((Level) (Object) this)) {
            cir.setReturnValue(MemoryAtmosphereClient.getThunderLevel());
        }
    }

    @Inject(method = "dimensionType", at = @At("RETURN"), cancellable = true)
    private void framebound$overrideMemoryDimensionType(CallbackInfoReturnable<DimensionType> cir) {
        if (this.isClientSide() && (Object) this instanceof ClientLevel clientLevel) {
            DimensionType override = MemoryAtmosphereClient.getDimensionTypeOverride(clientLevel, cir.getReturnValue());
            if (override != null) {
                cir.setReturnValue(override);
            }
        }
    }
}
