package com.framebound;

import com.framebound.block.AlbumStandBlockEntity;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.entity.BlockEntityType;

public final class ModBlockEntities {
    public static final BlockEntityType<AlbumStandBlockEntity> ALBUM_STAND = Registry.register(
            BuiltInRegistries.BLOCK_ENTITY_TYPE,
            Identifier.fromNamespaceAndPath(FrameboundMod.MOD_ID, "album_stand"),
            net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder.create(AlbumStandBlockEntity::new, ModBlocks.ALBUM_STAND).build()
    );

    private ModBlockEntities() {
    }

    public static void register() {
        // Static fields register block entity types.
    }
}
