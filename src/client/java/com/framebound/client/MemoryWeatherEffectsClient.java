package com.framebound.client;

import com.framebound.WeatherMode;
import com.framebound.world.VisualSpectacleMath;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.List;
import java.util.Locale;

/**
 * Client-side visual and audio effects for extended weather modes inside memory_world:
 * distant thunder sky flashes with delayed thunderclaps, blizzard wind-blown snow,
 * airborne desert sandstorm dust, cherry blossom petal showers, distant (>=11-block)
 * biome ambience, and golden speed trails behind moving gallery bridge minecarts.
 */
public final class MemoryWeatherEffectsClient {
    private static final DustParticleOptions SAND_DUST =
            new DustParticleOptions(net.minecraft.util.ARGB.colorFromFloat(1f,0.84f, 0.69f, 0.45f), 1.35f);
    private static final DustParticleOptions MINECART_GOLD_SPARK =
            new DustParticleOptions(net.minecraft.util.ARGB.colorFromFloat(1f,0.98f, 0.83f, 0.42f), 0.95f);
    private static final DustParticleOptions FIREFLY_GLOW =
            new DustParticleOptions(net.minecraft.util.ARGB.colorFromFloat(1f,0.76f, 0.98f, 0.44f), 1.15f);
    private static final DustParticleOptions CRIMSON_SPORE_GLOW =
            new DustParticleOptions(net.minecraft.util.ARGB.colorFromFloat(1f,0.96f, 0.36f, 0.28f), 1.05f);
    private static final DustParticleOptions WARPED_SPORE_GLOW =
            new DustParticleOptions(net.minecraft.util.ARGB.colorFromFloat(1f,0.30f, 0.90f, 0.86f), 1.05f);

    private static int lightningCooldownTicks = 120;
    private static int pendingThunderTicks = -1;
    private static double pendingThunderOffsetX = 0.0;
    private static double pendingThunderOffsetZ = 0.0;

    private MemoryWeatherEffectsClient() {
    }

    public static void reset() {
        lightningCooldownTicks = 120;
        pendingThunderTicks = -1;
        pendingThunderOffsetX = 0.0;
        pendingThunderOffsetZ = 0.0;
    }

    public static void tick(Minecraft mc) {
        if (mc == null || mc.isPaused() || mc.level == null || mc.player == null
                || !MemoryAtmosphereClient.shouldFreezeAtmosphere(mc.level)) {
            pendingThunderTicks = -1;
            return;
        }

        WeatherMode mode = MemoryAtmosphereClient.getWeatherMode();
        float thunderLevel = MemoryAtmosphereClient.getThunderLevel();
        RandomSource rand = mc.level.getRandom();
        double px = mc.player.getX();
        double py = mc.player.getY();
        double pz = mc.player.getZ();

        boolean activeThunder = mode.hasLightning() || (mode == WeatherMode.AUTO && thunderLevel >= 0.6f);
        if (activeThunder) {
            if (pendingThunderTicks > 0) {
                pendingThunderTicks--;
                if (pendingThunderTicks == 0) {
                    mc.level.playLocalSound(
                            px + pendingThunderOffsetX,
                            py + 12.0,
                            pz + pendingThunderOffsetZ,
                            SoundEvents.LIGHTNING_BOLT_THUNDER,
                            SoundSource.WEATHER,
                            0.35f + rand.nextFloat() * 0.25f,
                            0.78f + rand.nextFloat() * 0.28f,
                            false
                    );
                    pendingThunderTicks = -1;
                }
            }
            lightningCooldownTicks--;
            if (lightningCooldownTicks <= 0) {
                mc.level.setSkyFlashTime(2);
                double angle = rand.nextDouble() * Math.PI * 2.0;
                double dist = 20.0 + rand.nextDouble() * 25.0;
                pendingThunderOffsetX = Math.cos(angle) * dist;
                pendingThunderOffsetZ = Math.sin(angle) * dist;
                pendingThunderTicks = 8 + rand.nextInt(26);
                lightningCooldownTicks = 90 + rand.nextInt(170);
            }
        } else {
            pendingThunderTicks = -1;
            lightningCooldownTicks = Math.min(lightningCooldownTicks, 80);
        }

        switch (mode) {
            case BLIZZARD -> spawnOutdoorParticles(
                    mc, rand, px, py, pz, ParticleTypes.SNOWFLAKE,
                    6, 5.0, 18.0, -1.0, 11.0, 0.18, -0.07, 0.10, 0.06
            );
            case SANDSTORM -> spawnOutdoorParticles(
                    mc, rand, px, py, pz, SAND_DUST,
                    7, 5.0, 18.0, 0.0, 8.0, 0.26, -0.02, 0.12, 0.08
            );
            case PETAL_SHOWER -> spawnOutdoorParticles(
                    mc, rand, px, py, pz, ParticleTypes.CHERRY_LEAVES,
                    3, 4.0, 18.0, 3.0, 14.0, 0.04, -0.03, 0.03, 0.02
            );
            default -> {
                // CLEAR / OVERCAST / FOG / RAIN / SNOW / AUTO emit no heavy close weather particles
            }
        }

        spawnBridgeMinecartTrails(mc, rand, px, py, pz);
        spawnDistantBiomeAmbience(mc, rand, px, py, pz, mode);
    }

