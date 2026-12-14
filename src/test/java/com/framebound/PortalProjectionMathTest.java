package com.framebound;

import com.framebound.world.FrameboundSavedData;
import com.framebound.world.GalleryClusterManager;
import com.framebound.world.PaintingViewpointManager;
import com.framebound.world.PortalDepthMath;
import com.framebound.world.PortalProjectionMath;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Rotation;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PortalProjectionMathTest {
    @Test
    void depthEncodingAndSamplingSupportsBothV1AndV2WithBackFace() {
        byte[] depth = new byte[PortalDepthMath.DEPTH_PAYLOAD_BYTES];
        depth[0] = (byte) PortalDepthMath.DEPTH_VERSION;
        depth[1] = (byte) PortalDepthMath.DEPTH_GRID;
        java.util.Arrays.fill(depth, PortalDepthMath.DEPTH_HEADER_BYTES, depth.length, (byte) 255);

        assertEquals(0, PortalDepthMath.encodeDepth(0.0f));
        assertEquals(20, PortalDepthMath.encodeDepth(10.0f));
        assertEquals((byte) 255, PortalDepthMath.encodeDepth(Float.POSITIVE_INFINITY));
        assertEquals(10.0f, PortalDepthMath.decodeDepth((byte) 20), 0.01f);
        assertTrue(Float.isInfinite(PortalDepthMath.decodeDepth((byte) 255)));

        int centerCell = PortalDepthMath.DEPTH_GRID / 2;
        int frontIdx = PortalDepthMath.DEPTH_HEADER_BYTES
                + (PortalDepthMath.FACE_FRONT * PortalDepthMath.DEPTH_GRID + centerCell) * PortalDepthMath.DEPTH_GRID
                + centerCell;
        depth[frontIdx] = PortalDepthMath.encodeDepth(14.5f);

        int backIdx = PortalDepthMath.DEPTH_HEADER_BYTES
                + (PortalDepthMath.FACE_BACK * PortalDepthMath.DEPTH_GRID + centerCell) * PortalDepthMath.DEPTH_GRID
                + centerCell;
        depth[backIdx] = PortalDepthMath.encodeDepth(19.0f);

        assertEquals(14.5f, PortalDepthMath.sampleDepth(depth, 0.0f, 0.0f, -20.0f), 0.01f);
        assertEquals(19.0f, PortalDepthMath.sampleDepth(depth, 0.0f, 0.0f, +20.0f), 0.01f);
        assertTrue(Float.isInfinite(PortalDepthMath.sampleDepth(depth, 10.0f, 0.0f, -2.0f)));

        // Legacy v1 5-face payload decodes front/sides cleanly and returns infinite for BACK face
        byte[] legacy = new byte[PortalDepthMath.DEPTH_HEADER_BYTES
                + PortalDepthMath.LEGACY_FACE_COUNT * PortalDepthMath.DEPTH_GRID * PortalDepthMath.DEPTH_GRID];
        legacy[0] = (byte) PortalDepthMath.DEPTH_VERSION_V1;
        legacy[1] = (byte) PortalDepthMath.DEPTH_GRID;
        java.util.Arrays.fill(legacy, PortalDepthMath.DEPTH_HEADER_BYTES, legacy.length, (byte) 255);
        legacy[frontIdx] = PortalDepthMath.encodeDepth(11.0f);
        assertEquals(11.0f, PortalDepthMath.sampleDepth(legacy, 0.0f, 0.0f, -15.0f), 0.01f);
        assertTrue(Float.isInfinite(PortalDepthMath.sampleDepth(legacy, 0.0f, 0.0f, +15.0f)));
    }

    @Test
    void faceUvAndDirectionMatchSeamlesslyAcrossAllSixFaces() {
        int[] faces = {
                PortalDepthMath.FACE_FRONT,
                PortalDepthMath.FACE_LEFT,
                PortalDepthMath.FACE_RIGHT,
                PortalDepthMath.FACE_UP,
                PortalDepthMath.FACE_DOWN,
                PortalDepthMath.FACE_BACK
        };
        float[] testCoords = {0.15f, 0.5f, 0.85f};
        for (int face : faces) {
            for (float u : testCoords) {
                for (float v : testCoords) {
                    PortalDepthMath.Vec3f dir = PortalDepthMath.faceUvToDirection(face, u, v);
                    PortalDepthMath.FaceUv back = PortalDepthMath.directionToFaceUv(dir.x(), dir.y(), dir.z());
                    assertEquals(face, back.face(), "Face mismatch for face " + face + " (" + u + "," + v + ")");
                    assertEquals(u, back.u(), 1.0e-4f);
                    assertEquals(v, back.v(), 1.0e-4f);
                }
            }
        }

        // Verify shared seam: FRONT top edge (v=0) matches UP bottom edge (v=1)
        PortalDepthMath.Vec3f frontTop = PortalDepthMath.faceUvToDirection(PortalDepthMath.FACE_FRONT, 0.35f, 0.0f);
        PortalDepthMath.Vec3f upBottom = PortalDepthMath.faceUvToDirection(PortalDepthMath.FACE_UP, 0.35f, 1.0f);
        assertEquals(frontTop.x(), upBottom.x(), 1.0e-5f);
        assertEquals(frontTop.y(), upBottom.y(), 1.0e-5f);
        assertEquals(frontTop.z(), upBottom.z(), 1.0e-5f);

        // Verify FRONT right edge (u=1) matches RIGHT deep edge (u=0)
        PortalDepthMath.Vec3f frontRight = PortalDepthMath.faceUvToDirection(PortalDepthMath.FACE_FRONT, 1.0f, 0.4f);
        PortalDepthMath.Vec3f rightDeep = PortalDepthMath.faceUvToDirection(PortalDepthMath.FACE_RIGHT, 0.0f, 0.4f);
        assertEquals(frontRight.x(), rightDeep.x(), 1.0e-5f);
        assertEquals(frontRight.y(), rightDeep.y(), 1.0e-5f);
        assertEquals(frontRight.z(), rightDeep.z(), 1.0e-5f);

        // Verify RIGHT near edge (u=1) matches BACK left edge (u=0) and BACK right edge (u=1) matches LEFT near edge (u=0)
        PortalDepthMath.Vec3f rightNear = PortalDepthMath.faceUvToDirection(PortalDepthMath.FACE_RIGHT, 1.0f, 0.4f);
        PortalDepthMath.Vec3f backLeft = PortalDepthMath.faceUvToDirection(PortalDepthMath.FACE_BACK, 0.0f, 0.4f);
        assertEquals(rightNear.x(), backLeft.x(), 1.0e-5f);
        assertEquals(rightNear.y(), backLeft.y(), 1.0e-5f);
        assertEquals(rightNear.z(), backLeft.z(), 1.0e-5f);

        PortalDepthMath.Vec3f backRight = PortalDepthMath.faceUvToDirection(PortalDepthMath.FACE_BACK, 1.0f, 0.4f);
        PortalDepthMath.Vec3f leftNear = PortalDepthMath.faceUvToDirection(PortalDepthMath.FACE_LEFT, 0.0f, 0.4f);
        assertEquals(backRight.x(), leftNear.x(), 1.0e-5f);
        assertEquals(backRight.y(), leftNear.y(), 1.0e-5f);
        assertEquals(backRight.z(), leftNear.z(), 1.0e-5f);
    }

    @Test
    void polygonClipperCropsInsideWindowAndClipsBehindPlane() {
        float halfW = 1.4f;
        float halfH = 0.9f;
        float zCanvas = 0.025f;

        List<PortalProjectionMath.VertexUV> giant = List.of(
                new PortalProjectionMath.VertexUV(-10f, 10f, -10f, 0f, 0f),
                new PortalProjectionMath.VertexUV(-10f, -10f, -10f, 0f, 1f),
                new PortalProjectionMath.VertexUV(10f, -10f, -10f, 1f, 1f),
                new PortalProjectionMath.VertexUV(10f, 10f, -10f, 1f, 0f)
        );
        List<PortalProjectionMath.VertexUV> clipped = PortalProjectionMath.clipPolygonBehindWindow(
                giant, 0.2f, -0.1f, 2.0f, halfW, halfH, zCanvas);
        assertFalse(clipped.isEmpty());
        for (PortalProjectionMath.VertexUV v : clipped) {
            assertTrue(v.x() >= -halfW - 1.0e-4f && v.x() <= halfW + 1.0e-4f);
            assertTrue(v.y() >= -halfH - 1.0e-4f && v.y() <= halfH + 1.0e-4f);
            assertEquals(zCanvas, v.z(), 1.0e-5f);
        }

        // Rotated BACK face centered around zCanvas spans +z/+x and must survive behind-window clipping
        float d = 4.0f;
        List<PortalProjectionMath.VertexUV> straddlingSide = List.of(
                new PortalProjectionMath.VertexUV(-d, +d, zCanvas + d, 0f, 0f),
                new PortalProjectionMath.VertexUV(-d, -d, zCanvas + d, 0f, 1f),
                new PortalProjectionMath.VertexUV(-d, -d, zCanvas - d, 1f, 1f),
                new PortalProjectionMath.VertexUV(-d, +d, zCanvas - d, 1f, 0f)
        );
        List<PortalProjectionMath.VertexUV> straddlingClipped = PortalProjectionMath.clipPolygonBehindWindow(
                straddlingSide, 2.2f, 0.0f, 2.0f, halfW, halfH, zCanvas);
        assertFalse(straddlingClipped.isEmpty());

        // Polygon wholly in front of the canvas must be rejected
        List<PortalProjectionMath.VertexUV> inFront = List.of(
                new PortalProjectionMath.VertexUV(-1f, 1f, zCanvas + 1f, 0f, 0f),
                new PortalProjectionMath.VertexUV(-1f, -1f, zCanvas + 1f, 0f, 1f),
                new PortalProjectionMath.VertexUV(1f, -1f, zCanvas + 1f, 1f, 1f),
                new PortalProjectionMath.VertexUV(1f, 1f, zCanvas + 1f, 1f, 0f)
        );
        assertTrue(PortalProjectionMath.clipPolygonBehindWindow(
                inFront, 0f, 0f, 2f, halfW, halfH, zCanvas).isEmpty());
    }

    @Test
    void gimbalRotationAndTrackingTargetsFull360WithoutArtifacts() {
        // Target directly to the right (+10, 0, 0) rotates into -Z with +90 deg yaw
        PortalProjectionMath.GimbalPose rightPose = PortalProjectionMath.computeGimbalTarget(10.0f, 0.65f, 0.0f, true);
        assertEquals(90.0f, rightPose.yawDeg(), 0.5f);
        assertEquals(0.0f, rightPose.pitchDeg(), 0.5f);
        PortalProjectionMath.Vec3f rotated = PortalProjectionMath.rotateGimbal(
                10.0f, 0.0f, 0.0f, rightPose.yawDeg(), rightPose.pitchDeg());
        assertEquals(0.0f, rotated.x(), 0.1f);
        assertEquals(-10.0f, rotated.z(), 0.1f);

        // Target directly behind camera (0, 0.65, relForward=-12) turns 180 deg in 6-face mode
        PortalProjectionMath.GimbalPose backPose = PortalProjectionMath.computeGimbalTarget(0.0f, 0.65f, -12.0f, true);
        assertEquals(180.0f, Math.abs(backPose.yawDeg()), 0.5f);
        PortalProjectionMath.Vec3f backRot = PortalProjectionMath.rotateGimbal(
                0.0f, 0.0f, 12.0f, backPose.yawDeg(), backPose.pitchDeg());
        assertEquals(-12.0f, backRot.z(), 0.2f);

        // Legacy 5-face clamps yaw to <= 72 deg
        PortalProjectionMath.GimbalPose clamped = PortalProjectionMath.computeGimbalTarget(0.0f, 0.65f, -12.0f, false);
        assertTrue(Math.abs(clamped.yawDeg()) <= 72.01f);

        // Distance beyond 10 blocks zooms in smoothly up to 1.85x
        PortalProjectionMath.GimbalPose farPose = PortalProjectionMath.computeGimbalTarget(0.0f, 0.65f, 40.0f, true);
        assertTrue(farPose.zoom() > 1.75f && farPose.zoom() <= 1.85f);
    }

    @Test
    void viewpointDirectorScoringAndClusterRotationRoundTripWorkCleanly() {
        // Prefers clear LOS camera at 12 blocks over blocked camera at 3 blocks
        List<PaintingViewpointManager.CandidateScore> candidates = List.of(
                new PaintingViewpointManager.CandidateScore(0, false, 3.0),
                new PaintingViewpointManager.CandidateScore(1, true, 12.0),
                new PaintingViewpointManager.CandidateScore(2, true, 11.2)
        );
        assertEquals(1, PaintingViewpointManager.selectBestViewpointIndex(candidates, 1));
        assertEquals(2, PaintingViewpointManager.selectBestViewpointIndex(candidates, 0));

        // Canonical <-> rotated cluster round-trip across all 4 rotations
        UUID vpId = UUID.randomUUID();
        FrameboundSavedData.MemorySlotData slot = new FrameboundSavedData.MemorySlotData(
                0, vpId, 0, 80, 0, -32, 32, -32, 32, 32, 50, 120,
                35.0f, 0.0f, 1.0f, 70.0f, 32, 16, 115, true, "minecraft:plains",
                6000L, 0.0f, 0.0f, "Test", "", new HashSet<>()
        );
        FrameboundSavedData.MemoryViewpoint vp = new FrameboundSavedData.MemoryViewpoint(
                UUID.randomUUID(), 4.5, 2.0, -7.25, -25.0f, "#2", false
        );

        for (Rotation rot : Rotation.values()) {
            float islandYaw = GalleryClusterManager.alignedYaw(slot.yaw, rot);
            FrameboundSavedData.GalleryIslandNode island = new FrameboundSavedData.GalleryIslandNode(
                    UUID.randomUUID(), 0.0, 64.0, 0.0, Direction.SOUTH,
                    0, vpId, "Test",
                    500, 96, -4096, rot, islandYaw,
                    28, 34, -260, -252
            );
            PaintingViewpointManager.WorldViewpointPose worldPose =
                    PaintingViewpointManager.toWorldPose(slot, island, vp);
            FrameboundSavedData.MemoryViewpoint roundTrip = PaintingViewpointManager.fromWorldPose(
                    vp.viewpointId, slot, island,
                    worldPose.eyeX(), worldPose.eyeY() - 1.62, worldPose.eyeZ(),
                    worldPose.yaw(), vp.label, false
            );
            assertEquals(vp.relX, roundTrip.relX, 1.0e-5);
            assertEquals(vp.relY, roundTrip.relY, 1.0e-5);
            assertEquals(vp.relZ, roundTrip.relZ, 1.0e-5);
            assertEquals(vp.relYaw, roundTrip.relYaw, 1.0e-3f);
        }
    }

    @Test
    void calibratedBoxDepthMaintainsOneToOneScaleAndMatchesPlayerDepth() {
        float[] halfHeights = {0.432f, 0.932f};
        for (float innerHalfH : halfHeights) {
            float d = PortalProjectionMath.computeCalibratedBoxDepth(innerHalfH * 16f / 9f, innerHalfH);
            float refDist = 1.5f + innerHalfH * 2.0f;
            float effectiveTan = innerHalfH * (1.0f / refDist + 1.0f / d);
            assertEquals(0.70f, effectiveTan, 0.02f);

            float matched = PortalProjectionMath.computeRayMatchedPlayerDepth(20.0f, refDist, d);
            assertTrue(matched > 20.0f);
        }
    }

    @Test
    void everyFrameKeepsCornersInsideAndExchangesPortraitAndLandscapeAxes() {
        for (PhotoFrameSize size : PhotoFrameSize.values()) {
            float w = size.widthBlocks() / 2f - .068f;
            float h = size.heightBlocks() / 2f - .068f;
            float depth = PortalProjectionMath.computeCalibratedBoxDepth(w, h);
            assertTrue(depth > Math.max(w, h), size.name());
            for (float yaw : new float[]{-120, -45, 0, 20, 72}) {
                for (float pitch : new float[]{-65, 0, 38}) {
                    var pose = new PortalProjectionMath.GimbalPose(yaw, pitch, 1);
                    float safe = PortalProjectionMath.windowDepth(w, h, pose);
                    for (float x : new float[]{-w, w}) {
                        var unpitched = PortalProjectionMath.rotateGimbal(x, h, 0, 0, -pitch);
                        var corner = PortalProjectionMath.rotateGimbal(x, unpitched.y(), unpitched.z(), -yaw, 0);
                        assertTrue(safe > Math.max(Math.abs(corner.x()), Math.max(Math.abs(corner.y()), Math.abs(corner.z()))));
                    }
                }
            }
            assertEquals(depth, PortalProjectionMath.computeCalibratedBoxDepth(h, w), 1e-5f);
            float wider = PortalProjectionMath.computeCalibratedBoxDepth(w + .5f, h);
            assertTrue(wider > depth, size.name());
        }
    }

    @Test
    void squareSceneDetailsStaySquareInEveryWindow() {
        for (PhotoFrameSize size : PhotoFrameSize.values()) {
            float w = size.widthBlocks() / 2f - .068f;
            float h = size.heightBlocks() / 2f - .068f;
            float d = PortalProjectionMath.computeCalibratedBoxDepth(w, h);
            float z = .02725f;
            float r = .1f * d;
            var square = List.of(
                    new PortalProjectionMath.VertexUV(-r, -r, z-d, 0, 1),
                    new PortalProjectionMath.VertexUV(r, -r, z-d, 1, 1),
                    new PortalProjectionMath.VertexUV(r, r, z-d, 1, 0),
                    new PortalProjectionMath.VertexUV(-r, r, z-d, 0, 0));
            for (float distance : new float[]{.4f, 2, 7}) {
                var result = PortalProjectionMath.clipPolygonBehindWindow(
                        square, .1f, -.05f, z+distance, w, h, z);
                assertEquals(4, result.size(), size.name());
                float side = 2 * r * distance / (distance + d);
                assertEquals(side, result.get(1).x() - result.get(0).x(), 1e-5f);
                assertEquals(side, result.get(2).y() - result.get(1).y(), 1e-5f);
            }
        }
    }
}
