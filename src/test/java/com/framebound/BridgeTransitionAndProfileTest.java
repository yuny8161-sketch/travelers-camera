package com.framebound;

import com.framebound.world.BridgeAtmosphereMath;
import com.framebound.world.FrameboundSavedData;
import com.framebound.world.GalleryClusterManager;
import com.framebound.world.GalleryLinkService;
import net.minecraft.world.level.block.Rotation;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BridgeTransitionAndProfileTest {
    @Test
    void bridgeAtmosphereBlendsWrapAroundAndShortestPathSmoothly() {
        // Endpoints match exact source/target day times
        assertEquals(6000L, BridgeAtmosphereMath.blendDayTime(6000L, 18000L, 0.0));
        assertEquals(18000L, BridgeAtmosphereMath.blendDayTime(6000L, 18000L, 1.0));

        // Midnight wrap-around: 23000 -> 1000 goes +2000 ticks through 0 (not -22000)
        assertEquals(0L, BridgeAtmosphereMath.blendDayTime(23000L, 1000L, 0.5));
        assertEquals(0L, BridgeAtmosphereMath.blendDayTime(1000L, 23000L, 0.5));

        // Noon (6000) -> Midnight (18000) passes through sunset (12000)
        assertEquals(12000L, BridgeAtmosphereMath.blendDayTime(6000L, 18000L, 0.5));

        // Midnight (18000) -> Noon (6000) passes through sunrise (0)
        assertEquals(0L, BridgeAtmosphereMath.blendDayTime(18000L, 6000L, 0.5));

        // Symmetry / continuity across midpoint x
        long justBeforeMid = BridgeAtmosphereMath.blendDayTime(1000L, 13000L, 0.499);
        long justAfterMid = BridgeAtmosphereMath.blendDayTime(1000L, 13000L, 0.501);
        assertTrue(Math.abs(justAfterMid - justBeforeMid) <= 40L,
                "Time transition across bridge midpoint must be continuous, got " + justBeforeMid + " -> " + justAfterMid);
    }

    @Test
    void bridgeProfileConvergesAtBothEndpointsWithSmoothSteps() {
        // Level islands form a gentle arch above endpoint Y
        int[] flat = GalleryClusterManager.computeBridgeYProfile(80, 80, 24);
        assertEquals(25, flat.length);
        assertEquals(80, flat[0]);
        assertEquals(80, flat[24]);
        assertTrue(flat[12] >= 81, "Flat bridge should arch smoothly upward at midpoint");
        assertMaxStepAtMost(flat, 1);

        // Steep downhill (90 -> 70 over 26 blocks)
        int[] downhill = GalleryClusterManager.computeBridgeYProfile(90, 70, 26);
        assertEquals(90, downhill[0]);
        assertEquals(70, downhill[26]);
        assertMaxStepAtMost(downhill, 1);

        // Steep uphill (64 -> 86 over 24 blocks)
        int[] uphill = GalleryClusterManager.computeBridgeYProfile(64, 86, 24);
        assertEquals(64, uphill[0]);
        assertEquals(86, uphill[24]);
        assertMaxStepAtMost(uphill, 1);

        // Exact-limit slope (absDy == len) still reaches exact target endpoint
        int[] exactSlope = GalleryClusterManager.computeBridgeYProfile(70, 90, 20);
        assertEquals(70, exactSlope[0]);
        assertEquals(90, exactSlope[20]);
        assertMaxStepAtMost(exactSlope, 1);
    }

    @Test
    void alignedIslandYClampsExtremeAltitudeDifferencesWhilePreservingSmallOffsets() {
        // Small delta within +-10 preserves fast-path exact Y
        assertEquals(88, GalleryClusterManager.computeAlignedIslandY(88, 80, -64, 320));
        assertEquals(72, GalleryClusterManager.computeAlignedIslandY(72, 80, -64, 320));

        // Extreme mountain (y=210) next to beach (y=64) gets smoothly clamped to +-10 around anchor
        assertEquals(74, GalleryClusterManager.computeAlignedIslandY(210, 64, -64, 320));
        assertEquals(180, GalleryClusterManager.computeAlignedIslandY(64, 190, -64, 320));
    }

    @Test
    void doglegBridgeProgressAndSignWrappingBehaveCleanly() {
        // Straight X fallback
        assertEquals(0.0, BridgeAtmosphereMath.bridgeProgress2D(100, 50, 100, 120, 110, 50, 50), 0.001);
        assertEquals(0.5, BridgeAtmosphereMath.bridgeProgress2D(110, 50, 100, 120, 110, 50, 50), 0.001);
        assertEquals(1.0, BridgeAtmosphereMath.bridgeProgress2D(120, 50, 100, 120, 110, 50, 50), 0.001);

        // Dogleg: (0,0) -> (10,0) -> (10,20) -> (20,20), total length = 40
        assertEquals(0.0, BridgeAtmosphereMath.bridgeProgress2D(0, 0, 0, 20, 10, 0, 20), 0.001);
        assertEquals(0.25, BridgeAtmosphereMath.bridgeProgress2D(10, 0, 0, 20, 10, 0, 20), 0.001);
        assertEquals(0.50, BridgeAtmosphereMath.bridgeProgress2D(10, 10, 0, 20, 10, 0, 20), 0.001);
        assertEquals(0.75, BridgeAtmosphereMath.bridgeProgress2D(10, 20, 0, 20, 10, 0, 20), 0.001);
        assertEquals(1.0, BridgeAtmosphereMath.bridgeProgress2D(20, 20, 0, 20, 10, 0, 20), 0.001);

        String[] shortTitle = GalleryClusterManager.splitSignTitle("Sakura Valley");
        assertEquals("Sakura Valley", shortTitle[0]);
        assertEquals("", shortTitle[1]);

        String[] longCjk = GalleryClusterManager.splitSignTitle("樱花落雪的云海群峰展望台秘境之巅");
        assertTrue(longCjk[0].length() >= 7 && !longCjk[1].isEmpty());
        assertTrue(longCjk[1].endsWith("…"));
    }

    @Test
    void clusterLayoutMaintainsStrictSeparationAcrossVerticalBranchingAndGridTopologies() {
        var ext = makeExtents(96, 24);

        // 1) Vertical 2-frame column: 0 (Top) -> 1 (Bottom) along Z
        var vertRects = List.of(
                new GalleryLinkService.WallRect(0, 1, 1, 2),
                new GalleryLinkService.WallRect(0, 1, 0, 1)
        );
        var vertEdges = List.of(new GalleryLinkService.WallGraphEdge(0, 1, true, 0.5, 0.5));
        int[][] vertLayout = GalleryClusterManager.computeClusterLayout(vertRects, vertEdges, List.of(ext, ext), 0);
        assertValid2DLayout(vertLayout, List.of(ext, ext), vertEdges);
        assertTrue(vertLayout[1][1] > vertLayout[0][1], "Bottom wall frame must lie South (+Z) of Top frame");

        // 2) Large 3x2 touching 2 stacked 1x1 frames on its right edge
        var big2Rects = List.of(
                new GalleryLinkService.WallRect(0, 3, 0, 2),
                new GalleryLinkService.WallRect(3, 4, 1, 2),
                new GalleryLinkService.WallRect(3, 4, 0, 1)
        );
        var big2Edges = List.of(
                new GalleryLinkService.WallGraphEdge(0, 1, false, 0.75, 0.5),
                new GalleryLinkService.WallGraphEdge(0, 2, false, 0.25, 0.5)
        );
        int[][] big2Layout = GalleryClusterManager.computeClusterLayout(
                big2Rects, big2Edges, List.of(ext, ext, ext), 0);
        assertValid2DLayout(big2Layout, List.of(ext, ext, ext), big2Edges);
        assertTrue(big2Layout[1][1] < big2Layout[2][1], "Upper right small frame should sit further North than lower");

        // 3) Large 4x3 touching 3 stacked 1x1 frames on its right edge
        var big3Rects = List.of(
                new GalleryLinkService.WallRect(0, 4, 0, 3),
                new GalleryLinkService.WallRect(4, 5, 2, 3),
                new GalleryLinkService.WallRect(4, 5, 1, 2),
                new GalleryLinkService.WallRect(4, 5, 0, 1)
        );
        var big3Edges = List.of(
                new GalleryLinkService.WallGraphEdge(0, 1, false, 0.83, 0.5),
                new GalleryLinkService.WallGraphEdge(0, 2, false, 0.50, 0.5),
                new GalleryLinkService.WallGraphEdge(0, 3, false, 0.17, 0.5)
        );
        int[][] big3Layout = GalleryClusterManager.computeClusterLayout(
                big3Rects, big3Edges, List.of(ext, ext, ext, ext), 0);
        assertValid2DLayout(big3Layout, List.of(ext, ext, ext, ext), big3Edges);

        // 4) 2x2 4-frame wall grid with loop edges
        var gridRects = List.of(
                new GalleryLinkService.WallRect(0, 1, 1, 2), // TL
                new GalleryLinkService.WallRect(0, 1, 0, 1), // BL
                new GalleryLinkService.WallRect(1, 2, 1, 2), // TR
                new GalleryLinkService.WallRect(1, 2, 0, 1)  // BR
        );
        var gridEdges = List.of(
                new GalleryLinkService.WallGraphEdge(0, 2, false, 0.5, 0.5),
                new GalleryLinkService.WallGraphEdge(1, 3, false, 0.5, 0.5),
                new GalleryLinkService.WallGraphEdge(0, 1, true, 0.5, 0.5),
                new GalleryLinkService.WallGraphEdge(2, 3, true, 0.5, 0.5)
        );
        int[][] gridLayout = GalleryClusterManager.computeClusterLayout(
                gridRects, gridEdges, List.of(ext, ext, ext, ext), 0);
        assertValid2DLayout(gridLayout, List.of(ext, ext, ext, ext), gridEdges);
    }

    @Test
    void outerEdgeScanFindsTrueBoundaryOnAngledWedgeIsland() {
        var angledLeft = new FrameboundSavedData.MemorySlotData(
                0, UUID.randomUUID(), 0, 80, 0,
                -140, 140, -140, 140, 140, 0, 160,
                140.0f, 0.0f, 1.0f, 70.0f, 140, 16, 80, true, "minecraft:cherry_grove",
                6000L, 0f, 0f, "AngledLeft", "", Set.of(), false,
                EdgeStyle.CHERRY_VEIL, WeatherMode.AUTO, PhotoFilter.NONE, false
        );
        Rotation rotL = GalleryClusterManager.rotationToAlignNorth(angledLeft.yaw);
        int centerX = 1000;
        int centerZ = -4096;
        // At yaw=140, forward -Z wedge leans West (-X), so at dz=-35 East boundary is near +3 while West extends far -X
        int eastEdgeL = GalleryClusterManager.findExactOuterEdgePrimary(
                centerX, centerZ, rotL, angledLeft, centerZ - 35, true, false, 0.5);
        int westEdgeL = GalleryClusterManager.findExactOuterEdgePrimary(
                centerX, centerZ, rotL, angledLeft, centerZ - 35, false, false, 0.5);

        assertTrue(eastEdgeL >= centerX && eastEdgeL < centerX + 10,
                "East boundary of West-leaning 140° wedge at dz=-35 should lie right outside core near +3, got " + eastEdgeL);
        assertTrue(westEdgeL < centerX - 40,
                "West boundary of 140° wedge should extend far West (-X), got " + westEdgeL);

        // Opposite yaw=220 (-140): forward -Z wedge leans East (+X), so East edge extends > +40 while West sits near -3
        var angledRight = new FrameboundSavedData.MemorySlotData(
                1, UUID.randomUUID(), 0, 80, 0,
                -140, 140, -140, 140, 140, 0, 160,
                -140.0f, 0.0f, 1.0f, 70.0f, 140, 16, 80, true, "minecraft:plains",
                6000L, 0f, 0f, "AngledRight", "", Set.of(), false,
                EdgeStyle.CLOUD_LANTERN, WeatherMode.AUTO, PhotoFilter.NONE, false
        );
        Rotation rotR = GalleryClusterManager.rotationToAlignNorth(angledRight.yaw);
        int eastEdgeR = GalleryClusterManager.findExactOuterEdgePrimary(
                centerX, centerZ, rotR, angledRight, centerZ - 35, true, false, 0.5);
        int westEdgeR = GalleryClusterManager.findExactOuterEdgePrimary(
                centerX, centerZ, rotR, angledRight, centerZ - 35, false, false, 0.5);

        assertTrue(eastEdgeR > centerX + 40,
                "East boundary of East-leaning -140° wedge should extend far East (+X), got " + eastEdgeR);
        assertTrue(westEdgeR <= centerX && westEdgeR > centerX - 10,
                "West boundary of -140° wedge at dz=-35 should sit near -3, got " + westEdgeR);
    }

    @Test
    void bridgeChunkOverlapFilterProtectsStraightAndDoglegBridges() {
        var straight = new FrameboundSavedData.GalleryBridgeSpan(
                0, 1, 110, 95, 130, 70, 85, -4100, -4092, 100, 125, false, -4096, -4096);
        var dogleg = new FrameboundSavedData.GalleryBridgeSpan(
                0, 2, 220, 200, 250, 70, 85, -4200, -4120, 205, 245, false, -4120, -4200);
        var bridges = List.of(straight, dogleg);

        // Chunks intersecting straight bridgehead and dogleg's 3 real legs must be protected
        assertTrue(GalleryClusterManager.isChunkOverlappingAnyBridge(100 >> 4, -4096 >> 4, bridges, 4));
        assertTrue(GalleryClusterManager.isChunkOverlappingAnyBridge(205 >> 4, -4120 >> 4, bridges, 4)); // Leg 1
        assertTrue(GalleryClusterManager.isChunkOverlappingAnyBridge(220 >> 4, -4160 >> 4, bridges, 4)); // Cross leg
        assertTrue(GalleryClusterManager.isChunkOverlappingAnyBridge(245 >> 4, -4200 >> 4, bridges, 4)); // Leg 3

        // Empty corner inside the dogleg's outer AABB must NOT be treated as bridge territory
        assertFalse(GalleryClusterManager.isChunkOverlappingAnyBridge(200 >> 4, -4200 >> 4, bridges, 0));
        assertFalse(GalleryClusterManager.isChunkOverlappingAnyBridge(248 >> 4, -4120 >> 4, bridges, 0));

        // Exact column & vertical protection on dogleg strips
        assertTrue(dogleg.containsColumn(220, -4160, 1));
        assertTrue(dogleg.protectsBlock(220, 75, -4160, 1));
        assertFalse(dogleg.protectsBlock(220, 50, -4160, 1)); // below bridge
        assertFalse(dogleg.protectsBlock(220, 100, -4160, 1)); // above bridge
        assertFalse(dogleg.containsColumn(200, -4200, 1)); // empty corner outside 3 legs

        // Distant chunk inside island away from bridges should still allow background copying
        assertFalse(GalleryClusterManager.isChunkOverlappingAnyBridge(0, -4250 >> 4, bridges, 4));
    }

    private static GalleryClusterManager.IslandExtents makeExtents(int maxRange, int coreRadius) {
        var slot = new FrameboundSavedData.MemorySlotData(
                0, UUID.randomUUID(), 0, 80, 0,
                -maxRange, maxRange, -maxRange, maxRange, maxRange, 0, 160,
                180.0f, 0.0f, 1.0f, 70.0f, maxRange, coreRadius, 110, true, "minecraft:plains",
                6000L, 0f, 0f, "Test", "", Set.of(), false,
                EdgeStyle.CLOUD_LANTERN, WeatherMode.AUTO, PhotoFilter.NONE, false
        );
        Rotation rot = GalleryClusterManager.rotationToAlignNorth(slot.yaw);
        return GalleryClusterManager.computeIslandExtents(slot, rot, GalleryClusterManager.alignedYaw(slot.yaw, rot));
    }

    private static void assertValid2DLayout(
            int[][] coords,
            List<GalleryClusterManager.IslandExtents> extents,
            List<GalleryLinkService.WallGraphEdge> edges
    ) {
        int n = coords.length;
        for (int i = 0; i < n; i++) {
            assertEquals(0, Math.floorMod(coords[i][0], 16), "Center X must be chunk-aligned");
            assertEquals(0, Math.floorMod(coords[i][1], 16), "Center Z must be chunk-aligned");
        }
        for (GalleryLinkService.WallGraphEdge e : edges) {
            var ea = extents.get(e.fromIndex());
            var eb = extents.get(e.toIndex());
            int gap = e.alongZ()
                    ? (coords[e.toIndex()][1] + eb.negZ) - (coords[e.fromIndex()][1] + ea.posZ)
                    : (coords[e.toIndex()][0] + eb.negX) - (coords[e.fromIndex()][0] + ea.posX);
            assertTrue(gap >= 20, "Edge gap must leave >= 20 block chasm, got " + gap);
        }
        for (int i = 0; i < n; i++) {
            var ei = extents.get(i);
            for (int j = i + 1; j < n; j++) {
                var ej = extents.get(j);
                int ovX = Math.min(coords[i][0] + ei.posX, coords[j][0] + ej.posX)
                        - Math.max(coords[i][0] + ei.negX, coords[j][0] + ej.negX) + 36;
                int ovZ = Math.min(coords[i][1] + ei.posZ, coords[j][1] + ej.posZ)
                        - Math.max(coords[i][1] + ei.negZ, coords[j][1] + ej.negZ) + 36;
                assertTrue(ovX <= 0 || ovZ <= 0,
                        "Islands " + i + " and " + j + " overlap/too close: ovX=" + ovX + ", ovZ=" + ovZ);
            }
        }
    }

    private static void assertMaxStepAtMost(int[] profile, int maxStep) {
        for (int i = 1; i < profile.length; i++) {
            int step = Math.abs(profile[i] - profile[i - 1]);
            assertTrue(step <= maxStep,
                    "Step from index " + (i - 1) + " to " + i + " exceeded " + maxStep + ": " + step);
        }
    }
}
