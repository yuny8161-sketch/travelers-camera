package com.framebound;

import com.framebound.entity.PaintingViewpointEntity;
import com.framebound.entity.PhotoFrameEntity;
import com.framebound.entity.ScenePropEntity;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;

public final class ModEntities {
    public static final EntityType<PhotoFrameEntity> PHOTO_FRAME = Registry.register(
            BuiltInRegistries.ENTITY_TYPE,
            ResourceLocation.fromNamespaceAndPath(FrameboundMod.MOD_ID, "photo_frame"),
            EntityType.Builder.<PhotoFrameEntity>of(PhotoFrameEntity::new, MobCategory.MISC)
                    .sized(0.5f, 0.5f)
                    .clientTrackingRange(10)
                    .updateInterval(Integer.MAX_VALUE)
                    .build(null)
    );

    public static final EntityType<PaintingViewpointEntity> PAINTING_VIEWPOINT = Registry.register(
            BuiltInRegistries.ENTITY_TYPE,
            ResourceLocation.fromNamespaceAndPath(FrameboundMod.MOD_ID, "painting_viewpoint"),
            EntityType.Builder.<PaintingViewpointEntity>of(PaintingViewpointEntity::new, MobCategory.MISC)
                    .sized(1.4f, 1.4f)
                    .clientTrackingRange(10)
                    .updateInterval(10)
                    .build(null)
    );

    public static final EntityType<ScenePropEntity> SCENE_PROP = Registry.register(
            BuiltInRegistries.ENTITY_TYPE,
            ResourceLocation.fromNamespaceAndPath(FrameboundMod.MOD_ID, "scene_prop"),
            EntityType.Builder.<ScenePropEntity>of(ScenePropEntity::new, MobCategory.MISC)
                    .sized(1.4f, 1.4f).clientTrackingRange(10).updateInterval(Integer.MAX_VALUE).build(null));

    private ModEntities() {
    }

    public static void register() {
        // Static fields register entity types.
    }
}
