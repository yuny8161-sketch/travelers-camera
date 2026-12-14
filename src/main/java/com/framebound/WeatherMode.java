package com.framebound;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.StringRepresentable;

import java.util.Locale;

/**
 * Weather override mode inside a memory painting.
 */
public enum WeatherMode implements StringRepresentable {
    AUTO("auto", "framebound.weather.auto"),
    CLEAR("clear", "framebound.weather.clear"),
    OVERCAST("overcast", "framebound.weather.overcast"),
    FOG("fog", "framebound.weather.fog"),
    RAIN("rain", "framebound.weather.rain"),
    THUNDER("thunder", "framebound.weather.thunder"),
    SNOW("snow", "framebound.weather.snow"),
    BLIZZARD("blizzard", "framebound.weather.blizzard"),
    SANDSTORM("sandstorm", "framebound.weather.sandstorm"),
    PETAL_SHOWER("petal_shower", "framebound.weather.petal_shower");

    private static final WeatherMode[] DIAL_ORDER = {
            CLEAR, OVERCAST, FOG, RAIN, THUNDER, SNOW, BLIZZARD, SANDSTORM, PETAL_SHOWER
    };

    public static final Codec<WeatherMode> CODEC = StringRepresentable.fromEnum(WeatherMode::values);
    public static final StreamCodec<ByteBuf, WeatherMode> STREAM_CODEC = ByteBufCodecs.idMapper(
            i -> values()[Math.floorMod(i, values().length)],
            WeatherMode::ordinal
    );

    private final String id;
    private final String translationKey;

    WeatherMode(String id, String translationKey) {
        this.id = id;
        this.translationKey = translationKey;
    }

    @Override
    public String getSerializedName() {
        return id;
    }

    public String translationKey() {
        return translationKey;
    }

    public static WeatherMode inferFromCapture(float rainLevel, float thunderLevel, String biomeId) {
        if (thunderLevel > 0.25f) {
            return THUNDER;
        }
        if (rainLevel > 0.15f) {
            String biome = biomeId == null ? "" : biomeId.toLowerCase(Locale.ROOT);
            if (biome.contains("snow") || biome.contains("ice") || biome.contains("frozen")
                    || biome.contains("peaks") || biome.contains("jagged") || biome.contains("tundra")
                    || biome.endsWith(":grove") || biome.equals("grove")) {
                return SNOW;
            }
            return RAIN;
        }
        return CLEAR;
    }

    public WeatherMode resolveEffective(float rainLevel, float thunderLevel, String biomeId) {
        return this == AUTO ? inferFromCapture(rainLevel, thunderLevel, biomeId) : this;
    }

    public WeatherMode nextDial(float currentRainLevel) {
        return nextDial(currentRainLevel, 0.0f, "");
    }

    public WeatherMode nextDial(float currentRainLevel, float currentThunderLevel, String biomeId) {
        return stepDial(currentRainLevel, currentThunderLevel, biomeId, 1);
    }

    public WeatherMode prevDial(float currentRainLevel, float currentThunderLevel, String biomeId) {
        return stepDial(currentRainLevel, currentThunderLevel, biomeId, -1);
    }

    private WeatherMode stepDial(float currentRainLevel, float currentThunderLevel, String biomeId, int delta) {
        WeatherMode base = resolveEffective(currentRainLevel, currentThunderLevel, biomeId);
        int idx = 0;
        for (int i = 0; i < DIAL_ORDER.length; i++) {
            if (DIAL_ORDER[i] == base) {
                idx = i;
                break;
            }
        }
        return DIAL_ORDER[Math.floorMod(idx + delta, DIAL_ORDER.length)];
    }

    public float targetRainLevel(float fallbackCapturedRain) {
        return switch (this) {
            case CLEAR, FOG, SANDSTORM, PETAL_SHOWER -> 0.0f;
            case OVERCAST -> 0.62f;
            case RAIN -> 0.65f;
            case SNOW -> 0.75f;
            case THUNDER, BLIZZARD -> 1.0f;
            case AUTO -> fallbackCapturedRain;
        };
    }

    public float targetThunderLevel(float fallbackCapturedThunder) {
        return switch (this) {
            case THUNDER -> 1.0f;
            case BLIZZARD -> 0.55f;
            case SANDSTORM -> 0.25f;
            case AUTO -> fallbackCapturedThunder;
            default -> 0.0f;
        };
    }

    public boolean forcesRain() {
        return this == RAIN || this == THUNDER;
    }

    public boolean forcesSnow() {
        return this == SNOW || this == BLIZZARD;
    }

    public boolean suppressesPrecipitation() {
        return this == CLEAR || this == OVERCAST || this == FOG || this == SANDSTORM || this == PETAL_SHOWER;
    }

    public boolean hasLightning() {
        return this == THUNDER;
    }

    public static WeatherMode byName(String name) {
        if (name == null || name.isBlank()) {
            return AUTO;
        }
        String norm = name.trim().toLowerCase(Locale.ROOT);
        for (WeatherMode value : values()) {
            if (value.id.equals(norm)) {
                return value;
            }
        }
        return AUTO;
    }
}
