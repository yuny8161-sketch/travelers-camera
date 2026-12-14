package com.framebound.world;

/** Camera-space poses for the two first-person item actions. */
public record HandMotion(float x, float y, float z, float pitch, float yaw, float roll,
                         float scale, float latch, float opening) {
    public static final int AIM_MS = 480, READ_MS = 860;
    private static float ease(float t) {
        t = Math.clamp(t,0f,1f);
        return t*t*(3-2*t);
    }

    public static HandMotion aim(long elapsed, int side) {
        float lift = ease(elapsed/405f);
        float focus = ease((elapsed-160)/320f);
        float arc = 4*lift*(1-lift);
        // Both hands use the same physical eyepiece, centred at (11.25,12.25,12.5).
        return new HandMotion(.56f*side*(1-lift)-.65f*3.25f/16*lift,
                -.4575f*(1-lift)-.65f*4.25f/16*lift+.075f*arc,
                -.72f+.425f*focus-.045f*arc,16*(1-lift),18*side*(1-lift),
                side*(-4*(1-lift)-8*arc),.65f,0,0);
    }

    public static HandMotion read(long elapsed, int side) {
        float lift=ease(elapsed/365f);
        float latch=ease((elapsed-135)/150f);
        float open=ease((elapsed-280)/490f);
        float approach=ease((elapsed-610)/250f);
        float scale=.62f+.12f*lift+.07f*approach;
        return new HandMotion(.56f*side*(1-lift)+scale*5.5f/16*open,
                -.4575f+.405f*lift+.0525f*approach,
                -.72f-.23f*lift+.235f*approach,22*(1-lift)-9*lift*(1-approach),
                -27*side*(1-lift),12*side*(1-lift),scale,latch,open);
    }
}
