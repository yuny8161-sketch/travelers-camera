package com.framebound.world;

/** One reversible timeline for the brass clasp, rigid cover and reading interface. */
public final class AlbumMotion {
    private static final int OPEN_MS = 750;
    private static final int CLOSE_MS = 500;
    private static final float FLAT = .8f;
    private final long start;
    private long closeStart;
    private float from;
    private boolean closing;

    public AlbumMotion(long now) {
        start = now;
    }

    /** The held book has already swung open. Only blend in the controls. */
    public static AlbumMotion fromHand(long now) {
        return new AlbumMotion(now - Math.round(FLAT * OPEN_MS));
    }

    public boolean closing() { return closing; }

    public void close(long now) {
        if (closing) return;
        from = position(now);
        closing = true;
        closeStart = now;
    }

    public boolean ended(long now) {
        return closing && now - closeStart >= from * CLOSE_MS + 60;
    }

    public float position(long now) {
        return closing ? Math.max(0, from - (now - closeStart) / (float) CLOSE_MS)
                : Math.clamp((now - start) / (float) OPEN_MS, 0f, 1f);
    }

    public record Pose(float latch, float opening, float controls) {}

    public Pose pose(long now) {
        float t = position(now);
        return new Pose(smooth(t / .2f), smooth((t - .2f) / (FLAT - .2f)),
                smooth((t - FLAT) / (1 - FLAT)));
    }

    private static float smooth(float t) {
        t = Math.clamp(t, 0f, 1f);
        return t*t*(3-2*t);
    }

    public static float fit(int width, int height, int bookWidth, int bookHeight) {
        return Math.min(1f, Math.min(width / (bookWidth + 12f), height / (bookHeight + 12f)));
    }

    public static double unscale(double coordinate, int center, float scale) {
        return center + (coordinate - center) / scale;
    }
}
