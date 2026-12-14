package com.framebound.client;

import com.framebound.FrameboundMod;
import com.framebound.PhotoFilter;
import com.framebound.WeatherMode;
import com.framebound.network.MemoryAtmospherePayload;
import com.framebound.network.ReturnStatusPayload;
import com.framebound.world.BridgeAtmosphereMath;
import com.framebound.world.MemoryEdgeDecorator;
import com.framebound.world.MemorySnapshotBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.phys.Vec3;

import java.util.Locale;
import java.util.UUID;

public final class MemoryAtmosphereClient {
    private static MemoryAtmospherePayload atmosphere = MemoryAtmospherePayload.inactiveNoBanner();
    private static boolean hasReturnAnchor = false;
    private static String originSummary = "";

    private static String bannerTitle = "";
    private static int bannerTicks = 0;
    private static final int BANNER_TOTAL_TICKS = 80;

    private static double renderX = 0.0;
    private static double renderY = 0.0;
    private static double renderZ = 0.0;
    private static boolean hasRenderPos = false;
    private static long smoothDayTime = 6000L;
    private static float smoothRainLevel = 0.0f;
    private static float smoothThunderLevel = 0.0f;
    private static boolean smoothInitialized = false;

    private static final DimensionSpecialEffects NETHER_EFFECTS = new DimensionSpecialEffects.NetherEffects();
    private static final DimensionSpecialEffects END_EFFECTS = new DimensionSpecialEffects.EndEffects();

    private static DimensionType cachedBaseDimensionType = null;
    private static DimensionType cachedEndDimensionType = null;
    private static DimensionType cachedNetherDimensionType = null;

    private static float targetBackdropR = 0.2f;
    private static float targetBackdropG = 0.031f;
    private static float targetBackdropB = 0.031f;
    private static float smoothBackdropR = 0.2f;
    private static float smoothBackdropG = 0.031f;
    private static float smoothBackdropB = 0.031f;
    private static boolean smoothBackdropActive = false;

    private MemoryAtmosphereClient() {
    }

    public static void updateRenderPosition(Vec3 pos) {
        if (pos != null) {
            renderX = pos.x;
            renderY = pos.y;
            renderZ = pos.z;
            hasRenderPos = true;
        }
    }

    public static void onAtmosphereSync(MemoryAtmospherePayload payload) {
        boolean prevActive = atmosphere.active();
        PhotoEntryTransitionClient.atmosphere(payload);
        atmosphere = payload;
        if (!prevActive || !payload.active() || !smoothInitialized) {
            smoothDayTime = payload.fixedDayTime();
            smoothRainLevel = payload.rainLevel();
            smoothThunderLevel = payload.thunderLevel();
            smoothInitialized = payload.active();
            smoothBackdropActive = false;
        }
        if (payload.active() && !isActiveNetherAtmosphere() && !isActiveEndAtmosphere()) {
            smoothBackdropActive = false;
        }
        if (payload.showBanner() && payload.title() != null && !payload.title().isBlank()) {
            bannerTitle = payload.title();
            bannerTicks = BANNER_TOTAL_TICKS;
        }
    }

    public static void onReturnStatusSync(ReturnStatusPayload payload) {
        hasReturnAnchor = payload.hasReturnAnchor();
        originSummary = payload.originSummary();
    }

