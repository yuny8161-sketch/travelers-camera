package com.framebound;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PhotoFilterAndEdgeTest {
    @Test
    void filmFiltersGradeRgbWithOpaqueAlphaAndExpectedMoods() {
        int r = 100;
        int g = 120;
        int b = 140;

        int raw = PhotoFilter.NONE.applyToRgb(r, g, b, 0f, 0f);
        assertEquals(0xFF000000 | (r << 16) | (g << 8) | b, raw);

        int warm = PhotoFilter.VINTAGE_WARM.applyToRgb(r, g, b, 0f, 0f);
        assertEquals(0xFF, (warm >>> 24) & 0xFF);
        assertTrue(((warm >>> 16) & 0xFF) > (warm & 0xFF), "Vintage warm should boost red over blue");

        int cool = PhotoFilter.FROST_COOL.applyToRgb(r, g, b, 0f, 0f);
        assertEquals(0xFF, (cool >>> 24) & 0xFF);
        assertTrue((cool & 0xFF) > ((cool >>> 16) & 0xFF), "Frost cool should emphasize blue channel");

        int ink = PhotoFilter.INK_WASH.applyToRgb(200, 100, 60, 0f, 0f);
        int inkR = (ink >>> 16) & 0xFF;
        int inkG = (ink >>> 8) & 0xFF;
        int inkB = ink & 0xFF;
        assertTrue(Math.abs(inkR - inkG) < 35 && Math.abs(inkG - inkB) < 35, "Ink wash should strongly desaturate");

        int sunset = PhotoFilter.SUNSET_GLOW.applyToRgb(r, g, b, 0f, 0f);
        assertTrue(((sunset >>> 16) & 0xFF) > (sunset & 0xFF), "Sunset glow should warm highlights");

        int abgrIn = 0xFF000000 | (b << 16) | (g << 8) | r;
        int abgrOut = PhotoFilter.VINTAGE_WARM.applyToAbgr(abgrIn, 0f, 0f);
        assertEquals(0xFF, (abgrOut >>> 24) & 0xFF);
    }

    @Test
    void cameraSettingsCodecSupportsAllStylesAndLegacyCloudRim() {
        CameraSettings modern = new CameraSettings(
                192, 32, 130, EdgeStyle.FLOATING_CLIFF, PhotoFilter.SUNSET_GLOW, false, true
        );
        JsonElement json = CameraSettings.CODEC.encodeStart(JsonOps.INSTANCE, modern).getOrThrow();
        CameraSettings decoded = CameraSettings.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(modern, decoded);
        assertTrue(decoded.cloudRim());
        assertTrue(decoded.circular());
        assertEquals(CameraSettings.CIRCLE_ANGLE, decoded.effectiveHorizontalAngle());

        JsonObject legacyOff = new JsonObject();
        legacyOff.addProperty("forward_range", 80);
        legacyOff.addProperty("core_radius", 24);
        legacyOff.addProperty("horizontal_angle", 90);
        legacyOff.addProperty("cloud_rim", false);
        CameraSettings legacyDecoded = CameraSettings.CODEC.parse(JsonOps.INSTANCE, legacyOff).getOrThrow();
        assertEquals(EdgeStyle.MINIMAL_MIST, legacyDecoded.edgeStyle());
        assertEquals(PhotoFilter.NONE, legacyDecoded.filter());
        assertFalse(legacyDecoded.cloudRim());
        assertFalse(legacyDecoded.circular());
    }

    @Test
    void timePresetWeatherDialAndAmbientOverridesWorkConsistent() {
        assertEquals(TimePreset.DAWN, TimePreset.fromDayTime(23200L));
        assertEquals(TimePreset.NOON, TimePreset.fromDayTime(23200L).next());
        assertEquals(TimePreset.SUNSET, TimePreset.NOON.next());
        assertEquals(TimePreset.NIGHT, TimePreset.SUNSET.next());
        assertEquals(TimePreset.DAWN, TimePreset.NIGHT.next());
        assertEquals(TimePreset.NIGHT, TimePreset.DAWN.prev());
        assertEquals(TimePreset.DAWN, TimePreset.NOON.prev());

        // Capture inference covers clear, rain, snowy biome snowfall, and thunder
        assertEquals(WeatherMode.CLEAR, WeatherMode.inferFromCapture(0.0f, 0.0f, "minecraft:plains"));
        assertEquals(WeatherMode.RAIN, WeatherMode.inferFromCapture(0.8f, 0.0f, "minecraft:plains"));
        assertEquals(WeatherMode.SNOW, WeatherMode.inferFromCapture(0.8f, 0.0f, "minecraft:snowy_peaks"));
        assertEquals(WeatherMode.THUNDER, WeatherMode.inferFromCapture(1.0f, 0.9f, "minecraft:plains"));

        // Full 9-mode forward and reverse dial cycle (AUTO at 0.9f rain resolves to RAIN, next is THUNDER)
        assertEquals(WeatherMode.OVERCAST, WeatherMode.AUTO.nextDial(0.0f));
        assertEquals(WeatherMode.THUNDER, WeatherMode.AUTO.nextDial(0.9f));
        assertEquals(WeatherMode.OVERCAST, WeatherMode.CLEAR.nextDial(0.0f));
        assertEquals(WeatherMode.FOG, WeatherMode.OVERCAST.nextDial(0.0f));
        assertEquals(WeatherMode.RAIN, WeatherMode.FOG.nextDial(0.0f));
        assertEquals(WeatherMode.THUNDER, WeatherMode.RAIN.nextDial(0.0f));
        assertEquals(WeatherMode.SNOW, WeatherMode.THUNDER.nextDial(0.0f));
        assertEquals(WeatherMode.BLIZZARD, WeatherMode.SNOW.nextDial(0.0f));
        assertEquals(WeatherMode.SANDSTORM, WeatherMode.BLIZZARD.nextDial(0.0f));
        assertEquals(WeatherMode.PETAL_SHOWER, WeatherMode.SANDSTORM.nextDial(0.0f));
        assertEquals(WeatherMode.CLEAR, WeatherMode.PETAL_SHOWER.nextDial(0.0f));
        assertEquals(WeatherMode.PETAL_SHOWER, WeatherMode.CLEAR.prevDial(0.0f, 0.0f, "minecraft:plains"));
        assertEquals(WeatherMode.SANDSTORM, WeatherMode.PETAL_SHOWER.prevDial(0.0f, 0.0f, "minecraft:plains"));

        // Precipitation & sky-level semantics
        assertTrue(WeatherMode.OVERCAST.targetRainLevel(0.0f) > 0.5f);
        assertTrue(WeatherMode.OVERCAST.suppressesPrecipitation());
        assertFalse(WeatherMode.OVERCAST.forcesRain());

        assertEquals(1.0f, WeatherMode.THUNDER.targetThunderLevel(0.0f));
        assertTrue(WeatherMode.THUNDER.forcesRain());
        assertTrue(WeatherMode.THUNDER.hasLightning());

        assertEquals(1.0f, WeatherMode.BLIZZARD.targetRainLevel(0.0f));
        assertTrue(WeatherMode.BLIZZARD.forcesSnow());

        // Codec & byName round-trip for every WeatherMode
        for (WeatherMode mode : WeatherMode.values()) {
            JsonElement encoded = WeatherMode.CODEC.encodeStart(JsonOps.INSTANCE, mode).getOrThrow();
            assertEquals(mode, WeatherMode.CODEC.parse(JsonOps.INSTANCE, encoded).getOrThrow());
            assertEquals(mode, WeatherMode.byName(mode.getSerializedName()));
        }

        // Ambient soundscape overrides across full weather suite
        var forcedRain = MemoryAmbientProfile.selectFor("minecraft:desert", 6000L, 0.0f, WeatherMode.RAIN);
        assertEquals(MemoryAmbientProfile.RAIN_CALM, forcedRain.overlay());

        var forcedThunder = MemoryAmbientProfile.selectFor("minecraft:forest", 18000L, 0.0f, WeatherMode.THUNDER);
        assertEquals(MemoryAmbientProfile.RAIN_CALM, forcedThunder.overlay());
        assertEquals(MemoryAmbientProfile.FOREST, forcedThunder.primary());

        var forcedSnow = MemoryAmbientProfile.selectFor("minecraft:plains", 6000L, 0.9f, WeatherMode.SNOW);
        assertEquals(MemoryAmbientProfile.SNOW_MOUNTAIN, forcedSnow.primary());
        assertNull(forcedSnow.overlay());

        var forcedBlizzard = MemoryAmbientProfile.selectFor("minecraft:beach", 6000L, 0.0f, WeatherMode.BLIZZARD);
        assertEquals(MemoryAmbientProfile.SNOW_MOUNTAIN, forcedBlizzard.primary());
        assertTrue(forcedBlizzard.primaryVolume() > MemoryAmbientProfile.SNOW_MOUNTAIN.baseVolume());
        assertNull(forcedBlizzard.overlay());

        var forcedSandstorm = MemoryAmbientProfile.selectFor("minecraft:plains", 18000L, 0.0f, WeatherMode.SANDSTORM);
        assertEquals(MemoryAmbientProfile.DESERT, forcedSandstorm.primary());
        assertNull(forcedSandstorm.overlay());

        var forcedFog = MemoryAmbientProfile.selectFor("minecraft:plains", 6000L, 0.0f, WeatherMode.FOG);
        assertEquals(MemoryAmbientProfile.MOUNTAIN_WIND, forcedFog.overlay());

        var forcedOvercast = MemoryAmbientProfile.selectFor("minecraft:plains", 6000L, 0.8f, WeatherMode.OVERCAST);
        assertNull(forcedOvercast.overlay());

        var forcedPetal = MemoryAmbientProfile.selectFor("minecraft:cherry_grove", 6000L, 0.8f, WeatherMode.PETAL_SHOWER);
        assertNull(forcedPetal.overlay());

        var forcedClear = MemoryAmbientProfile.selectFor("minecraft:jungle", 6000L, 1.0f, WeatherMode.CLEAR);
        assertNull(forcedClear.overlay());
    }
}
