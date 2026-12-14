package com.framebound.client;

import com.framebound.network.ModPayloads;
import com.framebound.world.VisualSpectacleMath;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Client-side timeline state for all 5 shader-safe visual spectacle packs:
 * - Painting enter/return FOV & HUD developing-frame/clockwork transitions
 * - Mechanical shutter opening blades + camera pitch micro-kick
 * - Wall-frame golden liquid ripples
 * - World-space camera scanning waves (deferred cleanly until panorama capture completes)
 * - World-space living-creature viewfinder summoning circles
 */
public final class FrameboundVfxClient {
    private static final int ENTER_DURATION_TICKS = 24;
    private static final int RETURN_DURATION_TICKS = 22;
    private static final int SHUTTER_DURATION_TICKS = 10;
    private static final int RIPPLE_DURATION_TICKS = 28;
    private static final int WAVE_DURATION_TICKS = 28;
    private static final int SUMMON_DURATION_TICKS = 32;

    private static int enterElapsed = -1;
    private static float enterIntensity = 1.0f;
    private static int enterAccentRgb = 0xF5D27A;

    private static int returnElapsed = -1;
    private static int returnAccentRgb = 0xF2C96E;

    private static int shutterElapsed = -1;

    private static final Map<Integer, FrameRipple> FRAME_RIPPLES = new HashMap<>();
    private static final List<CaptureWave> ACTIVE_WAVES = new ArrayList<>();
    private static final List<ModPayloads.VisualEffectPayload> DEFERRED_WAVES = new ArrayList<>();
    private static final List<CreatureSummon> ACTIVE_SUMMONS = new ArrayList<>();

    public static final class FrameRipple {
        public final int entityId;
        public final int accentRgb;
        public int elapsedTicks;

        FrameRipple(int entityId, int accentRgb) {
            this.entityId = entityId;
            this.accentRgb = accentRgb;
            this.elapsedTicks = 0;
        }
    }

    public static final class CaptureWave {
        public final double x;
        public final double y;
        public final double z;
        public final float yaw;
        public final float maxRange;
        public final float horizontalAngle;
        public final int focusedEntityId;
        public final int accentRgb;
        public int elapsedTicks;

