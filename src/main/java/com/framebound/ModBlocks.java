package com.framebound;

import com.framebound.block.AlbumStandBlock;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;

public final class ModBlocks {
    public static final Block ALBUM_STAND = Registry.register(
            BuiltInRegistries.BLOCK,
            Identifier.fromNamespaceAndPath(FrameboundMod.MOD_ID, "album_stand"),
            new AlbumStandBlock(BlockBehaviour.Properties.of().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, Identifier.fromNamespaceAndPath("framebound","album_stand")))
                    .mapColor(MapColor.WOOD)
                    .strength(2.0f)
                    .sound(SoundType.WOOD)
                    .noOcclusion())
    );

    private ModBlocks() {
    }

    public static void register() {
        // Static fields register blocks.
    }
}
