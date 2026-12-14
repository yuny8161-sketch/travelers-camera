package com.framebound;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.StringRepresentable;

import java.util.Locale;

/**
 * Film & color-grading filters baked into captured photos and optionally
 * overlaid subtly inside memory paintings.
 */
public enum PhotoFilter implements StringRepresentable {
    NONE("none", "framebound.filter.none", 0x00000000, 0x00000000,
            new int[]{0xFF888888, 0xFFB0B0B0, 0xFFD8D8D8, 0xFFF5F5F5}),
    VINTAGE_WARM("vintage_warm", "framebound.filter.vintage_warm", 0x22D69F52, 0x28543214,
            new int[]{0xFF6B472A, 0xFFA87743, 0xFFD9B275, 0xFFF4E1B8}),
    FROST_COOL("frost_cool", "framebound.filter.frost_cool", 0x2074B6E8, 0x241B3552,
            new int[]{0xFF284766, 0xFF568BB5, 0xFF9AC8E8, 0xFFE3F2FC}),
    INK_WASH("ink_wash", "framebound.filter.ink_wash", 0x20B4B0A8, 0x2E222220,
            new int[]{0xFF2C2C2A, 0xFF62615D, 0xFFA4A29C, 0xFFE2DFD7}),
    SUNSET_GLOW("sunset_glow", "framebound.filter.sunset_glow", 0x24E87842, 0x264D1E18,
            new int[]{0xFF6A2B26, 0xFFB85434, 0xFFEA9352, 0xFFFBD59C});

    public static final Codec<PhotoFilter> CODEC = StringRepresentable.fromEnum(PhotoFilter::values);
    public static final StreamCodec<ByteBuf, PhotoFilter> STREAM_CODEC = ByteBufCodecs.idMapper(
            i -> values()[Math.floorMod(i, values().length)],
            PhotoFilter::ordinal
    );

    private final String id;
    private final String translationKey;
    private final int worldTintArgb;
    private final int worldVignetteArgb;
    private final int[] swatchColors;

    PhotoFilter(
            String id,
            String translationKey,
            int worldTintArgb,
            int worldVignetteArgb,
            int[] swatchColors
    ) {
        this.id = id;
        this.translationKey = translationKey;
        this.worldTintArgb = worldTintArgb;
        this.worldVignetteArgb = worldVignetteArgb;
        this.swatchColors = swatchColors;
    }

    @Override
    public String getSerializedName() {
        return id;
    }

    public String translationKey() {
        return translationKey;
    }

    public int worldTintArgb() {
        return worldTintArgb;
    }

    public int worldVignetteArgb() {
        return worldVignetteArgb;
    }

    public int[] swatchColors() {
        return swatchColors.clone();
    }

    public PhotoFilter next() {
        PhotoFilter[] all = values();
        return all[(ordinal() + 1) % all.length];
    }

    public static PhotoFilter byName(String name) {
        if (name == null || name.isBlank()) {
            return NONE;
        }
        String norm = name.trim().toLowerCase(Locale.ROOT);
        for (PhotoFilter value : values()) {
            if (value.id.equals(norm)) {
                return value;
            }
        }
        return NONE;
    }

    /**
     * Applies this film filter to an RGB triplet at normalized coordinates [-1, 1],
     * returning packed opaque ARGB (0xFFRRGGBB).
     */
    public int applyToRgb(int r, int g, int b, float normX, float normY) {
        r = clampByte(r);
        g = clampByte(g);
        b = clampByte(b);

        if (this == NONE) {
            return 0xFF000000 | (r << 16) | (g << 8) | b;
        }

        float distSq = Math.min(2.0f, normX * normX + normY * normY);
        float outR;
        float outG;
        float outB;

        switch (this) {
            case VINTAGE_WARM -> {
                // Warm sepia-gold film: lifted shadows, creamy highlights, gentle vignette
                float sr = r * 0.393f + g * 0.769f + b * 0.189f;
                float sg = r * 0.349f + g * 0.686f + b * 0.168f;
                float sb = r * 0.272f + g * 0.534f + b * 0.131f;
                outR = lerp(r, sr, 0.42f) + 12.0f;
                outG = lerp(g, sg, 0.36f) + 5.0f;
                outB = lerp(b, sb, 0.45f) - 8.0f;
                float vig = 1.0f - Math.max(0.0f, (distSq - 0.35f) * 0.16f);
                outR *= vig;
                outG *= vig;
                outB *= vig;
            }
            case FROST_COOL -> {
                // Crisp Nordic film: cool steel shadows, airy cyan-blue whites
                float luma = 0.299f * r + 0.587f * g + 0.114f * b;
                outR = lerp(luma, r, 0.85f) * 0.90f + 4.0f;
                outG = lerp(luma, g, 0.92f) * 1.02f + 7.0f;
                outB = lerp(luma, b, 0.96f) * 1.12f + 16.0f;
                float vig = 1.0f - Math.max(0.0f, (distSq - 0.45f) * 0.11f);
                outR *= vig;
                outG *= vig;
                outB *= vig;
            }
            case INK_WASH -> {
                // Shuimo monochrome ink wash: high-contrast expressive grays with subtle warm paper tint
                float luma = 0.299f * r + 0.587f * g + 0.114f * b;
                float norm = luma / 255.0f;
                float contrasted = (norm * norm * (3.0f - 2.0f * norm)) * 255.0f;
                float ink = lerp(luma, contrasted, 0.45f);
                outR = lerp(ink, r, 0.14f) + 5.0f;
                outG = lerp(ink, g, 0.14f) + 3.0f;
                outB = lerp(ink, b, 0.12f) - 4.0f;
                float vig = 1.0f - Math.max(0.0f, (distSq - 0.30f) * 0.20f);
                outR *= vig;
                outG *= vig;
                outB *= vig;
            }
            case SUNSET_GLOW -> {
                // Golden-hour glow: glowing amber highlights, rose-tinted midtones
                float luma = (0.299f * r + 0.587f * g + 0.114f * b) / 255.0f;
                outR = r * 1.13f + 18.0f + luma * 12.0f;
                outG = g * 0.97f + 7.0f + luma * 5.0f;
                outB = b * 0.80f - 6.0f + (1.0f - luma) * 10.0f;
                float vig = 1.0f - Math.max(0.0f, (distSq - 0.40f) * 0.14f);
                outR *= vig;
                outG *= vig;
                outB *= vig;
            }
            default -> {
                outR = r;
                outG = g;
                outB = b;
            }
        }

        int finalR = clampByte(Math.round(outR));
        int finalG = clampByte(Math.round(outG));
        int finalB = clampByte(Math.round(outB));
        return 0xFF000000 | (finalR << 16) | (finalG << 8) | finalB;
    }

    /**
     * Converts a packed little-endian NativeImage ABGR pixel using this film filter.
     */
    public int applyToAbgr(int abgr, float normX, float normY) {
        int r = abgr & 0xFF;
        int g = (abgr >>> 8) & 0xFF;
        int b = (abgr >>> 16) & 0xFF;
        int argb = applyToRgb(r, g, b, normX, normY);
        int outR = (argb >>> 16) & 0xFF;
        int outG = (argb >>> 8) & 0xFF;
        int outB = argb & 0xFF;
        return 0xFF000000 | (outB << 16) | (outG << 8) | outR;
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private static int clampByte(int v) {
        return Math.max(0, Math.min(255, v));
    }
}
