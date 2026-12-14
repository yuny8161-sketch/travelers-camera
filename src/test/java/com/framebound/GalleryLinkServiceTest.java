package com.framebound;

import com.framebound.world.FrameboundSavedData;
import com.framebound.world.GalleryClusterManager;
import com.framebound.world.GalleryLinkService;
import com.framebound.world.MemorySnapshotBuilder;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.AABB;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GalleryLinkServiceTest {
    @Test
    void detectsAdjacentFramesAcrossAllFourCardinalWalls() {
        // SOUTH-facing wall: viewer's right is +X (EAST)
        AABB southA = new AABB(10.0, 64.0, 10.0, 12.0, 66.0, 10.0625);
        AABB southRight = new AABB(12.0, 64.0, 10.0, 15.0, 65.0, 10.0625);
        AABB southLeft = new AABB(9.0, 64.5, 10.0, 10.0, 65.5, 10.0625);
        AABB southFar = new AABB(13.0, 64.0, 10.0, 14.0, 66.0, 10.0625);
        AABB southDifferentWall = new AABB(12.0, 64.0, 11.0, 14.0, 66.0, 11.0625);
        AABB southNoVerticalOverlap = new AABB(12.0, 67.0, 10.0, 14.0, 68.0, 10.0625);

        assertEquals(1, GalleryLinkService.matchNeighborDirection(Direction.SOUTH, southA, southRight));
        assertEquals(-1, GalleryLinkService.matchNeighborDirection(Direction.SOUTH, southA, southLeft));
        assertEquals(0, GalleryLinkService.matchNeighborDirection(Direction.SOUTH, southA, southFar));
        assertEquals(0, GalleryLinkService.matchNeighborDirection(Direction.SOUTH, southA, southDifferentWall));
        assertEquals(0, GalleryLinkService.matchNeighborDirection(Direction.SOUTH, southA, southNoVerticalOverlap));

        // NORTH-facing wall: viewer's right is -X (WEST)
        AABB northA = new AABB(10.0, 64.0, 10.0, 12.0, 66.0, 10.0625);
        AABB northRight = new AABB(8.0, 64.0, 10.0, 10.0, 66.0, 10.0625);
        assertEquals(1, GalleryLinkService.matchNeighborDirection(Direction.NORTH, northA, northRight));
        assertEquals(-1, GalleryLinkService.matchNeighborDirection(Direction.NORTH, northRight, northA));

        // EAST-facing wall: viewer's right is -Z (NORTH)
        AABB eastA = new AABB(10.0, 64.0, 10.0, 10.0625, 66.0, 12.0);
        AABB eastRight = new AABB(10.0, 64.0, 8.0, 10.0625, 66.0, 10.0);
        assertEquals(1, GalleryLinkService.matchNeighborDirection(Direction.EAST, eastA, eastRight));
        assertEquals(-1, GalleryLinkService.matchNeighborDirection(Direction.EAST, eastRight, eastA));

        // WEST-facing wall: viewer's right is +Z (SOUTH)
        AABB westA = new AABB(10.0, 64.0, 10.0, 10.0625, 66.0, 12.0);
        AABB westRight = new AABB(10.0, 64.0, 12.0, 10.0625, 66.0, 14.0);
        assertEquals(1, GalleryLinkService.matchNeighborDirection(Direction.WEST, westA, westRight));
        assertEquals(-1, GalleryLinkService.matchNeighborDirection(Direction.WEST, westRight, westA));
    }

    @Test
    void computesSafeOppositeSideTargetWhenCrossingAdjacentPaintings() {
        var fromSlot = new FrameboundSavedData.MemorySlotData(
                0, UUID.randomUUID(), 0, 80, 0,
                -160, 160, -160, 160, 160, 0, 160,
                0.0f, 0.0f, 1.0f, 70.0f, 128, 28, 115, true, "minecraft:plains",
                6000L, 0f, 0f, "Left Scene", "", Set.of(), false,
                EdgeStyle.CLOUD_LANTERN, WeatherMode.AUTO, PhotoFilter.NONE, false
        );
        var toSlot = new FrameboundSavedData.MemorySlotData(
                1, UUID.randomUUID(), 2048, 80, 0,
                1888, 2208, -160, 160, 160, 0, 160,
                90.0f, 0.0f, 1.0f, 70.0f, 128, 28, 115, true, "minecraft:cherry_grove",
                6000L, 0f, 0f, "Right Scene", "", Set.of(), false,
                EdgeStyle.CHERRY_VEIL, WeatherMode.AUTO, PhotoFilter.NONE, false
        );

        // Exiting the RIGHT edge of slot 0 mid-way forward -> enters LEFT side of slot 1 cleanly inside bounds
        GalleryLinkService.CrossTarget target = GalleryLinkService.computeCrossEntryTarget(
                fromSlot, toSlot, -50.0, 48.0, 0.0f, true
        );
        double dx = target.x() - (toSlot.centerX + 0.5);
        double dz = target.z() - (toSlot.centerZ + 0.5);
        double signed = MemorySnapshotBuilder.signedDistanceInside(
                dx, dz, toSlot.yaw, toSlot.pitch, toSlot.maxRange, toSlot.coreRadius, toSlot.horizontalAngle);
        assertTrue(signed >= 5.0, "Cross target must land clearly inside neighbor interior, got " + signed);

        // Slot 1 yaw = 90 faces -X, so its LEFT side is +Z
        assertTrue(dz > 0.0, "Exiting right should enter neighbor's left (+Z for yaw=90) side, got dz=" + dz);
        assertEquals(90.0f, target.yaw(), 0.01f);
    }

    @Test
    void galleryClusterRotationAlignsAnyYawNorthAndRoundTripsOffsets() {
        float[] yaws = {0.0f, 35.0f, 90.0f, 145.0f, 180.0f, -90.0f, -40.0f, 250.0f};
        for (float yaw : yaws) {
            Rotation rot = GalleryClusterManager.rotationToAlignNorth(yaw);
            float aligned = GalleryClusterManager.alignedYaw(yaw, rot);
            // Aligned yaw should face roughly North (within +-46 deg of +-180)
            assertTrue(Math.abs(aligned) >= 134.0f, "Expected North-facing yaw from " + yaw + ", got " + aligned);

            int[] rotPt = GalleryClusterManager.rotateOffset(17, -42, rot);
            int[] back = GalleryClusterManager.unrotateOffset(rotPt[0], rotPt[1], rot);
            assertEquals(17, back[0]);
            assertEquals(-42, back[1]);
        }

        var leftSlot = new FrameboundSavedData.MemorySlotData(
                0, UUID.randomUUID(), 0, 80, 0,
                -100, 100, -100, 100, 100, 0, 160,
                0.0f, 0.0f, 1.0f, 70.0f, 96, 24, 110, true, "minecraft:plains",
                6000L, 0f, 0f, "Left", "", Set.of(), false,
                EdgeStyle.CLOUD_LANTERN, WeatherMode.AUTO, PhotoFilter.NONE, false
        );
        var rightSlot = new FrameboundSavedData.MemorySlotData(
                1, UUID.randomUUID(), 2048, 80, 0,
                1948, 2148, -100, 100, 100, 0, 160,
                -90.0f, 0.0f, 1.0f, 70.0f, 96, 24, 110, true, "minecraft:cherry_grove",
                6000L, 0f, 0f, "Right", "", Set.of(), false,
                EdgeStyle.CHERRY_VEIL, WeatherMode.AUTO, PhotoFilter.NONE, false
        );

        Rotation leftRot = GalleryClusterManager.rotationToAlignNorth(leftSlot.yaw);
        Rotation rightRot = GalleryClusterManager.rotationToAlignNorth(rightSlot.yaw);
        var leftExt = GalleryClusterManager.computeIslandExtents(
                leftSlot, leftRot, GalleryClusterManager.alignedYaw(leftSlot.yaw, leftRot));
        var rightExt = GalleryClusterManager.computeIslandExtents(
                rightSlot, rightRot, GalleryClusterManager.alignedYaw(rightSlot.yaw, rightRot));

        int sepChunks = GalleryClusterManager.computeMinSeparationChunks(leftExt, rightExt);
        int sepBlocks = sepChunks * 16;
        assertTrue(sepBlocks >= 64);

        int bridgeDz = GalleryClusterManager.pickBestBridgeZOffset(leftExt, rightExt, sepBlocks);
        int gap = (sepBlocks + rightExt.minXAt(bridgeDz)) - leftExt.maxXAt(bridgeDz);
        assertTrue(gap >= 16, "Islands must stay cleanly separated by sky chasm, gap=" + gap);
    }

    @Test
    void detectsVerticalAndMultiSmallWallContactsAndRejectsCorners() {
        // SOUTH wall: right is +X, up is +Y
        AABB big3x2 = new AABB(10.0, 64.0, 10.0, 13.0, 66.0, 10.0625);
        AABB smallTopRight = new AABB(13.0, 65.0, 10.0, 14.0, 66.0, 10.0625);
        AABB smallBotRight = new AABB(13.0, 64.0, 10.0, 14.0, 65.0, 10.0625);
        AABB above = new AABB(10.5, 66.0, 10.0, 12.5, 67.0, 10.0625);
        AABB below = new AABB(10.0, 62.0, 10.0, 12.0, 64.0, 10.0625);
        AABB diagonalCornerOnly = new AABB(13.0, 66.0, 10.0, 14.0, 67.0, 10.0625);

        var cTop = GalleryLinkService.matchWallContact(Direction.SOUTH, big3x2, smallTopRight);
        var cBot = GalleryLinkService.matchWallContact(Direction.SOUTH, big3x2, smallBotRight);
        var cUp = GalleryLinkService.matchWallContact(Direction.SOUTH, big3x2, above);
        var cDown = GalleryLinkService.matchWallContact(Direction.SOUTH, big3x2, below);
        var cCorner = GalleryLinkService.matchWallContact(Direction.SOUTH, big3x2, diagonalCornerOnly);

        assertEquals(GalleryLinkService.WallEdgeSide.RIGHT, cTop.side());
        assertEquals(GalleryLinkService.WallEdgeSide.RIGHT, cBot.side());
        assertTrue(cTop.contactCenterRatio() > cBot.contactCenterRatio(),
                "Top small frame must have higher wall contact ratio than bottom small frame");
        assertEquals(GalleryLinkService.WallEdgeSide.UP, cUp.side());
        assertEquals(GalleryLinkService.WallEdgeSide.DOWN, cDown.side());
        assertEquals(null, cCorner, "Diagonal corner-only contact must be rejected");
    }
}
