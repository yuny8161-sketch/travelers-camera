package com.framebound.client.render;

import com.framebound.entity.ScenePropEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import java.util.WeakHashMap;

public final class ScenePropRenderer extends EntityRenderer<ScenePropEntity> {
    private static final WeakHashMap<ScenePropEntity, Entity> models = new WeakHashMap<>();

    public static void clear() { models.clear(); }

    public ScenePropRenderer(EntityRendererProvider.Context context) { super(context); }

    @Override public ResourceLocation getTextureLocation(ScenePropEntity prop) {
        return ResourceLocation.withDefaultNamespace("textures/atlas/blocks.png");
    }

    @Override public void render(ScenePropEntity prop, float yaw, float partial, PoseStack pose,
                                 MultiBufferSource buffers, int light) {
        if (prop.look().isEmpty()) return;
        Entity model = models.computeIfAbsent(prop, key ->
                EntityType.loadEntityRecursive(key.look().copy(), key.level(), e -> e));
        if (model == null || model instanceof ScenePropEntity) return;
        model.moveTo(prop.getX(), prop.getY(), prop.getZ(), prop.getYRot(), prop.getXRot());
        model.setYHeadRot(prop.getYRot());
        model.setYBodyRot(prop.getYRot());
        entityRenderDispatcher.getRenderer(model).render(model, prop.getYRot(), 1f, pose, buffers, light);
    }
}
