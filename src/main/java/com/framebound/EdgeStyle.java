package com.framebound;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.StringRepresentable;

import java.util.Locale;

/**
 * Selectable rim decoration themes around memory paintings.
 */
public enum EdgeStyle implements StringRepresentable {
    CLOUD_LANTERN("cloud_lantern", "framebound.edge_style.cloud_lantern", true),
    MINIMAL_MIST("minimal_mist", "framebound.edge_style.minimal_mist", false),
    CHERRY_VEIL("cherry_veil", "framebound.edge_style.cherry_veil", true),
    FLOATING_CLIFF("floating_cliff", "framebound.edge_style.floating_cliff", true);

    public static final Codec<EdgeStyle> CODEC = StringRepresentable.fromEnum(EdgeStyle::values);
    public static final StreamCodec<ByteBuf, EdgeStyle> STREAM_CODEC = ByteBufCodecs.idMapper(
            i -> values()[Math.floorMod(i, values().length)],
            EdgeStyle::ordinal
    );

    private final String id;
    private final String translationKey;
    private final boolean physicalRim;

    EdgeStyle(String id, String translationKey, boolean physicalRim) {
        this.id = id;
        this.translationKey = translationKey;
        this.physicalRim = physicalRim;
    }

    @Override
    public String getSerializedName() {
        return id;
    }

    public String translationKey() {
        return translationKey;
    }

    public boolean hasPhysicalRim() {
        return physicalRim;
    }

    public EdgeStyle next() {
        EdgeStyle[] all = values();
        return all[(ordinal() + 1) % all.length];
    }

    public static EdgeStyle byName(String name) {
        if (name == null || name.isBlank()) {
            return CLOUD_LANTERN;
        }
        String norm = name.trim().toLowerCase(Locale.ROOT);
        for (EdgeStyle value : values()) {
            if (value.id.equals(norm)) {
                return value;
            }
        }
        return CLOUD_LANTERN;
    }
}
