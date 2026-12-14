package com.framebound.world;

import com.framebound.WeatherMode;
import com.framebound.network.MemoryAtmospherePayload;

import java.util.Locale;

/**
 * Pure deterministic math and classification helpers for Framebound's shader-safe visual spectacles:
 * painting enter/exit cinematic curves, mechanical shutter dynamics, capture scan waves,
 * high-altitude aurora visibility & palettes, bridge Time-Veil midpoints, wall frame proximity glow,
 * and distant biome ambience classification.
 */
public final class VisualSpectacleMath {
    private VisualSpectacleMath() {
    }

    public record TransitionSample(
            float fovMultiplier,
            float flashAlpha,
            float frameBorderAlpha,
            float frameExpand01,
            float irisRingAlpha,
            float irisRadius01
    ) {
    }

    public record ShutterSample(
            float bladeClosure01,
            float flashAlpha,
            float pitchKickDeg
    ) {
    }

    public record BridgeVeilPlacement(
            double midX,
            double midY,
            double midZ,
            boolean alongZ,
            boolean hasAtmosphereShift,
            int leftRgb,
            int rightRgb
    ) {
    }

    public enum DistantAmbienceKind {
        NONE,
        CHERRY_PETALS,
        FIREFLIES,
        NETHER_EMBERS,
        SNOW_SPARKLE,
        END_STARDUST
    }

    public static TransitionSample sampleEnterTransition(float progress01, float intensity) {
        float p = clamp01(progress01);
        float scale = Math.max(0.25f, Math.min(1.0f, intensity));

        // FOV eases out from zoomed-in (0.78 at full intensity) back to 1.0 over 0..0.72
        float fovT = clamp01(p / 0.72f);
        float easeFov = 1.0f - (float) Math.pow(1.0f - fovT, 3.0);
        float startFov = 1.0f - 0.22f * scale;
        float fovMultiplier = startFov + (1.0f - startFov) * easeFov;

        // Warm golden flash peaks quickly around 0.10 then decays smoothly by 0.58
        float flashAlpha;
        if (p < 0.10f) {
            flashAlpha = (p / 0.10f) * 0.72f * scale;
        } else if (p < 0.58f) {
            float decay = (p - 0.10f) / 0.48f;
            flashAlpha = (float) Math.pow(1.0f - decay, 2.2) * 0.72f * scale;
        } else {
            flashAlpha = 0.0f;
        }

        // Expanding golden picture-frame border (0..0.85)
        float frameBorderAlpha;
        if (p >= 0.85f) {
            frameBorderAlpha = 0.0f;
        } else if (p < 0.22f) {
            frameBorderAlpha = (p / 0.22f) * 0.88f * scale;
        } else {
            float fade = (p - 0.22f) / 0.63f;
            frameBorderAlpha = (float) Math.pow(1.0f - fade, 1.45) * 0.88f * scale;
        }

        float expandT = clamp01(p / 0.85f);
        float easeExpand = 1.0f - (float) Math.pow(1.0f - expandT, 2.0);
        float frameExpand01 = 0.42f + (1.02f - 0.42f) * easeExpand;

        return new TransitionSample(fovMultiplier, flashAlpha, frameBorderAlpha, frameExpand01, 0.0f, 1.0f);
    }

