package com.framebound;

import com.framebound.block.AlbumStandBlockEntity;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntityType;

public final class ModBlockEntities {
    public static final BlockEntityType<AlbumStandBlockEntity> ALBUM_STAND = Registry.register(
            BuiltInRegistries.BLOCK_ENTITY_TYPE,
            ResourceLocation.fromNamespaceAndPath(FrameboundMod.MOD_ID, "album_stand"),
            BlockEntityType.Builder.of(AlbumStandBlockEntity::new, ModBlocks.ALBUM_STAND).build(null)
    );

    private ModBlockEntities() {
    }

    public static void register() {
        // Static fields register block entity types.
    }
}
