package com.framebound.client.render;

import com.framebound.client.PhotoAfterglow;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.LivingEntity;

/** Use the animated parent model and depth testing so the glow stays on the subject. */
public final class PhotoGlowLayer<T extends LivingEntity, M extends EntityModel<T>> extends RenderLayer<T, M> {
    public PhotoGlowLayer(RenderLayerParent<T, M> parent) {
        super(parent);
    }

    @Override
    public void render(PoseStack pose, MultiBufferSource buffers, int light, T entity,
                       float swing, float amount, float partial, float age, float yaw, float pitch) {
        int tint = PhotoAfterglow.tint(entity);
        if (tint == 0) return;
        var material = RenderType.entityTranslucentEmissive(getTextureLocation(entity), false);
        getParentModel().renderToBuffer(pose, buffers.getBuffer(material), LightTexture.FULL_BRIGHT,
                OverlayTexture.NO_OVERLAY, tint);
    }
}
