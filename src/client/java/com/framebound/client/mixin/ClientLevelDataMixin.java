package com.framebound.client.mixin;

import com.framebound.client.MemoryAtmosphereClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(net.minecraft.world.level.Level.class)
public abstract class ClientLevelDataMixin {
    @Inject(method = "getClockTimeTicks", at = @At("HEAD"), cancellable = true)
    private void framebound$freezeDayTime(CallbackInfoReturnable<Long> cir) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && (Object)this==mc.level && MemoryAtmosphereClient.shouldFreezeAtmosphere(mc.level)) {
            cir.setReturnValue(MemoryAtmosphereClient.getFixedDayTime());
        }
    }
}
