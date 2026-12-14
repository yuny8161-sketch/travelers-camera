package com.framebound.world;

public final class PhotoEntryTransitionMath {
    private PhotoEntryTransitionMath() {}
    public enum Phase { APPROACH, HOLD_AND_TELEPORT, WAIT_READY, REVEAL_FADE_OUT }
    public record Rect(float x, float y, float w, float h) {
        public Rect mix(Rect end, float t) {
            return new Rect(x+(end.x-x)*t,y+(end.y-y)*t,w+(end.w-w)*t,h+(end.h-h)*t);
        }
        public Rect cover() {
            float width = Math.max(w,h*16/9);
            float height = width*9/16;
            return new Rect(x+(w-width)/2,y+(h-height)/2,width,height);
        }
    }
    public static float ease(float t) {
        t = Math.clamp(t,0f,1f);
        return t*t*(3-2*t);
    }
    public record Stride(double forward, double lift, double sway, float dissolve) {}

    public static Stride steps(float progress) {
        float t=Math.clamp(progress,0f,1f);
        double phase=2*Math.PI*t;
        double weight=Math.sin(phase);
        // Each planted foot slows the advance, then the opposite foot takes over.
        double advance=t-Math.sin(2*phase)/(4*Math.PI);
        return new Stride(advance,.034*weight*weight,.024*weight*weight*weight,
                ease((t-.62f)/.36f));
    }

    public static double cameraTravel(double distance) {
        return Math.clamp(distance-.17,0,1.55);
    }

    public static float alpha(long elapsed, boolean back) {
        return 1-ease(elapsed/(back ? 450f : 650f));
    }
    public static float zoom(float progress, boolean hand) {
        return 1-(hand ? .16f : .12f)*ease(progress);
    }
    public static boolean reveal(long elapsed, int stableTicks) {
        return elapsed>=1800 || (elapsed>=200 && stableTicks>=5);
    }
    public static boolean walk(boolean eligible, boolean sneaking, boolean gui, int cooldown,
                               double distance, double side, double vertical, double width, double height,
                               double facing, double forward) {
        return eligible && !sneaking && !gui && cooldown<=0 && distance>=0 && distance<.65
                && Math.abs(side)<width/2 && Math.abs(vertical)<height/2
                && facing>.55 && forward>.025;
    }
}