    private static void spawnBridgeMinecartTrails(
            Minecraft mc,
            RandomSource rand,
            double px,
            double py,
            double pz
    ) {
        if (mc.level == null) {
            return;
        }
        AABB box = new AABB(px - 32.0, py - 20.0, pz - 32.0, px + 32.0, py + 20.0, pz + 32.0);
        List<AbstractMinecart> carts = mc.level.getEntitiesOfClass(
                AbstractMinecart.class, box, c -> c.isAlive() && c.getDeltaMovement().horizontalDistanceSqr() > 0.04);
        for (AbstractMinecart cart : carts) {
            Vec3 vel = cart.getDeltaMovement();
            double speed = Math.sqrt(vel.x * vel.x + vel.z * vel.z);
            if (speed < 0.05) {
                continue;
            }
            double bx = -vel.x / speed;
            double bz = -vel.z / speed;
            double sx = cart.getX() + bx * 0.65 + (rand.nextDouble() - 0.5) * 0.25;
            double sy = cart.getY() + 0.18 + rand.nextDouble() * 0.15;
            double sz = cart.getZ() + bz * 0.65 + (rand.nextDouble() - 0.5) * 0.25;
            mc.level.addParticle(MINECART_GOLD_SPARK, sx, sy, sz,
                    bx * 0.03 + (rand.nextDouble() - 0.5) * 0.02,
                    0.018 + rand.nextDouble() * 0.015,
                    bz * 0.03 + (rand.nextDouble() - 0.5) * 0.02);
            if (rand.nextInt(2) == 0) {
                mc.level.addParticle(ParticleTypes.END_ROD, sx, sy + 0.08, sz,
                        bx * 0.02, 0.015, bz * 0.02);
            }
        }
    }

