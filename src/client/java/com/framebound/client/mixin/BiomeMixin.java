package com.framebound.client.mixin;

import com.framebound.WeatherMode;
import com.framebound.client.MemoryAtmosphereClient;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Biome.class)
public abstract class BiomeMixin {
    @Inject(method = "hasPrecipitation", at = @At("HEAD"), cancellable = true)
    private void framebound$overrideHasPrecipitation(CallbackInfoReturnable<Boolean> cir) {
        WeatherMode override = MemoryAtmosphereClient.getWeatherOverride();
        if (override.forcesRain() || override.forcesSnow()) {
            cir.setReturnValue(true);
        } else if (override.suppressesPrecipitation()) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "getPrecipitationAt", at = @At("HEAD"), cancellable = true)
    private void framebound$overridePrecipitationAt(BlockPos pos, int seaLevel, CallbackInfoReturnable<Biome.Precipitation> cir) {
        WeatherMode override = MemoryAtmosphereClient.getWeatherOverride();
        if (override.forcesSnow()) {
            cir.setReturnValue(Biome.Precipitation.SNOW);
        } else if (override.forcesRain()) {
            cir.setReturnValue(Biome.Precipitation.RAIN);
        } else if (override.suppressesPrecipitation()) {
            cir.setReturnValue(Biome.Precipitation.NONE);
        }
    }

    @Inject(method = "coldEnoughToSnow", at = @At("HEAD"), cancellable = true)
    private void framebound$overrideColdEnoughToSnow(BlockPos pos, int seaLevel, CallbackInfoReturnable<Boolean> cir) {
        WeatherMode override = MemoryAtmosphereClient.getWeatherOverride();
        if (override.forcesSnow()) {
            cir.setReturnValue(true);
        } else if (override.forcesRain()) {
            cir.setReturnValue(false);
        }
    }
}
