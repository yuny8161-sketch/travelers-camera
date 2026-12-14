package com.framebound;

import com.framebound.item.CameraItem;
import com.framebound.item.PhotoFrameItem;
import com.framebound.item.PhotoItem;
import com.framebound.item.ReturnWatchItem;
import com.framebound.item.TravelerAlbumItem;
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.List;

public final class ModItems {
    public static final Item CAMERA = register("camera", new CameraItem(
            new Item.Properties().stacksTo(1)
                    .component(ModDataComponents.CAMERA_MODE, PhotoKind.MEMORY)
                    .component(ModDataComponents.CAMERA_SETTINGS, CameraSettings.DEFAULT)
    ));

    public static final Item TRAVELER_ALBUM = register("traveler_album", new TravelerAlbumItem(
            new Item.Properties().stacksTo(1).component(ModDataComponents.ALBUM_PHOTOS, List.of())
    ));

    public static final Item PHOTO = register("photo", new PhotoItem(
            new Item.Properties().stacksTo(1)
    ));

    public static final Item RETURN_WATCH = register("return_watch", new ReturnWatchItem(
            new Item.Properties().stacksTo(1)
    ));

    public static final Item PHOTO_FRAME = register("photo_frame", new PhotoFrameItem(
            new Item.Properties().stacksTo(16)
    ));

    public static final Item ALBUM_STAND = register("album_stand", new BlockItem(
            ModBlocks.ALBUM_STAND, new Item.Properties()
    ));

    public static final CreativeModeTab FRAMEBOUND_TAB = Registry.register(
            BuiltInRegistries.CREATIVE_MODE_TAB,
            ResourceLocation.fromNamespaceAndPath(FrameboundMod.MOD_ID, "main"),
            FabricItemGroup.builder()
                    .title(Component.translatable("itemGroup.framebound.main"))
                    .icon(() -> new ItemStack(CAMERA))
                    .displayItems((params, output) -> {
                        output.accept(CAMERA);
                        output.accept(TRAVELER_ALBUM);
                        output.accept(RETURN_WATCH);
                        output.accept(PHOTO_FRAME);
                        output.accept(ALBUM_STAND);
                    })
                    .build()
    );

    private ModItems() {
    }

    private static Item register(String path, Item item) {
        return Registry.register(BuiltInRegistries.ITEM, ResourceLocation.fromNamespaceAndPath(FrameboundMod.MOD_ID, path), item);
    }

    public static void register() {
        // Static fields register items and creative tab.
    }
}
