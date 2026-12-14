package com.framebound.world;

/**
 * Pure math utilities for the 6-face panorama cubemap layout (FRONT, LEFT, RIGHT, UP, DOWN, BACK)
 * and compact terrain depth map encoding/sampling used for live player occlusion.
 *
 * Frame-local direction convention:
 *   +X = right across the painting
 *   +Y = up across the painting
 *   -Z = forward deep into the painting
 */
public final class PortalDepthMath {
    public static final int FACE_FRONT = 0;
    public static final int FACE_LEFT = 1;
    public static final int FACE_RIGHT = 2;
    public static final int FACE_UP = 3;
    public static final int FACE_DOWN = 4;
    public static final int FACE_BACK = 5;
    public static final int LEGACY_FACE_COUNT = 5;
    public static final int FACE_COUNT = 6;

    public static final int DEPTH_VERSION_V1 = 1;
    public static final int DEPTH_VERSION = 2;
    public static final int DEPTH_GRID = 32;
    public static final int DEPTH_HEADER_BYTES = 2;
    public static final int DEPTH_PAYLOAD_BYTES = DEPTH_HEADER_BYTES + FACE_COUNT * DEPTH_GRID * DEPTH_GRID;
    public static final float DEPTH_STEP_BLOCKS = 0.5f;
    public static final float DEPTH_MAX_BLOCKS = 127.0f;

    private PortalDepthMath() {
    }

    public record FaceUv(int face, float u, float v) {
    }

    public record Vec3f(float x, float y, float z) {
    }

    public static byte encodeDepth(float distBlocks) {
        if (!Float.isFinite(distBlocks) || distBlocks > DEPTH_MAX_BLOCKS) {
            return (byte) 255;
        }
        if (distBlocks <= 0.0f) {
            return 0;
        }
        int quantized = Math.round(distBlocks / DEPTH_STEP_BLOCKS);
        quantized = Math.max(0, Math.min(254, quantized));
        return (byte) quantized;
    }

    public static float decodeDepth(byte encoded) {
        int val = encoded & 0xFF;
        if (val >= 255) {
            return Float.POSITIVE_INFINITY;
        }
        return val * DEPTH_STEP_BLOCKS;
    }

    public static FaceUv directionToFaceUv(float dx, float dy, float dz) {
        float ax = Math.abs(dx);
        float ay = Math.abs(dy);
        float az = Math.abs(dz);

        if (az >= ax && az >= ay && dz < 0.0f) {
            float inv = 1.0f / (-dz);
            float u = 0.5f + 0.5f * (dx * inv);
            float v = 0.5f - 0.5f * (dy * inv);
            return new FaceUv(FACE_FRONT, clamp01(u), clamp01(v));
        }
        if (az >= ax && az >= ay && dz > 0.0f) {
            float inv = 1.0f / dz;
            float u = 0.5f - 0.5f * (dx * inv);
            float v = 0.5f - 0.5f * (dy * inv);
            return new FaceUv(FACE_BACK, clamp01(u), clamp01(v));
        }
        if (ax >= ay && ax >= az && dx < 0.0f) {
            float inv = 1.0f / (-dx);
            float u = 0.5f - 0.5f * (dz * inv);
            float v = 0.5f - 0.5f * (dy * inv);
            return new FaceUv(FACE_LEFT, clamp01(u), clamp01(v));
        }
        if (ax >= ay && ax >= az && dx > 0.0f) {
            float inv = 1.0f / dx;
            float u = 0.5f + 0.5f * (dz * inv);
            float v = 0.5f - 0.5f * (dy * inv);
            return new FaceUv(FACE_RIGHT, clamp01(u), clamp01(v));
        }
        if (ay >= ax && ay >= az && dy > 0.0f) {
            float inv = 1.0f / dy;
            float u = 0.5f + 0.5f * (dx * inv);
            float v = 0.5f - 0.5f * (dz * inv);
            return new FaceUv(FACE_UP, clamp01(u), clamp01(v));
        }
        if (ay >= ax && ay >= az && dy < 0.0f) {
            float inv = 1.0f / (-dy);
            float u = 0.5f + 0.5f * (dx * inv);
            float v = 0.5f + 0.5f * (dz * inv);
            return new FaceUv(FACE_DOWN, clamp01(u), clamp01(v));
        }
        return new FaceUv(FACE_FRONT, 0.5f, 0.5f);
    }

    public static Vec3f faceUvToDirection(int face, float u, float v) {
        float sx = 2.0f * u - 1.0f;
        float sy = 1.0f - 2.0f * v;
        float lx;
        float ly;
        float lz;
        switch (face) {
            case FACE_FRONT -> {
                lx = sx;
                ly = sy;
                lz = -1.0f;
            }
            case FACE_LEFT -> {
                lx = -1.0f;
                ly = sy;
                lz = -sx;
            }
            case FACE_RIGHT -> {
                lx = 1.0f;
                ly = sy;
                lz = sx;
            }
            case FACE_UP -> {
                lx = sx;
                ly = 1.0f;
                lz = sy;
            }
            case FACE_DOWN -> {
                lx = sx;
                ly = -1.0f;
                lz = -sy;
            }
            case FACE_BACK -> {
                lx = -sx;
                ly = sy;
                lz = 1.0f;
            }
            default -> {
                lx = sx;
                ly = sy;
                lz = -1.0f;
            }
        }
        float len = (float) Math.sqrt(lx * lx + ly * ly + lz * lz);
        if (len < 1.0e-6f) {
            return new Vec3f(0.0f, 0.0f, -1.0f);
        }
        return new Vec3f(lx / len, ly / len, lz / len);
    }

    public static float sampleDepth(byte[] depthData, float dx, float dy, float dz) {
        if (depthData == null || depthData.length < DEPTH_HEADER_BYTES) {
            return Float.POSITIVE_INFINITY;
        }
        int version = depthData[0] & 0xFF;
        int grid = depthData[1] & 0xFF;
        if (grid <= 0) {
            return Float.POSITIVE_INFINITY;
        }
        int faceCount;
        if (version == DEPTH_VERSION_V1) {
            faceCount = LEGACY_FACE_COUNT;
        } else if (version == DEPTH_VERSION) {
            faceCount = FACE_COUNT;
        } else {
            return Float.POSITIVE_INFINITY;
        }
        if (depthData.length < DEPTH_HEADER_BYTES + faceCount * grid * grid) {
            return Float.POSITIVE_INFINITY;
        }
        FaceUv fuv = directionToFaceUv(dx, dy, dz);
        if (fuv.face >= faceCount) {
            return Float.POSITIVE_INFINITY;
        }
        int gx = Math.min(grid - 1, Math.max(0, (int) (fuv.u * grid)));
        int gy = Math.min(grid - 1, Math.max(0, (int) (fuv.v * grid)));
        int idx = DEPTH_HEADER_BYTES + (fuv.face * grid + gy) * grid + gx;
        return decodeDepth(depthData[idx]);
    }

    private static float clamp01(float v) {
        return Math.max(0.0f, Math.min(1.0f, v));
    }
}
