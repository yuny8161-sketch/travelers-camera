package com.framebound.client.render;

import com.framebound.entity.ScenePropEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.framebound.client.render.SceneBuffers;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import java.util.WeakHashMap;

public final class ScenePropRenderer extends EntityRenderer<ScenePropEntity, ScenePropRenderer.State> {
    private static final WeakHashMap<ScenePropEntity, Entity> models = new WeakHashMap<>();

    public static void clear() { models.clear(); }

    public ScenePropRenderer(EntityRendererProvider.Context context) { super(context); }

    public Identifier getTextureLocation(ScenePropEntity prop) {
        return Identifier.withDefaultNamespace("textures/atlas/blocks.png");
    }

    public static final class State extends net.minecraft.client.renderer.entity.state.EntityRenderState {
        ScenePropEntity source;
        float partial;
    }
    @Override public State createRenderState(){return new State();}
    @Override public void extractRenderState(ScenePropEntity source,State state,float partial){
        super.extractRenderState(source,state,partial);
        state.source=source;
        state.partial=partial;
    }
    @Override public void submit(State state, PoseStack stack,net.minecraft.client.renderer.SubmitNodeCollector nodes,
                                 net.minecraft.client.renderer.state.level.CameraRenderState camera){
        super.submit(state,stack,nodes,camera);
        render(state.source,state.source.getYRot(),state.partial,stack,new SceneBuffers(nodes),state.lightCoords);
    }
    private void render(ScenePropEntity prop, float yaw, float partial, PoseStack pose,
                                 SceneBuffers buffers, int light) {
        if (prop.look().isEmpty()) return;
        Entity model = models.computeIfAbsent(prop, key ->
                EntityType.loadEntityRecursive(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING,key.registryAccess(),key.look()),key.level(),net.minecraft.world.entity.EntitySpawnReason.LOAD,e -> e));
        if (model == null || model instanceof ScenePropEntity) return;
        model.snapTo(prop.getX(), prop.getY(), prop.getZ(), prop.getYRot(), prop.getXRot());
        model.setYHeadRot(prop.getYRot());
        model.setYBodyRot(prop.getYRot());
        var state=entityRenderDispatcher.extractEntity(model,1f); state.lightCoords=light;
        entityRenderDispatcher.submit(state,net.minecraft.client.Minecraft.getInstance().gameRenderer.gameRenderState().levelRenderState.cameraRenderState,0,0,0,pose,buffers.collector());
    }
}