        CaptureWave(
                double x, double y, double z,
                float yaw, float maxRange, float horizontalAngle,
                int focusedEntityId, int accentRgb
        ) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.yaw = yaw;
            this.maxRange = maxRange;
            this.horizontalAngle = horizontalAngle;
            this.focusedEntityId = focusedEntityId;
            this.accentRgb = accentRgb;
            this.elapsedTicks = 0;
        }
    }

    public static final class CreatureSummon {
        public final double x;
        public final double y;
        public final double z;
        public final float yaw;
        public final float bbWidth;
        public final float bbHeight;
        public final int entityId;
        public final int accentRgb;
        public int elapsedTicks;

        CreatureSummon(
                double x, double y, double z,
                float yaw, float bbWidth, float bbHeight,
                int entityId, int accentRgb
        ) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.yaw = yaw;
            this.bbWidth = bbWidth;
            this.bbHeight = bbHeight;
            this.entityId = entityId;
            this.accentRgb = accentRgb;
            this.elapsedTicks = 0;
        }
    }

    private FrameboundVfxClient() {
    }

    public static void reset() {
        enterElapsed = -1;
        enterIntensity = 1.0f;
        enterAccentRgb = 0xF5D27A;
        returnElapsed = -1;
        returnAccentRgb = 0xF2C96E;
        shutterElapsed = -1;
        FRAME_RIPPLES.clear();
        ACTIVE_WAVES.clear();
        DEFERRED_WAVES.clear();
        ACTIVE_SUMMONS.clear();
    }

    public static void onVisualEffect(ModPayloads.VisualEffectPayload payload) {
        if (payload == null || payload.kind() == null) {
            return;
        }
        switch (payload.kind()) {
            case ENTER_PAINTING -> {
                if (PhotoEntryTransitionClient.confirm(false) || TravelClient.onTravel(false)) return;
                returnElapsed = -1;
                enterElapsed = 0;
                enterIntensity = Math.max(0.25f, Math.min(1.0f, payload.param1()));
                enterAccentRgb = payload.accentRgb() != 0 ? (payload.accentRgb() & 0xFFFFFF) : 0xF5D27A;
            }
            case RETURN_ORIGIN -> {
                if (PhotoEntryTransitionClient.confirm(true) || TravelClient.onTravel(true)) return;
                enterElapsed = -1;
                returnElapsed = 0;
                returnAccentRgb = payload.accentRgb() != 0 ? (payload.accentRgb() & 0xFFFFFF) : 0xF2C96E;
            }
            case FRAME_RIPPLE -> {
                if (payload.entityId() >= 0) {
                    if (FRAME_RIPPLES.size() >= 16) {
                        FRAME_RIPPLES.clear();
                    }
                    FRAME_RIPPLES.put(payload.entityId(), new FrameRipple(
                            payload.entityId(),
                            payload.accentRgb() != 0 ? (payload.accentRgb() & 0xFFFFFF) : 0xFFD97D
                    ));
                }
            }
            case CAPTURE_WAVE -> {
                // Capture scan waves disabled
            }
            case CREATURE_SUMMON -> {
                if (ACTIVE_SUMMONS.size() >= 12) {
                    ACTIVE_SUMMONS.remove(0);
                }
                int rgb = payload.accentRgb() != 0 ? (payload.accentRgb() & 0xFFFFFF) : 0x6BF0AA;
                ACTIVE_SUMMONS.add(new CreatureSummon(
                        payload.x(), payload.y(), payload.z(),
                        payload.yaw(),
                        Math.max(0.5f, payload.param1()),
                        Math.max(0.6f, payload.param2()),
                        payload.entityId(),
                        rgb
                ));
                spawnSummonBurstParticles(payload.x(), payload.y(), payload.z());
            }
        }
    }

    public static void onPanoramaCaptureFinished() {
        shutterElapsed = 0;
        if (!DEFERRED_WAVES.isEmpty()) {
            for (ModPayloads.VisualEffectPayload pending : DEFERRED_WAVES) {
                activateCaptureWave(pending);
            }
            DEFERRED_WAVES.clear();
        }
    }

    public static void triggerLocalShutterOpen() {
        shutterElapsed = 0;
    }

    private static void activateCaptureWave(ModPayloads.VisualEffectPayload payload) {
        if (ACTIVE_WAVES.size() >= 8) {
            ACTIVE_WAVES.remove(0);
        }
        ACTIVE_WAVES.add(new CaptureWave(
                payload.x(), payload.y(), payload.z(),
                payload.yaw(),
                payload.param1() > 1.0f ? payload.param1() : 32.0f,
                payload.param2() > 1.0f ? payload.param2() : 90.0f,
                payload.entityId(),
                payload.accentRgb() != 0 ? (payload.accentRgb() & 0xFFFFFF) : 0xF5D27A
        ));
    }

    private static void spawnSummonBurstParticles(double x, double y, double z) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        int count = 14;
        for (int i = 0; i < count; i++) {
            double angle = (i / (double) count) * Math.PI * 2.0;
            double cos = Math.cos(angle);
            double sin = Math.sin(angle);
            mc.level.addParticle(
                    ParticleTypes.END_ROD,
                    x + cos * 0.45,
                    y + 0.15,
                    z + sin * 0.45,
                    cos * 0.065,
                    0.045,
                    sin * 0.065
            );
            if ((i & 1) == 0) {
                mc.level.addParticle(
                        ParticleTypes.ENCHANT,
                        x + cos * 0.75,
                        y + 0.9,
                        z + sin * 0.75,
                        -cos * 0.04,
                        0.06,
                        -sin * 0.04
                );
            }
        }
    }

    public static void tick(Minecraft mc) {
        if (mc != null && mc.isPaused()) {
            return;
        }
        if (enterElapsed >= 0) {
            enterElapsed++;
            if (enterElapsed >= ENTER_DURATION_TICKS) {
                enterElapsed = -1;
            }
        }
        if (returnElapsed >= 0) {
            returnElapsed++;
            if (returnElapsed >= RETURN_DURATION_TICKS) {
                returnElapsed = -1;
            }
        }
        if (shutterElapsed >= 0) {
            shutterElapsed++;
            if (shutterElapsed >= SHUTTER_DURATION_TICKS) {
                shutterElapsed = -1;
            }
        }

        Iterator<Map.Entry<Integer, FrameRipple>> rippleIt = FRAME_RIPPLES.entrySet().iterator();
        while (rippleIt.hasNext()) {
            FrameRipple ripple = rippleIt.next().getValue();
            ripple.elapsedTicks++;
            if (ripple.elapsedTicks >= RIPPLE_DURATION_TICKS) {
                rippleIt.remove();
            }
        }

        Iterator<CaptureWave> waveIt = ACTIVE_WAVES.iterator();
        while (waveIt.hasNext()) {
            CaptureWave wave = waveIt.next();
            wave.elapsedTicks++;
            if (wave.elapsedTicks >= WAVE_DURATION_TICKS) {
                waveIt.remove();
            }
        }

        Iterator<CreatureSummon> summonIt = ACTIVE_SUMMONS.iterator();
        while (summonIt.hasNext()) {
            CreatureSummon summon = summonIt.next();
            summon.elapsedTicks++;
            if (summon.elapsedTicks >= SUMMON_DURATION_TICKS) {
                summonIt.remove();
            }
        }
    }

    public static float getTransitionFovMultiplier(float partialTick) {
        if (TravelClient.playing()) return TravelClient.fov();
        float pt = Mth.clamp(partialTick, 0.0f, 1.0f);
        if (enterElapsed >= 0) {
            float p = (enterElapsed + pt) / (float) ENTER_DURATION_TICKS;
            return VisualSpectacleMath.sampleEnterTransition(p, enterIntensity).fovMultiplier();
        }
        if (returnElapsed >= 0) {
            float p = (returnElapsed + pt) / (float) RETURN_DURATION_TICKS;
            return VisualSpectacleMath.sampleReturnTransition(p).fovMultiplier();
        }
        return 1.0f;
    }

    public static float getShutterPitchKick(float partialTick) {
        if (shutterElapsed < 0) {
            return 0.0f;
        }
        float p = (shutterElapsed + Mth.clamp(partialTick, 0.0f, 1.0f)) / (float) SHUTTER_DURATION_TICKS;
        return VisualSpectacleMath.sampleShutterKick(p).pitchKickDeg();
    }

    public static float getFrameRippleProgress(int entityId, float partialTick) {
        FrameRipple ripple = FRAME_RIPPLES.get(entityId);
        if (ripple == null) {
            return -1.0f;
        }
        return Mth.clamp((ripple.elapsedTicks + Mth.clamp(partialTick, 0.0f, 1.0f)) / (float) RIPPLE_DURATION_TICKS,
                0.0f, 1.0f);
    }

    public static int getFrameRippleAccent(int entityId) {
        FrameRipple ripple = FRAME_RIPPLES.get(entityId);
        return ripple != null ? ripple.accentRgb : 0xFFD97D;
    }

    public static List<CaptureWave> getActiveWaves() {
        return ACTIVE_WAVES;
    }

    public static List<CreatureSummon> getActiveSummons() {
        return ACTIVE_SUMMONS;
    }

    public static float getWaveDurationTicks() {
        return WAVE_DURATION_TICKS;
    }

    public static float getSummonDurationTicks() {
        return SUMMON_DURATION_TICKS;
    }

    public static void renderHudTransitions(GuiGraphicsExtractor graphics, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();
        float pt = Mth.clamp(partialTick, 0.0f, 1.0f);

        // 1. Brief exposure flash. PhotoShotHud draws the mechanical iris.
        if (shutterElapsed >= 0) {
            float p = Mth.clamp((shutterElapsed + pt) / (float) SHUTTER_DURATION_TICKS, 0.0f, 1.0f);
            VisualSpectacleMath.ShutterSample shutter = VisualSpectacleMath.sampleShutterKick(p);
            if (shutter.flashAlpha() > 0.01f) {
                int a = Math.min(220, (int) (shutter.flashAlpha() * 100));
                graphics.fill(0, 0, sw, sh, (a << 24) | 0xFFF4D9);
            }
        }

        // Gentle tint for server-initiated crossings with no local approach.
        if (enterElapsed>=0 || returnElapsed>=0) {
            float t=enterElapsed>=0 ? (enterElapsed+pt)/ENTER_DURATION_TICKS : (returnElapsed+pt)/RETURN_DURATION_TICKS;
            int opacity=(int)(36*Math.sin(Math.PI*Mth.clamp(t,0,1)));
            graphics.fill(0,0,sw,sh,(opacity<<24)|0x6A4830);
        }
    }
}