    private static void spawnDistantBiomeAmbience(
            Minecraft mc,
            RandomSource rand,
            double px,
            double py,
            double pz,
            WeatherMode mode
    ) {
        if (mc.level == null) {
            return;
        }
        String biomeId = MemoryAtmosphereClient.getBiomeId();
        long dayTime = MemoryAtmosphereClient.getFixedDayTime();
        VisualSpectacleMath.DistantAmbienceKind kind =
                VisualSpectacleMath.classifyDistantAmbience(biomeId, dayTime, mode);
        if (kind == VisualSpectacleMath.DistantAmbienceKind.NONE) {
            return;
        }
        // Strictly stay >= 11 blocks away from player camera so view is never cluttered
        switch (kind) {
            case CHERRY_PETALS -> {
                if (rand.nextInt(2) == 0) {
                    spawnOutdoorParticles(mc, rand, px, py, pz, ParticleTypes.CHERRY_LEAVES,
                            1, 11.0, 26.0, 3.0, 14.0, 0.03, -0.025, 0.02, 0.02);
                }
            }
            case FIREFLIES -> {
                if (rand.nextInt(3) == 0) {
                    spawnDistantPointParticles(mc, rand, px, py, pz, FIREFLY_GLOW,
                            1, 11.0, 24.0, 0.0, 6.0, 0.0, 0.012, 0.0, 0.02);
                }
            }
            case NETHER_EMBERS -> {
                String lower = biomeId == null ? "" : biomeId.toLowerCase(Locale.ROOT);
                ParticleOptions ember = lower.contains("warped") ? WARPED_SPORE_GLOW
                        : (lower.contains("soul") ? ParticleTypes.SOUL_FIRE_FLAME : CRIMSON_SPORE_GLOW);
                spawnDistantPointParticles(mc, rand, px, py, pz, ember,
                        2, 11.0, 26.0, -2.0, 9.0, 0.0, 0.035, 0.0, 0.025);
            }
            case SNOW_SPARKLE -> {
                if (rand.nextInt(3) == 0) {
                    spawnOutdoorParticles(mc, rand, px, py, pz, ParticleTypes.SNOWFLAKE,
                            1, 11.0, 25.0, 2.0, 11.0, 0.015, -0.012, 0.015, 0.015);
                }
            }
            case END_STARDUST -> {
                if (rand.nextInt(2) == 0) {
                    spawnDistantPointParticles(mc, rand, px, py, pz, ParticleTypes.END_ROD,
                            1, 12.0, 28.0, 1.0, 12.0, 0.0, 0.01, 0.0, 0.018);
                }
            }
            case NONE -> {
            }
        }
    }

    private static void spawnDistantPointParticles(
            Minecraft mc,
            RandomSource rand,
            double px,
            double py,
            double pz,
            ParticleOptions particle,
            int count,
            double minRadius,
            double maxRadius,
            double minDy,
            double maxDy,
            double vx,
            double vy,
            double vz,
            double jitter
    ) {
        if (mc.level == null) {
            return;
        }
        for (int i = 0; i < count; i++) {
            double angle = rand.nextDouble() * Math.PI * 2.0;
            double radius = minRadius + rand.nextDouble() * (maxRadius - minRadius);
            double x = px + Math.cos(angle) * radius;
            double z = pz + Math.sin(angle) * radius;
            double y = py + minDy + rand.nextDouble() * (maxDy - minDy);
            mc.level.addParticle(
                    particle,
                    x, y, z,
                    vx + (rand.nextDouble() - 0.5) * jitter,
                    vy + (rand.nextDouble() - 0.5) * (jitter * 0.4),
                    vz + (rand.nextDouble() - 0.5) * jitter
            );
        }
    }

    private static void spawnOutdoorParticles(
            Minecraft mc,
            RandomSource rand,
            double px,
            double py,
            double pz,
            ParticleOptions particle,
            int count,
            double minRadius,
            double maxRadius,
            double minDy,
            double maxDy,
            double vx,
            double vy,
            double vz,
            double jitter
    ) {
        if (mc.level == null) {
            return;
        }
        for (int i = 0; i < count; i++) {
            double angle = rand.nextDouble() * Math.PI * 2.0;
            double radius = minRadius + rand.nextDouble() * (maxRadius - minRadius);
            double x = px + Math.cos(angle) * radius;
            double z = pz + Math.sin(angle) * radius;
            double y = py + minDy + rand.nextDouble() * (maxDy - minDy);
            if (!mc.level.canSeeSky(BlockPos.containing(x, y, z))) {
                continue;
            }
            mc.level.addParticle(
                    particle,
                    x, y, z,
                    vx + (rand.nextDouble() - 0.5) * jitter,
                    vy + (rand.nextDouble() - 0.5) * (jitter * 0.35),
                    vz + (rand.nextDouble() - 0.5) * jitter
            );
        }
    }
}
