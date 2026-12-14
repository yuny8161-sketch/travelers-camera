package com.framebound.world;

/** Milliseconds from exposure. Keep the iris shut until the last panorama face is safe. */
public final class PhotoShotMath {
    private PhotoShotMath() {}

    public record Frame(float closure, float reveal, float tuck, boolean done) {}

    public static Frame sample(long elapsed, long finishedAt) {
        long openAt = finishedAt < 0 ? Long.MAX_VALUE : Math.max(200, finishedAt);
        long sinceOpen = elapsed < openAt ? 0 : elapsed - openAt;
        float close = smooth(elapsed / 165f);
        float open = smooth(sinceOpen / 245f);
        return new Frame(close * (1 - open), smooth((sinceOpen - 160) / 290f),
                smooth((sinceOpen - 950) / 350f), sinceOpen >= 1300);
    }

    private static float smooth(float value) {
        float x = Math.clamp(value, 0f, 1f);
        return x * x * (3 - 2 * x);
    }
}
