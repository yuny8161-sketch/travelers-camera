package com.framebound;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MemoryAmbientProfileTest {
    @Test
    void selectsBiomeDayNightAndRainSoundscapes() {
        var beachDay = MemoryAmbientProfile.selectFor("minecraft:beach", 6000L, 0.0f);
        assertEquals(MemoryAmbientProfile.BEACH, beachDay.primary());
        assertNull(beachDay.overlay());

        var beachNight = MemoryAmbientProfile.selectFor("minecraft:ocean", 18000L, 0.0f);
        assertEquals(MemoryAmbientProfile.BEACH, beachNight.primary());
        assertEquals(MemoryAmbientProfile.NIGHT_CRICKETS, beachNight.overlay());

        var snowMountain = MemoryAmbientProfile.selectFor("minecraft:jagged_peaks", 6000L, 1.0f);
        assertEquals(MemoryAmbientProfile.SNOW_MOUNTAIN, snowMountain.primary());
        assertNull(snowMountain.overlay());

        var jungleRain = MemoryAmbientProfile.selectFor("minecraft:bamboo_jungle", 6000L, 0.8f);
        assertEquals(MemoryAmbientProfile.JUNGLE, jungleRain.primary());
        assertEquals(MemoryAmbientProfile.RAIN_CALM, jungleRain.overlay());
        assertTrue(jungleRain.overlayVolume() > 0.10f);

        var forestNight = MemoryAmbientProfile.selectFor("minecraft:cherry_grove", 18000L, 0.0f);
        assertEquals(MemoryAmbientProfile.NIGHT_CRICKETS, forestNight.primary());
        assertNull(forestNight.overlay());

        var desertDay = MemoryAmbientProfile.selectFor("minecraft:desert", 6000L, 1.0f);
        assertEquals(MemoryAmbientProfile.DESERT, desertDay.primary());
        assertNull(desertDay.overlay());
    }
}