    public static TransitionSample sampleReturnTransition(float progress01) {
        float p = clamp01(progress01);

        // FOV pulls back cleanly from 1.16 -> 1.0 over 0..0.75
        float fovT = clamp01(p / 0.75f);
        float easeFov = 1.0f - (float) Math.pow(1.0f - fovT, 3.0);
        float fovMultiplier = 1.16f - 0.16f * easeFov;

        // Warm brass flash peaking 0.62 at 0.12
        float flashAlpha;
        if (p < 0.12f) {
            flashAlpha = (p / 0.12f) * 0.62f;
        } else if (p < 0.60f) {
            float decay = (p - 0.12f) / 0.48f;
            flashAlpha = (float) Math.pow(1.0f - decay, 2.0) * 0.62f;
        } else {
            flashAlpha = 0.0f;
        }

        float frameBorderAlpha = p >= 0.80f ? 0.0f
                : (p < 0.18f ? (p / 0.18f) * 0.65f : (1.0f - (p - 0.18f) / 0.62f) * 0.65f);

        float frameExpand01;
        if (p < 0.35f) {
            frameExpand01 = 1.0f - 0.28f * (p / 0.35f);
        } else if (p < 0.85f) {
            frameExpand01 = 0.72f + 0.33f * ((p - 0.35f) / 0.50f);
        } else {
            frameExpand01 = 1.05f;
        }

        // Brass clockwork rewind ring peaks 0.80 at 0.18 and fades by 0.78
        float irisRingAlpha;
        if (p < 0.18f) {
            irisRingAlpha = (p / 0.18f) * 0.80f;
        } else if (p < 0.78f) {
            float decay = (p - 0.18f) / 0.60f;
            irisRingAlpha = (1.0f - decay) * (1.0f - decay) * 0.80f;
        } else {
            irisRingAlpha = 0.0f;
        }

        float irisRadius01;
        if (p < 0.35f) {
            float t = p / 0.35f;
            irisRadius01 = 0.95f - (0.95f - 0.30f) * (1.0f - (1.0f - t) * (1.0f - t));
        } else if (p < 0.85f) {
            float t = (p - 0.35f) / 0.50f;
            irisRadius01 = 0.30f + (1.05f - 0.30f) * (1.0f - (float) Math.pow(1.0f - t, 2.0));
        } else {
            irisRadius01 = 1.05f;
        }

        return new TransitionSample(fovMultiplier, flashAlpha, frameBorderAlpha, frameExpand01, irisRingAlpha, irisRadius01);
    }

    public static ShutterSample sampleShutterKick(float progress01) {
        float p = clamp01(progress01);

        float bladeClosure01;
        if (p >= 0.55f) {
            bladeClosure01 = 0.0f;
        } else {
            float t = p / 0.55f;
            float opened = 1.0f - (float) Math.pow(1.0f - t, 3.0);
            bladeClosure01 = 1.0f - opened;
        }

        float flashAlpha;
        if (p >= 0.72f) {
            flashAlpha = 0.0f;
        } else {
            float decay = p / 0.72f;
            flashAlpha = 0.78f * (1.0f - decay) * (1.0f - decay);
        }

        float pitchKickDeg;
        if (p >= 0.55f) {
            pitchKickDeg = 0.0f;
        } else {
            float kickT = Math.min(1.0f, p / 0.45f);
            float damp = 1.0f - Math.min(1.0f, p / 0.55f);
            pitchKickDeg = -1.35f * (float) Math.sin(Math.PI * kickT) * damp;
        }

        return new ShutterSample(bladeClosure01, flashAlpha, pitchKickDeg);
    }

    public static float scanWaveRadius(float progress01, float maxRange) {
        float p = clamp01(progress01);
        float cap = Math.max(6.0f, Math.min(maxRange, 72.0f));
        float ease = 1.0f - (1.0f - p) * (1.0f - p);
        return 1.5f + (cap - 1.5f) * ease;
    }

    public static float scanWaveAlpha(float progress01) {
        float p = clamp01(progress01);
        if (p < 0.12f) {
            return p / 0.12f;
        }
        if (p <= 0.70f) {
            return 1.0f;
        }
        float fade = (p - 0.70f) / 0.30f;
        return 1.0f - fade * fade;
    }

