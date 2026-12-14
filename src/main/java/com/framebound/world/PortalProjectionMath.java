package com.framebound.world;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure Sutherland-Hodgman frustum clipper and canvas projector for portal-window rendering.
 * Given an observer eye at (ex, ey, ez) with ez > zCanvas and a rectangular window
 * [-halfW, +halfW] x [-halfH, +halfH] on z = zCanvas, clips any 3D polygon behind the window
 * against the 4 window pyramid planes + near plane, and projects surviving vertices onto z = zCanvas.
 */
public final class PortalProjectionMath {
    private static final float NEAR_EPS = -0.001f;

    private PortalProjectionMath() {
    }

    public record VertexUV(float x, float y, float z, float u, float v) {
    }

    public record Vec3f(float x, float y, float z) {
    }

    public record GimbalPose(float yawDeg, float pitchDeg, float zoom) {
        public static final GimbalPose NEUTRAL = new GimbalPose(0.0f, 0.0f, 1.0f);
    }

    /**
     * Rotates a vector in camera-local space by gimbal yaw/pitch so the target direction turns toward -Z.
     * Positive yawDeg turns right-hand scenery (+X) into the forward axis (-Z);
     * positive pitchDeg tilts elevated scenery (+Y) down into the forward axis (-Z).
     */
    public static Vec3f rotateGimbal(float x, float y, float z, float yawDeg, float pitchDeg) {
        double yRad = Math.toRadians(yawDeg);
        double cosY = Math.cos(yRad);
        double sinY = Math.sin(yRad);
        double x1 = x * cosY + z * sinY;
        double z1 = -x * sinY + z * cosY;

        double pRad = Math.toRadians(-pitchDeg);
        double cosP = Math.cos(pRad);
        double sinP = Math.sin(pRad);
        double y2 = y * cosP - z1 * sinP;
        double z2 = y * sinP + z1 * cosP;
        return new Vec3f((float) x1, (float) y2, (float) z2);
    }

    /**
     * Computes target gimbal pan/tilt/zoom to center a player inside the painting.
     */
    public static GimbalPose computeGimbalTarget(float relRight, float relUp, float relForward, boolean full360) {
        float tx = relRight;
        float ty = relUp - 0.65f;
        float tz = -relForward;
        double distXZ = Math.hypot(tx, -tz);
        float rawYaw = (float) Math.toDegrees(Math.atan2(tx, -tz));
        float rawPitch = (float) Math.toDegrees(Math.atan2(ty, Math.max(0.25, distXZ)));

        float yaw;
        float pitch;
        if (full360) {
            yaw = rawYaw;
            pitch = Math.max(-65.0f, Math.min(65.0f, rawPitch));
        } else {
            yaw = Math.max(-72.0f, Math.min(72.0f, rawYaw));
            pitch = Math.max(-38.0f, Math.min(38.0f, rawPitch));
        }

        float dist3D = (float) Math.sqrt(tx * tx + ty * ty + tz * tz);
        float zoom = dist3D <= 10.0f
                ? 1.0f
                : Math.max(1.0f, Math.min(1.85f, 1.0f + (dist3D - 10.0f) / 30.0f));
        return new GimbalPose(yaw, pitch, zoom);
    }

    /**
     * Clips any 3D polygon first against the window plane (z <= zCanvas - eps) so rotated cubemap
     * geometry or tracking players extending in front of the window never wrap or fail projection,
     * then clips against the eye-to-window frustum and projects onto z = zCanvas.
     */
    public static List<VertexUV> clipPolygonBehindWindow(
            List<VertexUV> polygon,
            float ex, float ey, float ez,
            float halfW, float halfH, float zCanvas
    ) {
        if (polygon == null || polygon.size() < 3 || ez <= zCanvas + 0.01f) {
            return List.of();
        }
        final float maxZ = zCanvas - 1.0e-4f;
        List<VertexUV> behind = clipAgainstPlane(polygon, v -> v.z <= maxZ, (a, b) -> {
            float dz = b.z - a.z;
            float t = Math.abs(dz) < 1.0e-6f ? 0.5f : (maxZ - a.z) / dz;
            return lerp(a, b, t);
        });
        if (behind.size() < 3) {
            return List.of();
        }
        return clipPolygonToWindow(behind, ex, ey, ez, halfW, halfH, zCanvas);
    }

