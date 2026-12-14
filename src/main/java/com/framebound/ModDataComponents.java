package com.framebound;

import com.mojang.serialization.Codec;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

public final class ModDataComponents {
    public static final DataComponentType<PhotoKind> CAMERA_MODE = Registry.register(
            BuiltInRegistries.DATA_COMPONENT_TYPE,
            ResourceLocation.fromNamespaceAndPath(FrameboundMod.MOD_ID, "camera_mode"),
            DataComponentType.<PhotoKind>builder()
                    .persistent(PhotoKind.CODEC)
                    .networkSynchronized(PhotoKind.STREAM_CODEC)
                    .build()
    );

    public static final DataComponentType<CameraSettings> CAMERA_SETTINGS = Registry.register(
            BuiltInRegistries.DATA_COMPONENT_TYPE,
            ResourceLocation.fromNamespaceAndPath(FrameboundMod.MOD_ID, "camera_settings"),
            DataComponentType.<CameraSettings>builder()
                    .persistent(CameraSettings.CODEC)
                    .networkSynchronized(CameraSettings.STREAM_CODEC)
                    .build()
    );

    public static final DataComponentType<PhotoMetadata> PHOTO_DATA = Registry.register(
            BuiltInRegistries.DATA_COMPONENT_TYPE,
            ResourceLocation.fromNamespaceAndPath(FrameboundMod.MOD_ID, "photo_data"),
            DataComponentType.<PhotoMetadata>builder()
                    .persistent(PhotoMetadata.CODEC)
                    .networkSynchronized(PhotoMetadata.REGISTRY_STREAM_CODEC)
                    .build()
    );

    public static final DataComponentType<List<PhotoMetadata>> ALBUM_PHOTOS = Registry.register(
            BuiltInRegistries.DATA_COMPONENT_TYPE,
            ResourceLocation.fromNamespaceAndPath(FrameboundMod.MOD_ID, "album_photos"),
            DataComponentType.<List<PhotoMetadata>>builder()
                    .persistent(Codec.list(PhotoMetadata.CODEC))
                    .networkSynchronized(PhotoMetadata.REGISTRY_STREAM_CODEC.apply(ByteBufCodecs.list()))
                    .build()
    );

    public static final DataComponentType<PhotoFrameSize> FRAME_SIZE = Registry.register(
            BuiltInRegistries.DATA_COMPONENT_TYPE,
            ResourceLocation.fromNamespaceAndPath(FrameboundMod.MOD_ID, "frame_size"),
            DataComponentType.<PhotoFrameSize>builder()
                    .persistent(PhotoFrameSize.CODEC)
                    .networkSynchronized(PhotoFrameSize.STREAM_CODEC)
                    .build()
    );

    public static final DataComponentType<FrameStyle> FRAME_STYLE = Registry.register(
            BuiltInRegistries.DATA_COMPONENT_TYPE,
            ResourceLocation.fromNamespaceAndPath(FrameboundMod.MOD_ID, "frame_style"),
            DataComponentType.<FrameStyle>builder().persistent(FrameStyle.CODEC)
                    .networkSynchronized(FrameStyle.STREAM_CODEC).build()
    );

    private ModDataComponents() {
    }

    public static void register() {
        // Static initializer registers components.
    }
}
