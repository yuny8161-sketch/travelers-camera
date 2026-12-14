package com.framebound.mixin;

import com.framebound.FrameboundMod;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.FireBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Keeps captured flames frozen in memory_world so Nether/fire scenery cannot spread
 * onto gallery bridges or wooden structures, nor burn themselves out.
 */
@Mixin(FireBlock.class)
public abstract class FireBlockMixin {
    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void framebound$preventFireSpreadInMemoryWorld(
            BlockState state,
            ServerLevel level,
            BlockPos pos,
            RandomSource random,
            CallbackInfo ci
    ) {
        if (FrameboundMod.shouldSuppressFireSpread(level.dimension())) {
            ci.cancel();
        }
    }
}
