package com.framebound.world;

import java.util.concurrent.ForkJoinPool;
import java.util.stream.IntStream;

/** Thin-lens inspired circle of confusion. Distances are in blocks, focal lengths in mm. */
public enum PortraitLens {
    OFF(0, 0), STANDARD(50, 2.8), PORTRAIT(85, 1.4), WIDE(35, 5.6);

    public final int mm;
    public final double aperture;
    private static final int LIMIT = 42;
    private static final int[][] SPANS = new int[LIMIT + 1][LIMIT + 1];
    private static final float[] WEIGHT = new float[LIMIT + 1];
    private static final ForkJoinPool WORKERS = new ForkJoinPool(
            Math.min(4, Runtime.getRuntime().availableProcessors()));

    static {
        // Exact horizontal spans of each aperture disc. Every source pixel contributes.
        for (int r = 1; r <= LIMIT; r++) {
            int area = 0;
            for (int dy = 0; dy <= r; dy++) {
                int half = (int)Math.sqrt((r + .35) * (r + .35) - dy * dy);
                SPANS[r][dy] = half;
                area += (2 * half + 1) * (dy == 0 ? 1 : 2);
            }
            WEIGHT[r] = 1f / area;
        }
    }

    PortraitLens(int mm, double aperture) {
        this.mm = mm;
        this.aperture = aperture;
    }

    public PortraitLens next() {
        return values()[(ordinal() + 1) % values().length];
    }

    public float zoom(float base) {
        return this == OFF ? base : Math.min(4f, base * mm / 35f);
    }

    public static float depth(float sample, float far) {
        return (float)(.05 * far / (far * (1.0 - sample) + .05 * sample));
    }

    public float scale(float focus, int height) {
        if (this == OFF || !(focus > 0)) return 0;
        return (float)(height * mm * mm / (36 * aperture * Math.max(100, focus * 1000 - mm)));
    }

    public int radius(float z, float focus, int height, float tolerance) {
        if (this == OFF || !(z > 0) || !(focus > 0)) return 0;
        double separation = Math.max(0, Math.abs(z - focus) - tolerance);
        double pixels = scale(focus, height) * separation / z;
        int radius = (int)Math.min(LIMIT, Math.round(pixels));
        return z < focus ? -radius : radius;
    }

    /** ABGR input is left intact until all rows have finished. Negative radii are foreground. */
    public int[] expose(int[] color, float[] depth, int w, int h, float focus, float tolerance) {
        if (this == OFF) return color;
        byte[] radii = new byte[color.length];
        int max = 0;
        for (int i = 0; i < color.length; i++) {
            int radius = radius(depth[i], focus, h, tolerance);
            radii[i] = (byte)radius;
            max = Math.max(max, Math.abs(radius));
        }
        if (max == 0) return color;
        final int reach = max;
        int[] output = new int[color.length];
        WORKERS.submit(() -> IntStream.range(0, h).parallel().forEach(y ->
                row(color, radii, output, w, h, y, reach))).join();
        return output;
    }

    private static void row(int[] src, byte[] radii, int[] out, int w, int h, int y, int reach) {
        // Difference arrays accumulate entire disc spans in constant time, separately by depth.
        float[] sums = new float[(w + 1) * 8];
        for (int sy = Math.max(0, y - reach); sy <= Math.min(h - 1, y + reach); sy++) {
            int dy = Math.abs(sy - y);
            for (int x = 0, i = sy * w; x < w; x++, i++) {
                int signed = radii[i], r = Math.abs(signed);
                if (r == 0 || r < dy) continue;
                int dx = SPANS[r][dy], layer = signed < 0 ? 4 : 0;
                int a = Math.max(0, x - dx) * 8 + layer;
                int b = Math.min(w, x + dx + 1) * 8 + layer;
                int c = src[i], red = c & 255, green = c >>> 8 & 255, blue = c >>> 16 & 255;
                float weight = WEIGHT[r];
                // Approximate linear light, with extra energy for bright lanterns and sun glints.
                float light = Math.max(0, (red + green + blue) - 570) / 195f;
                weight *= 1 + 2 * light * light;
                float gain = weight;
                float cr = red * red * gain, cg = green * green * gain, cb = blue * blue * gain;
                sums[a] += weight; sums[b] -= weight;
                sums[a+1] += cr; sums[b+1] -= cr;
                sums[a+2] += cg; sums[b+2] -= cg;
                sums[a+3] += cb; sums[b+3] -= cb;
            }
        }
        float[] acc = new float[8];
        for (int x = 0, i = y * w; x < w; x++, i++) {
            for (int k = 0; k < 8; k++) acc[k] += sums[x * 8 + k];
            int layer = radii[i] < 0 ? 4 : 0;
            float mass = acc[layer];
            if (radii[i] == 0 || mass < .00001f) {
                out[i] = src[i];
                continue;
            }
            float near = layer == 0 ? Math.clamp(acc[4], 0f, 1f) : 0;
            int pixel = 0xff000000;
            for (int k = 1; k <= 3; k++) {
                float value = acc[layer+k] / mass;
                if (near > .0001f) value += near * (acc[4+k] / acc[4] - value);
                pixel |= Math.clamp((int)(Math.sqrt(Math.max(0, value)) + .5), 0, 255) << (8 * (k - 1));
            }
            out[i] = pixel;
        }
    }
}
