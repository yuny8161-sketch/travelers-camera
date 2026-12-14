package com.framebound.client.mixin;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.model.HumanoidModel;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ArmedEntityRenderState.class)
abstract class SelfieArmPoseMixin {
    @Inject(method="extractArmedEntityRenderState",at=@At("TAIL"))
    private static void framebound$empty(LivingEntity entity,ArmedEntityRenderState state,net.minecraft.client.renderer.item.ItemModelResolver resolver,float partial,CallbackInfo ci){
        if(!com.framebound.client.SelfieClient.hideHeldItems(entity))return;
        state.rightArmPose=state.leftArmPose=HumanoidModel.ArmPose.EMPTY;
        state.rightHandItemState.clear();
        state.leftHandItemState.clear();
        state.rightHandItemStack=state.leftHandItemStack=net.minecraft.world.item.ItemStack.EMPTY;
    }
}
