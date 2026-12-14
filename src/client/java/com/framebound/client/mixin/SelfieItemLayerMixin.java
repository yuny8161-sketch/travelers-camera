package com.framebound.client.mixin;

import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(net.minecraft.client.renderer.entity.LivingEntityRenderer.class)
abstract class SelfieItemLayerMixin {
    @Inject(method="extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V",at=@At("TAIL"))
    private void framebound$extractTint(net.minecraft.world.entity.LivingEntity entity,LivingEntityRenderState state,float partial,CallbackInfo ci){
        com.framebound.client.render.PhotoGlowLayer.setTint(state,com.framebound.client.PhotoAfterglow.tint(entity));
    }
}
