package com.framebound.client.mixin;

import com.framebound.client.SelfieClient;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemInHandLayer.class)
abstract class SelfieItemLayerMixin {
    @Inject(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/LivingEntity;FFFFFF)V",
            at = @At("HEAD"), cancellable = true)
    private void framebound$hideSelfieItems(PoseStack stack, MultiBufferSource buffers, int light,
            LivingEntity entity, float limbSwing, float limbAmount, float partialTick,
            float age, float yaw, float pitch, CallbackInfo ci) {
        if (SelfieClient.hideHeldItems(entity)) ci.cancel();
    }
}
