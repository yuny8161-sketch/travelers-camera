package com.framebound.world;

import com.framebound.FrameStyle;
import com.framebound.PhotoKind;

/** Client-independent selection rules and a two-part timeline separated by server travel. */
public final class Passage {
    public enum Effect { MIRROR, SHARDS, INK, STARS, CLOCK, FRAMES, FLIGHT }
    // FLIGHT remains archived with its renderer and assets.
    public static final java.util.List<Effect> PLAYABLE = java.util.Arrays.stream(Effect.values())
            .filter(effect -> effect != Effect.FLIGHT).toList();

    public enum Source { FRAME, ALBUM, STAND, PRINT }

    public static Effect auto(Source source, PhotoKind kind, FrameStyle style, boolean portal) {
        if (source != Source.FRAME) return Effect.MIRROR;
        if (kind == PhotoKind.WARP) return Effect.CLOCK;
        if (source == Source.FRAME && style == FrameStyle.AMETHYST) return Effect.FRAMES;
        return portal ? Effect.MIRROR : Effect.INK;
    }

    private final long start;
    private final int before, after;
    private long sent = -1, ready = -1;

    public Passage(long start, boolean quick) {
        this(start, quick, false);
    }

    public Passage(long start, boolean quick, boolean flightEntry) {
        this.start = start;
        if (flightEntry) {
            // Wait between the approach and the single unfold, never mid-fold.
            before = quick ? 2700 : 3900;
            after = quick ? 1800 : 2600;
            return;
        }
        before = quick ? 570 : 2080;
        after = quick ? 430 : 1320;
    }

    public boolean send(long now, boolean skip) {
        if (sent >= 0 || (!skip && now-start < before)) return false;
        sent = now;
        return true;
    }

    public boolean waiting() { return sent >= 0 && ready < 0; }

    public void arrive(long now) {
        if (waiting()) ready = now;
    }

    public boolean expired(long now) { return waiting() && now-sent >= 6000; }

    public float progress(long now) {
        if (ready >= 0) return .6f + .4f * Math.clamp((now-ready)/(float)after,0f,1f);
        if (waiting()) return .6f;
        return .6f * Math.clamp((now-start)/(float)before,0f,1f);
    }
}