    public static float auroraIntensity(String biomeId, long dayTime, WeatherMode weatherMode) {
        if (MemoryEdgeDecorator.isNetherBiome(biomeId) || MemoryEdgeDecorator.isEndBiome(biomeId)) {
            return 0.0f;
        }
        if (weatherMode == WeatherMode.SANDSTORM
                || weatherMode == WeatherMode.BLIZZARD
                || weatherMode == WeatherMode.THUNDER) {
            return 0.0f;
        }

        String lower = biomeId == null ? "" : biomeId.toLowerCase(Locale.ROOT);
        boolean coldOrAlpine = lower.contains("snow")
                || lower.contains("ice")
                || lower.contains("frozen")
                || lower.contains("peaks")
                || lower.contains("taiga")
                || lower.contains("grove")
                || lower.contains("jagged")
                || lower.contains("windswept");
        boolean scenicOpen = coldOrAlpine
                || lower.contains("ocean")
                || lower.contains("mountain")
                || lower.contains("meadow")
                || lower.contains("cherry");

        long tod = Math.floorMod(dayTime, 24000L);
        if (tod >= 13200L && tod <= 22800L) {
            float edge = 1.0f;
            if (tod < 13800L) {
                edge = (tod - 13200L) / 600.0f;
            } else if (tod > 22200L) {
                edge = (22800L - tod) / 600.0f;
            }
            float peak = scenicOpen ? 1.0f : 0.68f;
            return clamp01(edge) * peak;
        }

        if (coldOrAlpine) {
            if (tod >= 12200L && tod < 13200L) {
                return ((tod - 12200L) / 1000.0f) * 0.45f;
            }
            if (tod > 22800L) {
                return (1.0f - ((tod - 22800L) / 2000.0f)) * 0.45f;
            }
            if (tod < 800L) {
                return (1.0f - ((tod + 1200L) / 2000.0f)) * 0.45f;
            }
        }
        return 0.0f;
    }

    public static boolean shouldShowAurora(String biomeId, long dayTime, WeatherMode weatherMode) {
        return auroraIntensity(biomeId, dayTime, weatherMode) > 0.02f;
    }

    public static float[] auroraPaletteRgb(String biomeId, float ribbonPos01, float timeSec) {
        float pos = clamp01(ribbonPos01);
        float phase = (float) (0.5 + 0.5 * Math.sin(pos * Math.PI * 2.0 + timeSec * 0.45));
        String lower = biomeId == null ? "" : biomeId.toLowerCase(Locale.ROOT);
        if (lower.contains("cherry")) {
            // Soft cherry night aurora: rose -> aqua -> violet
            float r = lerp3(phase, 0.92f, 0.42f, 0.72f);
            float g = lerp3(phase, 0.48f, 0.86f, 0.46f);
            float b = lerp3(phase, 0.76f, 0.94f, 0.96f);
            return new float[]{r, g, b};
        }
        // Classic emerald-teal -> aqua-cyan -> violet aurora
        float r = lerp3(phase, 0.18f, 0.22f, 0.66f);
        float g = lerp3(phase, 0.92f, 0.78f, 0.42f);
        float b = lerp3(phase, 0.72f, 0.96f, 0.96f);
        return new float[]{r, g, b};
    }

    public static BridgeVeilPlacement computeBridgeVeil(MemoryAtmospherePayload.BridgeTransitionInfo bridge) {
        if (bridge == null || !bridge.present()) {
            return null;
        }
        boolean dogleg = bridge.startCross() != bridge.endCross();
        double primaryMid = dogleg
                ? (bridge.midPrimary() + 0.5)
                : (bridge.startX() + bridge.endX() + 1.0) * 0.5;
        double crossMid = (bridge.startCross() + bridge.endCross()) * 0.5 + 0.5;
        double midX = bridge.alongZ() ? crossMid : primaryMid;
        double midZ = bridge.alongZ() ? primaryMid : crossMid;
        double midY = (bridge.minY() + bridge.maxY()) * 0.5;

        long diff = circularDayTimeDiff(bridge.leftDayTime(), bridge.rightDayTime());
        WeatherMode leftMode = bridge.leftWeatherMode() != null ? bridge.leftWeatherMode() : WeatherMode.AUTO;
        WeatherMode rightMode = bridge.rightWeatherMode() != null ? bridge.rightWeatherMode() : WeatherMode.AUTO;
        boolean shift = diff > 600L
                || leftMode != rightMode
                || Math.abs(bridge.leftRainLevel() - bridge.rightRainLevel()) > 0.25f;

        int leftRgb = atmosphereAccentRgb(bridge.leftDayTime(), leftMode);
        int rightRgb = atmosphereAccentRgb(bridge.rightDayTime(), rightMode);
        return new BridgeVeilPlacement(midX, midY, midZ, bridge.alongZ(), shift, leftRgb, rightRgb);
    }

