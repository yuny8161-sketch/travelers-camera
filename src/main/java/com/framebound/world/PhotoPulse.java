package com.framebound.world;

/** A single soft attack and longer decay, measured from the moment the iris starts opening. */
public final class PhotoPulse {
    private PhotoPulse() {}

    public static float strength(long elapsed, int duration) {
        if (elapsed <= 0 || elapsed >= duration || duration <= 240) return 0;
        float t = elapsed < 240 ? elapsed / 240f : (duration - elapsed) / (duration - 240f);
        return t * t * (3 - 2 * t);
    }
}
