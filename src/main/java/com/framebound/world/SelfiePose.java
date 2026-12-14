package com.framebound.world;

import net.minecraft.world.phys.Vec3;

/** A front-facing orbit with pan measured as a fraction of camera distance. */
public record SelfiePose(float yaw, float pitch, double distance, double panX, double panY) {
    public SelfiePose {
        yaw = ((yaw % 360 + 540) % 360) - 180;
        pitch = Math.clamp(pitch, -75f, 75f);
        distance = Math.clamp(distance, .95, 8);
        panX = Math.clamp(panX, -.72, .72);
        panY = Math.clamp(panY, -.42, .42);
    }

    public static SelfiePose front(float playerYaw) {
        return new SelfiePose(playerYaw + 180, 8, 2.65, 0, 0);
    }

    public SelfiePose turn(double dx, double dy) {
        return new SelfiePose((float)(yaw+dx), (float)(pitch+dy), distance, panX, panY);
    }

    public SelfiePose move(double depth, double horizontal, double vertical) {
        return new SelfiePose(yaw, pitch, distance+depth, panX+horizontal, panY+vertical);
    }

    public Vec3 look() {
        double y=Math.toRadians(yaw), p=Math.toRadians(pitch);
        return new Vec3(-Math.sin(y)*Math.cos(p), -Math.sin(p), Math.cos(y)*Math.cos(p));
    }

    public Vec3 position(Vec3 target) {
        Vec3 forward=look();
        Vec3 right=forward.cross(new Vec3(0,1,0)).normalize();
        Vec3 up=right.cross(forward);
        return target.add(right.scale(panX*distance)).add(up.scale(panY*distance))
                .subtract(forward.scale(distance));
    }
}