    public static int atmosphereAccentRgb(long dayTime, WeatherMode mode) {
        if (mode != null) {
            switch (mode) {
                case SNOW, BLIZZARD -> {
                    return 0x8CD8FF;
                }
                case RAIN, THUNDER, FOG, OVERCAST -> {
                    return 0x6EC8D9;
                }
                case SANDSTORM -> {
                    return 0xE8B468;
                }
                case PETAL_SHOWER -> {
                    return 0xF7A8C8;
                }
                default -> {
                }
            }
        }
        long tod = Math.floorMod(dayTime, 24000L);
        if (tod > 13800L && tod < 22500L) {
            return 0x7A8BFF; // indigo starlight
        }
        if ((tod >= 11800L && tod <= 13800L) || tod >= 22500L || tod < 1200L) {
            return 0xF59F5B; // dawn/sunset amber coral
        }
        return 0xF6D982; // sunlit warm gold
    }

    public static long circularDayTimeDiff(long a, long b) {
        long ta = Math.floorMod(a, 24000L);
        long tb = Math.floorMod(b, 24000L);
        long d = Math.abs(ta - tb);
        return Math.min(d, 24000L - d);
    }

    public static float frameProximityGlow(double distSq, boolean portalView, boolean trackPlayers) {
        if (distSq >= 110.25 || Double.isNaN(distSq)) { // 10.5^2
            return 0.0f;
        }
        double dist = Math.sqrt(Math.max(0.0, distSq));
        float t;
        if (dist <= 2.5) {
            t = 1.0f;
        } else {
            t = (float) ((10.5 - dist) / 8.0);
        }
        float smooth = t * t * (3.0f - 2.0f * t);
        float weight = trackPlayers ? 0.86f : (portalView ? 0.78f : 0.38f);
        return clamp01(smooth * weight);
    }

    public static DistantAmbienceKind classifyDistantAmbience(String biomeId, long dayTime, WeatherMode weatherMode) {
        if (weatherMode == WeatherMode.BLIZZARD
                || weatherMode == WeatherMode.SANDSTORM
                || weatherMode == WeatherMode.PETAL_SHOWER) {
            return DistantAmbienceKind.NONE;
        }
        if (MemoryEdgeDecorator.isEndBiome(biomeId)) {
            return DistantAmbienceKind.END_STARDUST;
        }
        if (MemoryEdgeDecorator.isNetherBiome(biomeId)) {
            return DistantAmbienceKind.NETHER_EMBERS;
        }
        String lower = biomeId == null ? "" : biomeId.toLowerCase(Locale.ROOT);
        if (lower.contains("cherry")) {
            return DistantAmbienceKind.CHERRY_PETALS;
        }
        boolean coldBiome = lower.contains("snow")
                || lower.contains("ice")
                || lower.contains("frozen")
                || lower.contains("peaks")
                || lower.contains("grove")
                || lower.contains("jagged");
        boolean desertBiome = lower.contains("desert") || lower.contains("badlands");

        long tod = Math.floorMod(dayTime, 24000L);
        if (tod >= 13000L && tod <= 22800L && !coldBiome && !desertBiome) {
            return DistantAmbienceKind.FIREFLIES;
        }
        if (coldBiome && (weatherMode == null || !weatherMode.forcesRain())) {
            return DistantAmbienceKind.SNOW_SPARKLE;
        }
        return DistantAmbienceKind.NONE;
    }

    private static float lerp3(float t, float a, float b, float c) {
        if (t < 0.5f) {
            float u = t * 2.0f;
            return a + (b - a) * u;
        }
        float u = (t - 0.5f) * 2.0f;
        return b + (c - b) * u;
    }

    private static float clamp01(float v) {
        return Math.max(0.0f, Math.min(1.0f, v));
    }
}
