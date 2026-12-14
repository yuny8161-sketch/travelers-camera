package com.framebound;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import net.minecraft.ChatFormatting;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.StringRepresentable;

import java.util.Locale;

public enum PhotoKind implements StringRepresentable {
    MEMORY("memory", 0xE8A849),
    WARP("warp", 0xA96BFF),
    LIVING("living", 0x5AD68A);

    public static final Codec<PhotoKind> CODEC = StringRepresentable.fromEnum(PhotoKind::values);
    public static final StreamCodec<ByteBuf, PhotoKind> STREAM_CODEC = ByteBufCodecs.idMapper(
            i -> values()[Math.floorMod(i, values().length)],
            PhotoKind::ordinal
    );

    private final String serializedName;
    private final int accentColor;

    PhotoKind(String serializedName, int accentColor) {
        this.serializedName = serializedName;
        this.accentColor = accentColor;
    }

    @Override
    public String getSerializedName() {
        return this.serializedName;
    }

    public int accentColor() {
        return this.accentColor;
    }

    public boolean isMemorySlice() {
        return this == MEMORY || this == LIVING;
    }

    public ChatFormatting chatColor() {
        return switch (this) {
            case MEMORY -> ChatFormatting.GOLD;
            case WARP -> ChatFormatting.LIGHT_PURPLE;
            case LIVING -> ChatFormatting.GREEN;
        };
    }

    public String translationKey() {
        return "framebound.photo_kind." + this.serializedName.toLowerCase(Locale.ROOT);
    }

    public PhotoKind toggle() {
        return switch (this) {
            case MEMORY -> WARP;
            case WARP -> LIVING;
            case LIVING -> MEMORY;
        };
    }
}
