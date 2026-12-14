package com.framebound;

import com.framebound.world.SelfiePose;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SelfiePoseTest {
    @Test void cameraFacesPlayerFromFront() {
        Vec3 target = new Vec3(13, 70, -21);
        for (int yaw : new int[]{0, 90, 180, 270}) {
            SelfiePose pose = SelfiePose.front(yaw);
            Vec3 camera = pose.position(target);
            assertEquals(2.65, camera.distanceTo(target), 1e-6);
            assertEquals(1, target.subtract(camera).normalize().dot(pose.look()), 1e-6);
            assertTrue(camera.subtract(target).dot(Vec3.directionFromRotation(0, yaw)) > 2.5);
        }
    }

    @Test void panFollowsCameraAxesAndPreservesFocus() {
        SelfiePose pose = SelfiePose.front(0).turn(0, -8).move(0, .2, .1);
        Vec3 camera = pose.position(Vec3.ZERO);
        assertEquals(.53, camera.x, 1e-6);
        assertEquals(.265, camera.y, 1e-6);
        assertEquals(-pose.distance(), camera.dot(pose.look()), 1e-6);
    }

    @Test void orbitAndDollyStayWithinLimits() {
        SelfiePose pose = SelfiePose.front(0).turn(-370, 200).move(-20, 1, -1);
        assertEquals(170, pose.yaw());
        assertEquals(75, pose.pitch());
        assertEquals(.95, pose.distance());
        assertEquals(.72, pose.panX());
        assertEquals(-.42, pose.panY());
        assertEquals(8, pose.move(99, 0, 0).distance());
        assertEquals(-75, pose.turn(0, -999).pitch());
    }
}