    public static void tick() {
        if (bannerTicks > 0 && !PhotoEntryTransitionClient.active()) {
            bannerTicks--;
        }
        if (atmosphere.active() && smoothInitialized && activeBridgeForCurrentPos() == null) {
            smoothDayTime = BridgeAtmosphereMath.stepDayTimeToward(smoothDayTime, atmosphere.fixedDayTime(), 500L);
            smoothRainLevel = stepFloatToward(smoothRainLevel, atmosphere.rainLevel(), 0.05f);
            smoothThunderLevel = stepFloatToward(smoothThunderLevel, atmosphere.thunderLevel(), 0.05f);
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && shouldFreezeAtmosphere(mc.level) && isActiveNetherAtmosphere()) {
            Vec3 pos = mc.gameRenderer != null && mc.gameRenderer.getMainCamera() != null
                    ? mc.gameRenderer.getMainCamera().getPosition()
                    : (mc.player != null ? mc.player.position() : null);
            updateTargetBackdrop(mc.level, pos);
            if (smoothBackdropActive) {
                smoothBackdropR = stepFloatToward(smoothBackdropR, targetBackdropR, 0.025f);
                smoothBackdropG = stepFloatToward(smoothBackdropG, targetBackdropG, 0.025f);
                smoothBackdropB = stepFloatToward(smoothBackdropB, targetBackdropB, 0.025f);
            }
        } else if (!atmosphere.active()) {
            smoothBackdropActive = false;
        }
        MemoryAmbientSoundController.tick(mc);
        MemoryWeatherEffectsClient.tick(mc);
        MemoryClientLightSync.tick(mc);
        FrameboundVfxClient.tick(mc);
    }

    public static void reset() {
        atmosphere = MemoryAtmospherePayload.inactiveNoBanner();
        hasReturnAnchor = false;
        originSummary = "";
        bannerTitle = "";
        bannerTicks = 0;
        renderX = 0.0;
        renderY = 0.0;
        renderZ = 0.0;
        hasRenderPos = false;
        smoothDayTime = 6000L;
        smoothRainLevel = 0.0f;
        smoothThunderLevel = 0.0f;
        smoothInitialized = false;
        smoothBackdropActive = false;
        cachedBaseDimensionType = null;
        cachedEndDimensionType = null;
        cachedNetherDimensionType = null;
        MemoryAmbientSoundController.stopAll();
        MemoryWeatherEffectsClient.reset();
        MemoryClientLightSync.clear();
        FrameboundVfxClient.reset();
    }

    private static float stepFloatToward(float cur, float target, float maxDelta) {
        float diff = target - cur;
        if (Math.abs(diff) <= maxDelta) {
            return target;
        }
        return cur + Math.copySign(maxDelta, diff);
    }

