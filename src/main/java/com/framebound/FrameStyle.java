package com.framebound;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

public enum FrameStyle {
    WOOD("wood", 0),
    VOYAGER("voyager", 0xFFC364),
    BLOSSOM("blossom", 0xFFA5C4),
    AMETHYST("amethyst", 0xBF83FF),
    SOLAR("solar", 0xFFEBA3);

    private static final FrameStyle[] ORDER = values();
    public static final Codec<FrameStyle> CODEC = Codec.STRING.xmap(FrameStyle::byId, FrameStyle::id);
    public static final StreamCodec<ByteBuf, FrameStyle> STREAM_CODEC =
            ByteBufCodecs.idMapper(FrameStyle::fromIndex, FrameStyle::ordinal);
    private final String id;
    public final int accent;

    FrameStyle(String id, int accent) {
        this.id = id;
        this.accent = accent;
    }

    public String id() { return id; }
    public String key() { return "framebound.frame_style." + id; }
    public FrameStyle next() { return ORDER[(ordinal()+1) % ORDER.length]; }
    public static FrameStyle fromIndex(int i) { return i >= 0 && i < ORDER.length ? ORDER[i] : WOOD; }
    public static FrameStyle byId(String id) {
        for (var style : ORDER) if (style.id.equals(id)) return style;
        return WOOD;
    }

    public float border(PhotoFrameSize size) {
        if (this == WOOD) return .068f;
        return .068f + .028f * (Math.min(size.widthBlocks(), size.heightBlocks()) - 1);
    }
}
