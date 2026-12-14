package com.framebound;

import com.framebound.item.CameraItem;
import com.framebound.item.PhotoFrameItem;
import com.framebound.item.PhotoItem;
import com.framebound.item.ReturnWatchItem;
import com.framebound.item.TravelerAlbumItem;
import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.List;

public final class ModItems {
    public static final Item CAMERA = register("camera", new CameraItem(
            new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, Identifier.fromNamespaceAndPath("framebound","camera"))).stacksTo(1)
                    .component(ModDataComponents.CAMERA_MODE, PhotoKind.MEMORY)
                    .component(ModDataComponents.CAMERA_SETTINGS, CameraSettings.DEFAULT)
    ));

    public static final Item TRAVELER_ALBUM = register("traveler_album", new TravelerAlbumItem(
            new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, Identifier.fromNamespaceAndPath("framebound","traveler_album"))).stacksTo(1).component(ModDataComponents.ALBUM_PHOTOS, List.of())
    ));

    public static final Item PHOTO = register("photo", new PhotoItem(
            new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, Identifier.fromNamespaceAndPath("framebound","photo"))).stacksTo(1)
    ));

    public static final Item RETURN_WATCH = register("return_watch", new ReturnWatchItem(
            new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, Identifier.fromNamespaceAndPath("framebound","return_watch"))).stacksTo(1)
    ));

    public static final Item PHOTO_FRAME = register("photo_frame", new PhotoFrameItem(
            new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, Identifier.fromNamespaceAndPath("framebound","photo_frame"))).stacksTo(16)
    ));

    public static final Item ALBUM_STAND = register("album_stand", new BlockItem(
            ModBlocks.ALBUM_STAND, new Item.Properties().setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.ITEM, Identifier.fromNamespaceAndPath("framebound","album_stand")))
    ));

    public static final CreativeModeTab FRAMEBOUND_TAB = Registry.register(
            BuiltInRegistries.CREATIVE_MODE_TAB,
            Identifier.fromNamespaceAndPath(FrameboundMod.MOD_ID, "main"),
            FabricCreativeModeTab.builder()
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
        return Registry.register(BuiltInRegistries.ITEM, Identifier.fromNamespaceAndPath(FrameboundMod.MOD_ID, path), item);
    }

    public static void register() {
        // Static fields register items and creative tab.
    }
}