    private static MemoryAtmospherePayload.BridgeTransitionInfo activeBridgeForCurrentPos() {
        if (!atmosphere.active()) {
            return null;
        }
        double px;
        double py;
        double pz;
        if (hasRenderPos) {
            px = renderX;
            py = renderY;
            pz = renderZ;
        } else {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null) {
                return null;
            }
            px = mc.player.getX();
            py = mc.player.getY();
            pz = mc.player.getZ();
        }
        for (MemoryAtmospherePayload.BridgeTransitionInfo b : atmosphere.adjacentBridges()) {
            if (b != null && b.containsPoint(px, py, pz, 1.0, 6.0, 2.5)) {
                return b;
            }
        }
        return null;
    }

    private static double bridgeProgressFor(MemoryAtmospherePayload.BridgeTransitionInfo bridge) {
        double px;
        double pz;
        if (hasRenderPos) {
            px = renderX;
            pz = renderZ;
        } else {
            Minecraft mc = Minecraft.getInstance();
            px = mc.player != null ? mc.player.getX() : (bridge.alongZ() ? bridge.startCross() : bridge.startX());
            pz = mc.player != null ? mc.player.getZ() : (bridge.alongZ() ? bridge.startX() : bridge.startCross());
        }
        double primary = bridge.alongZ() ? pz : px;
        double cross = bridge.alongZ() ? px : pz;
        return BridgeAtmosphereMath.bridgeProgress2D(
                primary, cross,
                bridge.startX(), bridge.endX(), bridge.midPrimary(),
                bridge.startCross(), bridge.endCross()
        );
    }

    public static boolean isInMemoryWorld(Level level) {
        return level != null && level.dimension().location().equals(FrameboundMod.MEMORY_WORLD_ID);
    }

    public static boolean shouldFreezeAtmosphere(Level level) {
        return atmosphere.active() && isInMemoryWorld(level);
    }

    public static boolean isActiveEndAtmosphere() {
        return atmosphere.active() && MemoryEdgeDecorator.isEndBiome(atmosphere.biomeId());
    }

    public static boolean isActiveNetherAtmosphere() {
        return atmosphere.active() && MemoryEdgeDecorator.isNetherBiome(atmosphere.biomeId());
    }

    public static DimensionSpecialEffects getDimensionEffectsOverride(ClientLevel level) {
        if (!shouldFreezeAtmosphere(level)) {
            return null;
        }
        if (isActiveEndAtmosphere()) {
            return END_EFFECTS;
        }
        if (isActiveNetherAtmosphere()) {
            return NETHER_EFFECTS;
        }
        return null;
    }

    public static DimensionType getDimensionTypeOverride(ClientLevel level, DimensionType base) {
        if (level == null || base == null || level.getChunkSource() == null || !shouldFreezeAtmosphere(level)) {
            return null;
        }
        boolean isEnd = isActiveEndAtmosphere();
        boolean isNether = !isEnd && isActiveNetherAtmosphere();
        if (!isEnd && !isNether) {
            return null;
        }
        if (base != cachedBaseDimensionType) {
            cachedBaseDimensionType = base;
            cachedEndDimensionType = MemoryEdgeDecorator.buildDimensionTypeOverride(base, "minecraft:the_end");
            cachedNetherDimensionType = MemoryEdgeDecorator.buildDimensionTypeOverride(base, "minecraft:nether_wastes");
        }
        return isEnd ? cachedEndDimensionType : cachedNetherDimensionType;
    }

    private static float[] computeRawNetherBackdropRgb(ClientLevel level, Vec3 cameraPos) {
        if (level != null && cameraPos != null) {
            Holder<Biome> holder = level.getBiome(BlockPos.containing(cameraPos));
            String localId = holder.unwrapKey().map(k -> k.location().toString()).orElse("");
            if (MemoryEdgeDecorator.isNetherBiome(localId)) {
                int fogColor = holder.value().getFogColor();
                return new float[]{
                        ((fogColor >> 16) & 0xFF) / 255.0f,
                        ((fogColor >> 8) & 0xFF) / 255.0f,
                        (fogColor & 0xFF) / 255.0f
                };
            }
        }
        float[] fallback = MemoryEdgeDecorator.dimensionBackdropRgb(atmosphere.biomeId());
        return fallback != null ? fallback : new float[]{0.200f, 0.031f, 0.031f};
    }

    private static void updateTargetBackdrop(ClientLevel level, Vec3 cameraPos) {
        float[] rgb = computeRawNetherBackdropRgb(level, cameraPos);
        targetBackdropR = rgb[0];
        targetBackdropG = rgb[1];
        targetBackdropB = rgb[2];
    }

    public static float[] resolveDimensionBackdropRgb(ClientLevel level, Vec3 cameraPos) {
        if (!shouldFreezeAtmosphere(level)) {
            return null;
        }
        if (isActiveEndAtmosphere()) {
            return new float[]{0.094f, 0.075f, 0.094f};
        }
        if (isActiveNetherAtmosphere()) {
            updateTargetBackdrop(level, cameraPos);
            if (!smoothBackdropActive) {
                smoothBackdropR = targetBackdropR;
                smoothBackdropG = targetBackdropG;
                smoothBackdropB = targetBackdropB;
                smoothBackdropActive = true;
            }
            return new float[]{smoothBackdropR, smoothBackdropG, smoothBackdropB};
        }
        return null;
    }

    public static Vec3 getSkyColorOverride(ClientLevel level, Vec3 cameraPos) {
        if (!shouldFreezeAtmosphere(level)) {
            return null;
        }
        if (isActiveEndAtmosphere()) {
            return new Vec3(0.035, 0.020, 0.065);
        }
        if (isActiveNetherAtmosphere()) {
            float[] rgb = resolveDimensionBackdropRgb(level, cameraPos);
            return rgb != null ? new Vec3(rgb[0], rgb[1], rgb[2]) : null;
        }
        return null;
    }

    public static long getFixedDayTime() {
        if (!atmosphere.active()) {
            return atmosphere.fixedDayTime();
        }
        if (isActiveNetherAtmosphere()) {
            return 18000L;
        }
        MemoryAtmospherePayload.BridgeTransitionInfo bridge = activeBridgeForCurrentPos();
        if (bridge != null) {
            double u = bridgeProgressFor(bridge);
            long blended = BridgeAtmosphereMath.blendDayTime(bridge.leftDayTime(), bridge.rightDayTime(), u);
            smoothDayTime = blended;
            return blended;
        }
        return smoothInitialized ? smoothDayTime : atmosphere.fixedDayTime();
    }

    public static float getRainLevel() {
        if (!atmosphere.active()) {
            return atmosphere.rainLevel();
        }
        MemoryAtmospherePayload.BridgeTransitionInfo bridge = activeBridgeForCurrentPos();
        if (bridge != null) {
            double u = bridgeProgressFor(bridge);
            float blended = BridgeAtmosphereMath.blendFloat(bridge.leftRainLevel(), bridge.rightRainLevel(), u);
            smoothRainLevel = blended;
            return blended;
        }
        return smoothInitialized ? smoothRainLevel : atmosphere.rainLevel();
    }

    public static float getThunderLevel() {
        if (!atmosphere.active()) {
            return atmosphere.thunderLevel();
        }
        MemoryAtmospherePayload.BridgeTransitionInfo bridge = activeBridgeForCurrentPos();
        if (bridge != null) {
            double u = bridgeProgressFor(bridge);
            float blended = BridgeAtmosphereMath.blendFloat(bridge.leftThunderLevel(), bridge.rightThunderLevel(), u);
            smoothThunderLevel = blended;
            return blended;
        }
        return smoothInitialized ? smoothThunderLevel : atmosphere.thunderLevel();
    }

    public static boolean hasReturnAnchor() {
        return hasReturnAnchor;
    }

    public static String originSummary() {
        return originSummary;
    }

    public static String getBiomeId() {
        return atmosphere.biomeId();
    }

    public static int getCenterX() {
        return atmosphere.centerX();
    }

    public static int getCenterZ() {
        return atmosphere.centerZ();
    }

    public static java.util.List<MemoryAtmospherePayload.BridgeTransitionInfo> getAdjacentBridges() {
        return atmosphere.adjacentBridges() != null ? atmosphere.adjacentBridges() : java.util.List.of();
    }

    public static boolean isLocked() {
        return atmosphere.active() && atmosphere.locked();
    }

    public static WeatherMode getWeatherMode() {
        MemoryAtmospherePayload.BridgeTransitionInfo bridge = activeBridgeForCurrentPos();
        if (bridge != null) {
            double u = bridgeProgressFor(bridge);
            WeatherMode chosen = u < 0.5 ? bridge.leftWeatherMode() : bridge.rightWeatherMode();
            return chosen != null ? chosen : WeatherMode.AUTO;
        }
        return atmosphere.weatherMode() != null ? atmosphere.weatherMode() : WeatherMode.AUTO;
    }

    public static PhotoFilter getFilter() {
        return atmosphere.filter() != null ? atmosphere.filter() : PhotoFilter.NONE;
    }

    public static UUID getActivePhotoId() {
        if (!atmosphere.active() || atmosphere.photoId() == null
                || MemoryAtmospherePayload.EMPTY_UUID.equals(atmosphere.photoId())) {
            return null;
        }
        return atmosphere.photoId();
    }

    public static float getActiveYaw() {
        return atmosphere.yaw();
    }

    public static boolean isPrecipitationOverrideActive() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !shouldFreezeAtmosphere(mc.level)) {
            return false;
        }
        WeatherMode mode = getWeatherMode();
        return mode.forcesRain() || mode.forcesSnow();
    }

    public static WeatherMode getWeatherOverride() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !shouldFreezeAtmosphere(mc.level)) {
            return WeatherMode.AUTO;
        }
        return getWeatherMode();
    }

    public record WeatherFogParams(float strength, float startDist, float endDist, float r, float g, float b) {
        public static final WeatherFogParams NONE = new WeatherFogParams(0.0f, 999.0f, 999.0f, 0.0f, 0.0f, 0.0f);
    }

    public static WeatherFogParams computeWeatherFog(WeatherMode mode, long dayTime, float farPlaneDistance) {
        return computeWeatherFog(mode, "", dayTime, farPlaneDistance);
    }

    public static WeatherFogParams computeWeatherFog(WeatherMode mode, String biomeId, long dayTime, float farPlaneDistance) {
        if (mode == null) {
            return WeatherFogParams.NONE;
        }
        long tod = Math.floorMod(dayTime, 24000L);
        boolean isNight = tod > 13800L && tod < 22500L;
        boolean isSunset = tod >= 11800L && tod <= 13800L;
        boolean isDawn = tod >= 22500L || tod < 1200L;
        float far = Math.max(32.0f, farPlaneDistance);

        if (mode == WeatherMode.AUTO
                && (MemoryEdgeDecorator.isEndBiome(biomeId) || MemoryEdgeDecorator.isNetherBiome(biomeId))) {
            return WeatherFogParams.NONE;
        }

        return switch (mode) {
            case FOG -> {
                float r = isNight ? 0.28f : (isSunset ? 0.90f : (isDawn ? 0.93f : 0.84f));
                float g = isNight ? 0.33f : (isSunset ? 0.77f : (isDawn ? 0.87f : 0.87f));
                float b = isNight ? 0.45f : (isSunset ? 0.71f : (isDawn ? 0.80f : 0.90f));
                yield new WeatherFogParams(0.72f, 6.0f, Math.min(far * 0.50f, 56.0f), r, g, b);
            }
            case BLIZZARD -> {
                float r = isNight ? 0.25f : 0.84f;
                float g = isNight ? 0.31f : 0.89f;
                float b = isNight ? 0.46f : 0.96f;
                yield new WeatherFogParams(0.80f, 4.0f, Math.min(far * 0.42f, 44.0f), r, g, b);
            }
            case SANDSTORM -> {
                float r = isNight ? 0.36f : (isSunset ? 0.86f : 0.83f);
                float g = isNight ? 0.27f : (isSunset ? 0.62f : 0.70f);
                float b = isNight ? 0.18f : (isSunset ? 0.40f : 0.46f);
                yield new WeatherFogParams(0.78f, 5.0f, Math.min(far * 0.48f, 52.0f), r, g, b);
            }
            case THUNDER -> new WeatherFogParams(
                    0.48f, 10.0f, Math.min(far * 0.65f, 84.0f),
                    isNight ? 0.10f : 0.28f,
                    isNight ? 0.12f : 0.32f,
                    isNight ? 0.18f : 0.40f
            );
            case OVERCAST -> new WeatherFogParams(
                    0.24f, 18.0f, Math.min(far * 0.82f, 128.0f),
                    isNight ? 0.18f : 0.68f,
                    isNight ? 0.21f : 0.71f,
                    isNight ? 0.28f : 0.76f
            );
            case RAIN -> new WeatherFogParams(
                    0.18f, 16.0f, Math.min(far * 0.82f, 120.0f),
                    isNight ? 0.16f : 0.58f,
                    isNight ? 0.19f : 0.63f,
                    isNight ? 0.26f : 0.70f
            );
            case SNOW -> new WeatherFogParams(
                    0.22f, 14.0f, Math.min(far * 0.78f, 108.0f),
                    isNight ? 0.24f : 0.82f,
                    isNight ? 0.28f : 0.86f,
                    isNight ? 0.38f : 0.92f
            );
            default -> WeatherFogParams.NONE;
        };
    }

    public static WeatherFogParams getWeatherFog(float farPlaneDistance) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !shouldFreezeAtmosphere(mc.level)) {
            return WeatherFogParams.NONE;
        }
        long dayTime = getFixedDayTime();
        MemoryAtmospherePayload.BridgeTransitionInfo bridge = activeBridgeForCurrentPos();
        if (bridge == null) {
            return computeWeatherFog(getWeatherMode(), atmosphere.biomeId(), dayTime, farPlaneDistance);
        }

        float t = (float) BridgeAtmosphereMath.smoothstep(bridgeProgressFor(bridge));
        WeatherFogParams left = computeWeatherFog(
                bridge.leftWeatherMode() != null ? bridge.leftWeatherMode() : WeatherMode.AUTO, dayTime, farPlaneDistance);
        WeatherFogParams right = computeWeatherFog(
                bridge.rightWeatherMode() != null ? bridge.rightWeatherMode() : WeatherMode.AUTO, dayTime, farPlaneDistance);
        float strength = BridgeAtmosphereMath.blendFloat(left.strength(), right.strength(), t);
        if (strength <= 0.005f) {
            return WeatherFogParams.NONE;
        }
        float far = Math.max(32.0f, farPlaneDistance);
        float lStart = left.strength() > 0.0f ? left.startDist() : far * 0.6f;
        float rStart = right.strength() > 0.0f ? right.startDist() : far * 0.6f;
        float lEnd = left.strength() > 0.0f ? left.endDist() : far;
        float rEnd = right.strength() > 0.0f ? right.endDist() : far;

        float lWeight = left.strength() * (1.0f - t);
        float rWeight = right.strength() * t;
        float totalWeight = Math.max(1e-5f, lWeight + rWeight);
        return new WeatherFogParams(
                strength,
                BridgeAtmosphereMath.blendFloat(lStart, rStart, t),
                BridgeAtmosphereMath.blendFloat(lEnd, rEnd, t),
                (left.r() * lWeight + right.r() * rWeight) / totalWeight,
                (left.g() * lWeight + right.g() * rWeight) / totalWeight,
                (left.b() * lWeight + right.b() * rWeight) / totalWeight
        );
    }

    public static boolean isDawnMistActive() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !shouldFreezeAtmosphere(mc.level)) {
            return false;
        }
        if (MemoryEdgeDecorator.isNetherBiome(atmosphere.biomeId())
                || MemoryEdgeDecorator.isEndBiome(atmosphere.biomeId())) {
            return false;
        }
        long tod = Math.floorMod(getFixedDayTime(), 24000L);
        return tod >= 22600L || tod < 1200L;
    }

    public static void renderMemoryLockBadge(GuiGraphics graphics) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || !shouldFreezeAtmosphere(mc.level) || !atmosphere.locked()) {
            return;
        }
        Component label = Component.translatable("hud.framebound.memory_locked");
        Font font = mc.font;
        int sw = mc.getWindow().getGuiScaledWidth();
        int padX = 6;
        int boxW = font.width(label) + padX * 2;
        int x = sw - boxW - 8;
        int y = 8;
        graphics.fill(x, y, x + boxW, y + 14, 0x99251812);
        graphics.renderOutline(x, y, boxW, 14, 0xFFD9AE62);
        graphics.drawString(font, label, x + padX, y + 3, 0xFFF5D87A, true);
    }

    public static float getEdgeProximity(Entity entity) {
        if (!atmosphere.active() || entity == null || !isInMemoryWorld(entity.level())) {
            return 0.0f;
        }
        double ex = entity.getX();
        double ey = entity.getY();
        double ez = entity.getZ();
        double signed = MemorySnapshotBuilder.signedDistanceInside(
                ex - (atmosphere.centerX() + 0.5),
                ez - (atmosphere.centerZ() + 0.5),
                atmosphere.yaw(),
                atmosphere.pitch(),
                atmosphere.maxRange(),
                atmosphere.coreRadius(),
                atmosphere.horizontalAngle()
        );
        float proximity;
        if (signed >= 8.0) {
            proximity = 0.0f;
        } else if (signed <= -6.0) {
            proximity = 1.0f;
        } else {
            proximity = (float) ((8.0 - signed) / 14.0);
        }

        float scale = 1.0f;
        for (MemoryAtmospherePayload.BridgeTransitionInfo bridge : atmosphere.adjacentBridges()) {
            if (bridge == null || !bridge.present()) {
                continue;
            }
            if (bridge.containsPoint(ex, ey, ez, 0.5, 6.0, 2.5)) {
                return 0.0f;
            }
            if (bridge.containsPoint(ex, ey, ez, 8.0, 8.0, 4.5)) {
                double dist = bridge.distanceOutside(ex, ez);
                scale = Math.min(scale, (float) Math.min(1.0, dist / 8.0));
            }
        }
        return proximity * scale;
    }

    public static float[] getEdgeFogColor() {
        String biome = atmosphere.biomeId() == null ? "" : atmosphere.biomeId().toLowerCase(Locale.ROOT);
        long tod = Math.floorMod(getFixedDayTime(), 24000L);
        if (MemoryEdgeDecorator.isEndBiome(biome)) {
            return new float[]{0.08f, 0.05f, 0.14f};
        }
        if (MemoryEdgeDecorator.isNetherBiome(biome)) {
            if (biome.contains("warped")) {
                return new float[]{0.14f, 0.22f, 0.24f};
            }
            if (biome.contains("soul_sand")) {
                return new float[]{0.15f, 0.18f, 0.21f};
            }
            if (biome.contains("basalt")) {
                return new float[]{0.28f, 0.26f, 0.30f};
            }
            return new float[]{0.28f, 0.07f, 0.05f};
        }
        if (biome.contains("cherry")) {
            return new float[]{0.96f, 0.87f, 0.90f};
        }
        if (biome.contains("snow") || biome.contains("ice") || biome.contains("frozen") || biome.contains("peaks")) {
            return new float[]{0.84f, 0.91f, 0.98f};
        }
        if ((tod >= 11800 && tod <= 13800) || tod >= 22500) {
            return new float[]{0.96f, 0.80f, 0.62f};
        }
        if (tod > 13800 && tod < 22500) {
            return new float[]{0.20f, 0.25f, 0.42f};
        }
        return new float[]{0.93f, 0.87f, 0.74f};
    }

    public static void renderEdgeVignette(GuiGraphics graphics) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || !shouldFreezeAtmosphere(mc.level)) {
            return;
        }
        float proximity = getEdgeProximity(mc.player);
        if (proximity <= 0.1f) {
            return;
        }
        float strength = (proximity - 0.1f) / 0.9f;
        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();

        int maxBorder = Math.max(12, Math.min(44, (int) (strength * 42)));
        float[] rgb = getEdgeFogColor();
        int baseColor = ((int) (rgb[0] * 255) << 16) | ((int) (rgb[1] * 255) << 8) | (int) (rgb[2] * 255);

        int steps = 5;
        for (int i = 0; i < steps; i++) {
            float t = 1.0f - (float) i / steps;
            int alpha = Math.max(0, Math.min(180, (int) (strength * t * 95)));
            int band = Math.max(2, (maxBorder * (steps - i)) / steps);
            int color = (alpha << 24) | baseColor;
            graphics.fill(0, 0, sw, band, color);
            graphics.fill(0, sh - band, sw, sh, color);
            graphics.fill(0, band, band, sh - band, color);
            graphics.fill(sw - band, band, sw, sh - band, color);
        }

        int lineAlpha = Math.max(0, Math.min(200, (int) (strength * 180)));
        if (lineAlpha > 12) {
            int frameColor = (lineAlpha << 24) | 0xD9B374;
            graphics.renderOutline(8, 8, sw - 16, sh - 16, frameColor);
        }

        // Gallery neighbor seam indicator when approaching left/right/up/down bridge edges
        double dx = mc.player.getX() - (atmosphere.centerX() + 0.5);
        double dz = mc.player.getZ() - (atmosphere.centerZ() + 0.5);
        double yawRad = Math.toRadians(atmosphere.yaw());
        double fwdX = -Math.sin(yawRad);
        double fwdZ = Math.cos(yawRad);
        double rightX = -Math.cos(yawRad);
        double rightZ = -Math.sin(yawRad);
        double sidePos = dx * rightX + dz * rightZ;
        double forwardPos = dx * fwdX + dz * fwdZ;

        String key = null;
        String neighborTitle = "";
        if (Math.abs(sidePos) > 4.0 && Math.abs(sidePos) >= Math.abs(forwardPos) * 0.4) {
            boolean approachingRight = sidePos > 0.0;
            neighborTitle = approachingRight ? atmosphere.rightNeighborTitle() : atmosphere.leftNeighborTitle();
            key = approachingRight ? "hud.framebound.neighbor_right" : "hud.framebound.neighbor_left";
        } else if (Math.abs(forwardPos) > 4.0) {
            boolean approachingUp = forwardPos > 0.0;
            neighborTitle = approachingUp ? atmosphere.upNeighborTitle() : atmosphere.downNeighborTitle();
            key = approachingUp ? "hud.framebound.neighbor_up" : "hud.framebound.neighbor_down";
        }

        if (key != null && neighborTitle != null && !neighborTitle.isBlank()) {
            Component prompt = Component.translatable(key, neighborTitle);
            Font font = mc.font;
            int boxW = font.width(prompt) + 18;
            int bx = (sw - boxW) / 2;
            int by = sh - 66;
            int bgAlpha = Math.max(110, Math.min(210, (int) (strength * 210)));
            int textAlpha = Math.max(160, Math.min(255, (int) (strength * 255)));
            graphics.fill(bx, by, bx + boxW, by + 18, (bgAlpha << 24) | 0x1A140F);
            graphics.renderOutline(bx, by, boxW, 18, (textAlpha << 24) | 0xE5BE75);
            graphics.drawCenteredString(font, prompt, sw / 2, by + 5, (textAlpha << 24) | 0xFFF3DB);
        }
    }

    public static void renderArrivalBanner(GuiGraphics graphics) {
        if (bannerTicks <= 0 || bannerTitle.isBlank()) {
            return;
        }
        float alpha;
        if (bannerTicks > BANNER_TOTAL_TICKS - 15) {
            alpha = (BANNER_TOTAL_TICKS - bannerTicks) / 15.0f;
        } else if (bannerTicks < 20) {
            alpha = bannerTicks / 20.0f;
        } else {
            alpha = 1.0f;
        }
        int a = Math.max(0, Math.min(255, (int) (alpha * 255)));
        if (a <= 8) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();

        int textW = font.width(bannerTitle);
        int boxW = textW + 28;
        int x = (sw - boxW) / 2;
        int y = (int) (sh * 0.22f);

        int bgAlpha = (int) (alpha * 150);
        graphics.fill(x, y, x + boxW, y + 24, (bgAlpha << 24) | 0x18130E);
        graphics.renderOutline(x, y, boxW, 24, (a << 24) | 0xD9B374);
        graphics.drawCenteredString(font, bannerTitle, sw / 2, y + 8, (a << 24) | 0xFFF4DF);
    }
}
