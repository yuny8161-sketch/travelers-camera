package com.framebound;

import java.util.Locale;

/**
 * Maps a memory painting's captured biome, time of day, and weather
 * to gentle ambient soundscape tracks.
 */
public enum MemoryAmbientProfile {
    BEACH("ambient.beach", 0.24f),
    SNOW_MOUNTAIN("ambient.arctic_wind", 0.19f),
    MOUNTAIN_WIND("ambient.wind", 0.18f),
    DESERT("ambient.desert_wind", 0.16f),
    JUNGLE("ambient.jungle", 0.22f),
    FOREST("ambient.forest", 0.20f),
    NIGHT_CRICKETS("ambient.crickets", 0.22f),
    RAIN_CALM("ambient.rain_calm", 0.20f);

    private final String soundId;
    private final float baseVolume;

    MemoryAmbientProfile(String soundId, float baseVolume) {
        this.soundId = soundId;
        this.baseVolume = baseVolume;
    }

    public String soundId() {
        return soundId;
    }

    public float baseVolume() {
        return baseVolume;
    }

    public record AmbientSelection(
            MemoryAmbientProfile primary,
            float primaryVolume,
            MemoryAmbientProfile overlay,
            float overlayVolume
    ) {
    }

    public static AmbientSelection selectFor(String biomeId, long dayTime, float rainLevel) {
        return selectFor(biomeId, dayTime, rainLevel, WeatherMode.AUTO);
    }

    public static AmbientSelection selectFor(
            String biomeId,
            long dayTime,
            float rainLevel,
            WeatherMode weatherMode
    ) {
        String biome = biomeId == null ? "" : biomeId.toLowerCase(Locale.ROOT);
        long tod = Math.floorMod(dayTime, 24000L);
        boolean isNight = tod > 13400L && tod < 22800L;
        WeatherMode effectiveWeather = weatherMode != null ? weatherMode : WeatherMode.AUTO;

        MemoryAmbientProfile biomeBase;
        if (biome.contains("cherry")) {
            biomeBase = FOREST;
        } else if (biome.contains("ocean") || biome.contains("beach") || biome.contains("river") || biome.contains("shore")) {
            biomeBase = BEACH;
        } else if (biome.contains("snow") || biome.contains("ice") || biome.contains("frozen")
                || biome.contains("peaks") || biome.endsWith(":grove") || biome.equals("grove")
                || biome.contains("jagged") || biome.contains("tundra")) {
            biomeBase = SNOW_MOUNTAIN;
        } else if (biome.contains("jungle") || biome.contains("bamboo") || biome.contains("swamp")
                || biome.contains("mangrove") || biome.contains("lush")) {
            biomeBase = JUNGLE;
        } else if (biome.contains("desert") || biome.contains("badlands") || biome.contains("mesa")
                || biome.contains("savanna")) {
            biomeBase = DESERT;
        } else if (biome.contains("forest") || biome.contains("birch")
                || biome.contains("taiga") || biome.contains("meadow") || biome.contains("flower")
                || biome.contains("plains")) {
            biomeBase = FOREST;
        } else {
            biomeBase = MOUNTAIN_WIND;
        }

        MemoryAmbientProfile primary = biomeBase;
        float primaryVol = biomeBase.baseVolume();
        MemoryAmbientProfile overlay = null;
        float overlayVol = 0.0f;

        boolean suppressCrickets = effectiveWeather == WeatherMode.RAIN
                || effectiveWeather == WeatherMode.THUNDER
                || effectiveWeather == WeatherMode.SNOW
                || effectiveWeather == WeatherMode.BLIZZARD
                || effectiveWeather == WeatherMode.SANDSTORM;

        if (isNight && !suppressCrickets) {
            if (biomeBase == FOREST || biomeBase == JUNGLE) {
                primary = NIGHT_CRICKETS;
                primaryVol = NIGHT_CRICKETS.baseVolume();
            } else if (biomeBase == BEACH && rainLevel <= 0.15f) {
                overlay = NIGHT_CRICKETS;
                overlayVol = 0.10f;
            }
        }

        switch (effectiveWeather) {
            case THUNDER -> {
                overlay = RAIN_CALM;
                overlayVol = RAIN_CALM.baseVolume();
            }
            case RAIN -> {
                float rainScale = rainLevel > 0.15f ? Math.max(0.45f, Math.min(1.0f, rainLevel)) : 0.78f;
                overlay = RAIN_CALM;
                overlayVol = RAIN_CALM.baseVolume() * rainScale;
            }
            case SNOW -> {
                if (primary != BEACH && primary != MOUNTAIN_WIND && primary != SNOW_MOUNTAIN) {
                    primary = SNOW_MOUNTAIN;
                    primaryVol = SNOW_MOUNTAIN.baseVolume();
                }
                if (overlay == NIGHT_CRICKETS) {
                    overlay = null;
                    overlayVol = 0.0f;
                }
            }
            case BLIZZARD -> {
                primary = SNOW_MOUNTAIN;
                primaryVol = SNOW_MOUNTAIN.baseVolume() * 1.25f;
                overlay = null;
                overlayVol = 0.0f;
            }
            case SANDSTORM -> {
                primary = DESERT;
                primaryVol = DESERT.baseVolume() * 1.30f;
                overlay = null;
                overlayVol = 0.0f;
            }
            case FOG -> {
                if (overlay == null && primary != MOUNTAIN_WIND && primary != SNOW_MOUNTAIN) {
                    overlay = MOUNTAIN_WIND;
                    overlayVol = 0.09f;
                }
            }
            case CLEAR, OVERCAST, PETAL_SHOWER -> {
                // Keep biome primary track without rain overlay
            }
            case AUTO -> {
                if (rainLevel > 0.15f && biomeBase != SNOW_MOUNTAIN && biomeBase != DESERT) {
                    float rainScale = Math.max(0.45f, Math.min(1.0f, rainLevel));
                    overlay = RAIN_CALM;
                    overlayVol = RAIN_CALM.baseVolume() * rainScale;
                }
            }
        }

        return new AmbientSelection(primary, primaryVol, overlay, overlayVol);
    }
}
