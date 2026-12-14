package com.framebound.world;

import net.minecraft.util.Mth;

/**
 * Pure interpolation helpers for smoothly blending day-time and weather
 * across floating archipelago bridges.
 */
public final class BridgeAtmosphereMath {
    public static final long DAY_TICKS = 24000L;

    private BridgeAtmosphereMath() {
    }

    public static double smoothstep(double u) {
        double c = Mth.clamp(u, 0.0, 1.0);
        return c * c * (3.0 - 2.0 * c);
    }

    public static double bridgeProgress(double x, int startX, int endX) {
        double span = Math.max(1.0, (double) endX - (double) startX);
        return Mth.clamp((x - startX) / span, 0.0, 1.0);
    }

    public static double bridgeProgress2D(
            double primary,
            double cross,
            int startPrimary,
            int endPrimary,
            int midPrimary,
            int startCross,
            int endCross
    ) {
        if (startCross == endCross) {
            return bridgeProgress(primary, startPrimary, endPrimary);
        }
        double ax = startPrimary;
        double az = startCross;
        double bx = midPrimary;
        double bz = startCross;
        double cx = midPrimary;
        double cz = endCross;
        double dx = endPrimary;
        double dz = endCross;

        double len1 = Math.max(1.0, Math.hypot(bx - ax, bz - az));
        double len2 = Math.hypot(cx - bx, cz - bz);
        double len3 = Math.max(1.0, Math.hypot(dx - cx, dz - cz));
        double total = Math.max(1.0, len1 + len2 + len3);

        double[] p1 = projectSegment(primary, cross, ax, az, bx, bz);
        double[] p2 = projectSegment(primary, cross, bx, bz, cx, cz);
        double[] p3 = projectSegment(primary, cross, cx, cz, dx, dz);

        double bestDistSq = p1[0];
        double bestAlong = p1[1] * len1;
        if (p2[0] < bestDistSq) {
            bestDistSq = p2[0];
            bestAlong = len1 + p2[1] * len2;
        }
        if (p3[0] < bestDistSq) {
            bestAlong = len1 + len2 + p3[1] * len3;
        }
        return Mth.clamp(bestAlong / total, 0.0, 1.0);
    }

    private static double[] projectSegment(double px, double pz, double x0, double z0, double x1, double z1) {
        double vx = x1 - x0;
        double vz = z1 - z0;
        double lenSq = vx * vx + vz * vz;
        double t = lenSq > 1e-6 ? Mth.clamp(((px - x0) * vx + (pz - z0) * vz) / lenSq, 0.0, 1.0) : 0.0;
        double qx = x0 + t * vx;
        double qz = z0 + t * vz;
        double dx = px - qx;
        double dz = pz - qz;
        return new double[]{dx * dx + dz * dz, t};
    }

    public static long shortestDayTimeDelta(long fromDayTime, long toDayTime) {
        long from = Math.floorMod(fromDayTime, DAY_TICKS);
        long to = Math.floorMod(toDayTime, DAY_TICKS);
        long delta = to - from;
        if (delta > 12000L) {
            delta -= DAY_TICKS;
        } else if (delta <= -12000L) {
            delta += DAY_TICKS;
        }
        return delta;
    }

    public static long blendDayTime(long leftDayTime, long rightDayTime, double u) {
        double s = smoothstep(u);
        long from = Math.floorMod(leftDayTime, DAY_TICKS);
        long delta = shortestDayTimeDelta(leftDayTime, rightDayTime);
        return Math.floorMod(from + Math.round(delta * s), DAY_TICKS);
    }

    public static float blendFloat(float leftVal, float rightVal, double u) {
        return leftVal + (float) ((rightVal - leftVal) * smoothstep(u));
    }

    public static long stepDayTimeToward(long currentDayTime, long targetDayTime, long maxTicksPerStep) {
        long stepLimit = Math.max(1L, maxTicksPerStep);
        long delta = shortestDayTimeDelta(currentDayTime, targetDayTime);
        long clamped = Math.max(-stepLimit, Math.min(stepLimit, delta));
        return Math.floorMod(Math.floorMod(currentDayTime, DAY_TICKS) + clamped, DAY_TICKS);
    }
}
