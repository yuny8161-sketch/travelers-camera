package com.framebound.client.render;

import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import com.mojang.blaze3d.vertex.PoseStack;

public final class PhotoGlowLayer<S extends LivingEntityRenderState,M extends EntityModel<? super S>> extends RenderLayer<S,M>{
    private static final java.util.Map<LivingEntityRenderState,Integer> colors=java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());
    private final LivingEntityRenderer<?,S,M> parent;
    public PhotoGlowLayer(LivingEntityRenderer<?,S,M> parent){super(parent);this.parent=parent;}
    public static void setTint(LivingEntityRenderState state,int tint){
        if(tint==0)colors.remove(state);else colors.put(state,tint);
    }
    public void submit(PoseStack pose,SubmitNodeCollector nodes,int light,S state,float yaw,float pitch){
        int tint=colors.getOrDefault(state,0);
        if(tint==0)return;
        nodes.submitModel(getParentModel(),state,pose,net.minecraft.client.renderer.rendertype.RenderTypes.entityTranslucentEmissive(parent.getTextureLocation(state)),net.minecraft.util.LightCoordsUtil.FULL_BRIGHT,net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY,tint);
    }
}
