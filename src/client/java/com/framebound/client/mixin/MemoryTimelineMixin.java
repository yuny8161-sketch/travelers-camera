package com.framebound.client.mixin;

import com.framebound.client.MemoryAtmosphereClient;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.minecraft.world.clock.ClockManager;
import net.minecraft.world.clock.WorldClock;
import net.minecraft.world.clock.WorldClocks;
import net.minecraft.world.timeline.AttributeTrackSampler;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(AttributeTrackSampler.class)
abstract class MemoryTimelineMixin {
    @Shadow @Final private ClockManager clockManager;
    @Shadow @Final private Holder<WorldClock> clock;

    // Sky and lighting tracks bypass Level.getClockTimeTicks in 26.3.
    @ModifyExpressionValue(method = "applyTimeBased", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/clock/ClockInstance;totalTicks()J"))
    private long framebound$photoTime(long ticks) {
        if (!(clockManager instanceof net.minecraft.client.ClientClockManager)) return ticks;
        var level = Minecraft.getInstance().level;
        return level != null && level.clockManager() == clockManager && clock.is(WorldClocks.OVERWORLD)
                && MemoryAtmosphereClient.shouldFreezeAtmosphere(level)
                ? MemoryAtmosphereClient.getFixedDayTime() : ticks;
    }
}