    /**
     * Use the diagonal of the actual opening, including the bezel inset. A matching
     * 16:9 opening retains the original 70 degree vertical framing. A single focal
     * scale for both axes allows portrait and landscape windows to exchange axes.
     */
    public static float computeCalibratedBoxDepth(float innerHalfW, float innerHalfH) {
        float diagonal = (float) Math.hypot(Math.max(.1f, innerHalfW), Math.max(.1f, innerHalfH));
        float equivalentHeight = diagonal / (float) Math.hypot(16.0 / 9.0, 1.0);
        float referenceDistance = 1.5f + 2 * equivalentHeight;
        float inverseDepth = .70f / equivalentHeight - 1 / referenceDistance;
        return Math.max(Math.max(innerHalfW, innerHalfH) + .005f, 1 / inverseDepth);
    }

    /** Inverse-rotate the aperture corners into cube space for the tightest safe depth. */
    public static float windowDepth(float w, float h, GimbalPose pose) {
        float depth = computeCalibratedBoxDepth(w, h);
        if (pose.yawDeg() == 0 && pose.pitchDeg() == 0) return depth;
        double yaw = Math.toRadians(pose.yawDeg());
        double pitch = Math.toRadians(pose.pitchDeg());
        double sin = Math.abs(Math.sin(yaw)), cos = Math.abs(Math.cos(yaw));
        double tilt = h * Math.abs(Math.sin(pitch));
        double bound = Math.max(h * Math.abs(Math.cos(pitch)),
                Math.max(w * cos + tilt * sin, w * sin + tilt * cos));
        return Math.max(depth, ((float) bound + .005f) / Math.max(1, pose.zoom()));
    }

    /**
     * Maps a remote player's true forward distance into virtual calibrated box depth
     * so they project at the same angular size & position as the panorama terrain behind them.
     */
    public static float computeRayMatchedPlayerDepth(float relForward, float eyeZ, float panoDepth) {
        return Math.max(0.35f, relForward * (1.0f + eyeZ / Math.max(0.25f, panoDepth)) - eyeZ);
    }

    /**
     * Clips a convex/simple 3D polygon to the eye-to-window frustum and projects it onto z = zCanvas.
     * Returned vertices are in frame-local coordinates lying on z = zCanvas and wound CCW (+Z normal).
     */
    public static List<VertexUV> clipPolygonToWindow(
            List<VertexUV> polygon,
            float ex, float ey, float ez,
            float halfW, float halfH, float zCanvas
    ) {
        if (polygon == null || polygon.size() < 3 || ez <= zCanvas + 0.01f) {
            return List.of();
        }
        float dzEye = ez - zCanvas;

        // Translate polygon into eye-relative space (eye = origin, window lies on z = -dzEye)
        List<VertexUV> rel = new ArrayList<>(polygon.size());
        for (VertexUV v : polygon) {
            rel.add(new VertexUV(v.x - ex, v.y - ey, v.z - ez, v.u, v.v));
        }

        float xLeft = -halfW - ex;
        float xRight = halfW - ex;
        float yBottom = -halfH - ey;
        float yTop = halfH - ey;

        // Near plane: vertex must lie at or in front of window plane (z <= -dzEye + eps, or strictly z <= NEAR_EPS)
        // Clipping to z <= NEAR_EPS avoids division by zero, and the 4 frustum planes bound x/y cleanly.
        rel = clipAgainstPlane(rel, v -> v.z <= NEAR_EPS, (a, b) -> {
            float t = (NEAR_EPS - a.z) / (b.z - a.z);
            return lerp(a, b, t);
        });
        if (rel.size() < 3) {
            return List.of();
        }

        // Left plane: (x / -z) >= xLeft / dzEye  <=>  x * dzEye + z * xLeft >= 0
        rel = clipAgainstLinearPlane(rel, dzEye, 0.0f, xLeft);
        if (rel.size() < 3) {
            return List.of();
        }

        // Right plane: (x / -z) <= xRight / dzEye  <=>  -x * dzEye - z * xRight >= 0
        rel = clipAgainstLinearPlane(rel, -dzEye, 0.0f, -xRight);
        if (rel.size() < 3) {
            return List.of();
        }

        // Bottom plane: (y / -z) >= yBottom / dzEye  <=>  y * dzEye + z * yBottom >= 0
        rel = clipAgainstLinearPlane(rel, 0.0f, dzEye, yBottom);
        if (rel.size() < 3) {
            return List.of();
        }

        // Top plane: (y / -z) <= yTop / dzEye  <=>  -y * dzEye - z * yTop >= 0
        rel = clipAgainstLinearPlane(rel, 0.0f, -dzEye, -yTop);
        if (rel.size() < 3) {
            return List.of();
        }

        // Project onto z = zCanvas in frame-local space
        List<VertexUV> projected = new ArrayList<>(rel.size());
        for (VertexUV v : rel) {
            float denom = -v.z;
            if (denom < 1.0e-5f) {
                return List.of();
            }
            float scale = dzEye / denom;
            float px = Math.max(-halfW, Math.min(halfW, ex + v.x * scale));
            float py = Math.max(-halfH, Math.min(halfH, ey + v.y * scale));
            projected.add(new VertexUV(px, py, zCanvas, v.u, v.v));
        }

        // Verify signed 2D area in XY plane so front-facing winding (+Z) is consistent
        float signedArea2 = 0.0f;
        for (int i = 0; i < projected.size(); i++) {
            VertexUV a = projected.get(i);
            VertexUV b = projected.get((i + 1) % projected.size());
            signedArea2 += (a.x * b.y - b.x * a.y);
        }
        if (Math.abs(signedArea2) < 1.0e-6f) {
            return List.of();
        }
        if (signedArea2 < 0.0f) {
            List<VertexUV> reversed = new ArrayList<>(projected.size());
            for (int i = projected.size() - 1; i >= 0; i--) {
                reversed.add(projected.get(i));
            }
            return reversed;
        }
        return projected;
    }

