package com.framebound;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.StringRepresentable;

import java.util.Locale;

/**
 * Supported wall sizes for the Framebound Wall Photo Frame.
 */
public enum PhotoFrameSize implements StringRepresentable {
    SMALL("1x1", "framebound.frame_size.1x1", 1, 1),
    WIDE("2x1", "framebound.frame_size.2x1", 2, 1),
    GALLERY("3x2", "framebound.frame_size.3x2", 3, 2),
    MURAL("4x2", "framebound.frame_size.4x2", 4, 2),
    TALL("1x2", "framebound.frame_size.1x2", 1, 2),
    SQUARE("2x2", "framebound.frame_size.2x2", 2, 2),
    GRAND_SQUARE("3x3", "framebound.frame_size.3x3", 3, 3),
    PANORAMA("4x3", "framebound.frame_size.4x3", 4, 3),
    EPIC_SCROLL("5x3", "framebound.frame_size.5x3", 5, 3);

    private static final PhotoFrameSize[] CYCLE_ORDER = {
            SMALL, WIDE, TALL, SQUARE, GALLERY, MURAL, GRAND_SQUARE, PANORAMA, EPIC_SCROLL
    };

    public static final Codec<PhotoFrameSize> CODEC = StringRepresentable.fromEnum(PhotoFrameSize::values);
    public static final StreamCodec<ByteBuf, PhotoFrameSize> STREAM_CODEC = ByteBufCodecs.idMapper(
            i -> values()[Math.floorMod(i, values().length)],
            PhotoFrameSize::ordinal
    );

    private final String id;
    private final String translationKey;
    private final int widthBlocks;
    private final int heightBlocks;

    PhotoFrameSize(String id, String translationKey, int widthBlocks, int heightBlocks) {
        this.id = id;
        this.translationKey = translationKey;
        this.widthBlocks = widthBlocks;
        this.heightBlocks = heightBlocks;
    }

    @Override
    public String getSerializedName() {
        return id;
    }

    public String translationKey() {
        return translationKey;
    }

    public int widthBlocks() {
        return widthBlocks;
    }

    public int heightBlocks() {
        return heightBlocks;
    }

    public PhotoFrameSize next() {
        for (int i = 0; i < CYCLE_ORDER.length; i++) {
            if (CYCLE_ORDER[i] == this) {
                return CYCLE_ORDER[(i + 1) % CYCLE_ORDER.length];
            }
        }
        return SMALL;
    }

    public static PhotoFrameSize byOrdinal(int ordinal) {
        PhotoFrameSize[] all = values();
        return all[Math.floorMod(ordinal, all.length)];
    }

    public static PhotoFrameSize byName(String name) {
        if (name == null || name.isBlank()) {
            return WIDE;
        }
        String norm = name.trim().toLowerCase(Locale.ROOT);
        for (PhotoFrameSize size : values()) {
            if (size.id.equals(norm)) {
                return size;
            }
        }
        return WIDE;
    }
}
