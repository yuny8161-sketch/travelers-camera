package com.framebound;

import com.framebound.network.MemoryAtmospherePayload;
import com.framebound.world.VisualSpectacleMath;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VisualSpectacleMathTest {
    @Test
    void enterTransitionZoomsInAndSettlesSmoothly() {
        VisualSpectacleMath.TransitionSample start = VisualSpectacleMath.sampleEnterTransition(0.0f, 1.0f);
        VisualSpectacleMath.TransitionSample peak = VisualSpectacleMath.sampleEnterTransition(0.10f, 1.0f);
        VisualSpectacleMath.TransitionSample end = VisualSpectacleMath.sampleEnterTransition(1.0f, 1.0f);

        assertEquals(0.78f, start.fovMultiplier(), 0.005f);
        assertEquals(0.72f, peak.flashAlpha(), 0.01f);
        assertTrue(peak.frameBorderAlpha() > 0.2f);
        assertEquals(1.0f, end.fovMultiplier(), 0.001f);
        assertEquals(0.0f, end.flashAlpha(), 0.001f);
        assertEquals(0.0f, end.frameBorderAlpha(), 0.001f);

        VisualSpectacleMath.TransitionSample softStart = VisualSpectacleMath.sampleEnterTransition(0.0f, 0.55f);
        assertTrue(softStart.fovMultiplier() > start.fovMultiplier());
    }

    @Test
    void returnTransitionContractsIrisAndPullsFovBack() {
        VisualSpectacleMath.TransitionSample start = VisualSpectacleMath.sampleReturnTransition(0.0f);
        VisualSpectacleMath.TransitionSample mid = VisualSpectacleMath.sampleReturnTransition(0.35f);
        VisualSpectacleMath.TransitionSample end = VisualSpectacleMath.sampleReturnTransition(1.0f);

        assertEquals(1.16f, start.fovMultiplier(), 0.005f);
        assertTrue(mid.irisRadius01() < 0.35f);
        assertTrue(mid.irisRingAlpha() > 0.3f);
        assertEquals(1.0f, end.fovMultiplier(), 0.001f);
        assertEquals(0.0f, end.irisRingAlpha(), 0.001f);
        assertEquals(0.0f, end.flashAlpha(), 0.001f);
    }

    @Test
    void shutterKickOpensBladesAndRestoresPitch() {
        VisualSpectacleMath.ShutterSample s0 = VisualSpectacleMath.sampleShutterKick(0.0f);
        VisualSpectacleMath.ShutterSample sMid = VisualSpectacleMath.sampleShutterKick(0.22f);
        VisualSpectacleMath.ShutterSample sDone = VisualSpectacleMath.sampleShutterKick(0.9f);

        assertEquals(1.0f, s0.bladeClosure01(), 0.001f);
        assertTrue(s0.flashAlpha() > 0.7f);
        assertTrue(sMid.pitchKickDeg() < -0.3f);
        assertEquals(0.0f, sDone.bladeClosure01(), 0.001f);
        assertEquals(0.0f, sDone.flashAlpha(), 0.001f);
        assertEquals(0.0f, sDone.pitchKickDeg(), 0.001f);
    }

    @Test
    void scanWaveRadiusCapsAndFadesGracefully() {
        assertEquals(1.5f, VisualSpectacleMath.scanWaveRadius(0.0f, 160.0f), 0.01f);
        assertEquals(72.0f, VisualSpectacleMath.scanWaveRadius(1.0f, 160.0f), 0.01f);
        assertEquals(24.0f, VisualSpectacleMath.scanWaveRadius(1.0f, 24.0f), 0.01f);
        assertEquals(0.0f, VisualSpectacleMath.scanWaveAlpha(0.0f), 0.001f);
        assertEquals(1.0f, VisualSpectacleMath.scanWaveAlpha(0.4f), 0.001f);
        assertEquals(0.0f, VisualSpectacleMath.scanWaveAlpha(1.0f), 0.001f);
    }

    @Test
    void auroraAppearsOnlyInClearOverworldNightOrColdTwilight() {
        assertFalse(VisualSpectacleMath.shouldShowAurora("minecraft:plains", 6000L, WeatherMode.AUTO));
        assertFalse(VisualSpectacleMath.shouldShowAurora("minecraft:nether_wastes", 18000L, WeatherMode.AUTO));
        assertFalse(VisualSpectacleMath.shouldShowAurora("minecraft:the_end", 18000L, WeatherMode.AUTO));
        assertFalse(VisualSpectacleMath.shouldShowAurora("minecraft:snowy_peaks", 18000L, WeatherMode.BLIZZARD));

        assertTrue(VisualSpectacleMath.shouldShowAurora("minecraft:snowy_taiga", 18000L, WeatherMode.CLEAR));
        assertTrue(VisualSpectacleMath.shouldShowAurora("minecraft:frozen_peaks", 12800L, WeatherMode.AUTO));
        float[] rgb = VisualSpectacleMath.auroraPaletteRgb("minecraft:snowy_taiga", 0.4f, 3.0f);
        assertEquals(3, rgb.length);
        assertTrue(rgb[0] >= 0f && rgb[1] <= 1f && rgb[2] >= 0f);
    }

    @Test
    void bridgeVeilDetectsShiftAndMidpoints() {
        assertNull(VisualSpectacleMath.computeBridgeVeil(null));
        assertNull(VisualSpectacleMath.computeBridgeVeil(MemoryAtmospherePayload.BridgeTransitionInfo.NONE));

        MemoryAtmospherePayload.BridgeTransitionInfo shifted = new MemoryAtmospherePayload.BridgeTransitionInfo(
                true, false, 100, 140, 120, 20, 20, 70, 70, 18, 22,
                6000L, 18000L, 0.0f, 0.0f, 0.0f, 0.0f,
                WeatherMode.CLEAR, WeatherMode.SNOW
        );
        VisualSpectacleMath.BridgeVeilPlacement veil = VisualSpectacleMath.computeBridgeVeil(shifted);
        assertNotNull(veil);
        assertEquals(120.5, veil.midX(), 0.01);
        assertEquals(20.5, veil.midZ(), 0.01);
        assertEquals(70.0, veil.midY(), 0.01);
        assertTrue(veil.hasAtmosphereShift());

        MemoryAtmospherePayload.BridgeTransitionInfo calm = new MemoryAtmospherePayload.BridgeTransitionInfo(
                true, true, 50, 90, 70, 10, 14, 65, 65, 50, 90,
                6000L, 6100L, 0.0f, 0.0f, 0.0f, 0.0f,
                WeatherMode.CLEAR, WeatherMode.CLEAR
        );
        VisualSpectacleMath.BridgeVeilPlacement calmVeil = VisualSpectacleMath.computeBridgeVeil(calm);
        assertNotNull(calmVeil);
        assertFalse(calmVeil.hasAtmosphereShift());
        assertEquals(70.5, calmVeil.midZ(), 0.01);
        assertEquals(12.5, calmVeil.midX(), 0.01);
    }

    @Test
    void frameProximityGlowAndDistantAmbienceBehavePredictably() {
        assertEquals(0.0f, VisualSpectacleMath.frameProximityGlow(120.0, true, false), 0.001f);
        float nearFlat = VisualSpectacleMath.frameProximityGlow(4.0, false, false);
        float nearPortal = VisualSpectacleMath.frameProximityGlow(4.0, true, false);
        float nearTrack = VisualSpectacleMath.frameProximityGlow(4.0, true, true);
        assertTrue(nearFlat > 0.2f && nearPortal > nearFlat && nearTrack > nearPortal);

        assertEquals(VisualSpectacleMath.DistantAmbienceKind.END_STARDUST,
                VisualSpectacleMath.classifyDistantAmbience("minecraft:the_end", 18000L, WeatherMode.AUTO));
        assertEquals(VisualSpectacleMath.DistantAmbienceKind.NETHER_EMBERS,
                VisualSpectacleMath.classifyDistantAmbience("minecraft:crimson_forest", 18000L, WeatherMode.AUTO));
        assertEquals(VisualSpectacleMath.DistantAmbienceKind.CHERRY_PETALS,
                VisualSpectacleMath.classifyDistantAmbience("minecraft:cherry_grove", 6000L, WeatherMode.AUTO));
        assertEquals(VisualSpectacleMath.DistantAmbienceKind.FIREFLIES,
                VisualSpectacleMath.classifyDistantAmbience("minecraft:forest", 18000L, WeatherMode.CLEAR));
        assertEquals(VisualSpectacleMath.DistantAmbienceKind.SNOW_SPARKLE,
                VisualSpectacleMath.classifyDistantAmbience("minecraft:snowy_plains", 6000L, WeatherMode.CLEAR));
        assertEquals(VisualSpectacleMath.DistantAmbienceKind.NONE,
                VisualSpectacleMath.classifyDistantAmbience("minecraft:plains", 6000L, WeatherMode.BLIZZARD));
    }
}
