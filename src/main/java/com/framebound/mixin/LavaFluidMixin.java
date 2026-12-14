package com.framebound.mixin;

import com.framebound.FrameboundMod;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.LavaFluid;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Prevents lava inside memory_world from randomly igniting adjacent wooden bridges,
 * pilings, signs, or scenery blocks.
 */
@Mixin(LavaFluid.class)
public abstract class LavaFluidMixin {
    @Inject(method = "randomTick", at = @At("HEAD"), cancellable = true)
    private void framebound$preventLavaIgnitionInMemoryWorld(
            net.minecraft.server.level.ServerLevel level,
            BlockPos pos,
            FluidState state,
            RandomSource random,
            CallbackInfo ci
    ) {
        if (FrameboundMod.shouldSuppressFireSpread(level.dimension())) {
            ci.cancel();
        }
    }
}