    private interface InsideCheck {
        boolean isInside(VertexUV v);
    }

    private interface Intersector {
        VertexUV intersect(VertexUV a, VertexUV b);
    }

    private static List<VertexUV> clipAgainstLinearPlane(List<VertexUV> poly, float nx, float ny, float nz) {
        int n = poly.size();
        List<VertexUV> out = new ArrayList<>(n + 2);
        VertexUV prev = poly.get(n - 1);
        float prevDist = nx * prev.x + ny * prev.y + nz * prev.z;
        boolean prevIn = prevDist >= -1.0e-5f;

        for (int i = 0; i < n; i++) {
            VertexUV curr = poly.get(i);
            float currDist = nx * curr.x + ny * curr.y + nz * curr.z;
            boolean currIn = currDist >= -1.0e-5f;

            if (currIn) {
                if (!prevIn) {
                    float t = prevDist / (prevDist - currDist);
                    out.add(lerp(prev, curr, t));
                }
                out.add(curr);
            } else if (prevIn) {
                float t = prevDist / (prevDist - currDist);
                out.add(lerp(prev, curr, t));
            }

            prev = curr;
            prevDist = currDist;
            prevIn = currIn;
        }
        return out;
    }

    private static List<VertexUV> clipAgainstPlane(List<VertexUV> poly, InsideCheck check, Intersector intersector) {
        int n = poly.size();
        List<VertexUV> out = new ArrayList<>(n + 2);
        VertexUV prev = poly.get(n - 1);
        boolean prevIn = check.isInside(prev);
        for (int i = 0; i < n; i++) {
            VertexUV curr = poly.get(i);
            boolean currIn = check.isInside(curr);
            if (currIn) {
                if (!prevIn) {
                    out.add(intersector.intersect(prev, curr));
                }
                out.add(curr);
            } else if (prevIn) {
                out.add(intersector.intersect(prev, curr));
            }
            prev = curr;
            prevIn = currIn;
        }
        return out;
    }

    private static VertexUV lerp(VertexUV a, VertexUV b, float t) {
        float clamped = Math.max(0.0f, Math.min(1.0f, t));
        return new VertexUV(
                a.x + (b.x - a.x) * clamped,
                a.y + (b.y - a.y) * clamped,
                a.z + (b.z - a.z) * clamped,
                a.u + (b.u - a.u) * clamped,
                a.v + (b.v - a.v) * clamped
        );
    }
}
