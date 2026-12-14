package com.framebound;

import com.framebound.world.MemoryEdgeDecorator;
import com.framebound.world.MemorySnapshotBuilder;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CameraFrustumTest {
    @BeforeAll
    static void bootstrapRegistries() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void capturesCoreSurroundingsAndFull224BlockHorizon() {
        int maxRange = 224;
        int coreRadius = 28;
        int angle = 115;

        // yaw = 0 faces +Z in Minecraft (-sin(0)=0, cos(0)=1)
        var columns = MemorySnapshotBuilder.collectCaptureColumns(0.0, 0.0, maxRange, coreRadius, angle, true);
        Set<String> keys = columns.stream()
                .map(c -> c.dx() + "," + c.dz())
                .collect(Collectors.toSet());

        // Core 28-block radius around player (including behind player)
        assertTrue(keys.contains("0,-22"));
        assertTrue(keys.contains("22,0"));
        assertTrue(keys.contains("-22,0"));

        // Distant forward scenery at 200 blocks & wide peripheral vista at (±100, 150)
        assertTrue(keys.contains("0,200"));
        assertTrue(keys.contains("100,150"));
        assertTrue(keys.contains("-100,150"));

        // Far behind camera (-60 on Z) must NOT be included
        assertFalse(keys.contains("0,-60"));
        assertFalse(keys.contains("10,-50"));

        assertTrue(MemorySnapshotBuilder.signedDistanceInside(0, 120, 0.0, 0.0, maxRange, coreRadius, angle) > 0.0);
        assertTrue(MemorySnapshotBuilder.signedDistanceInside(0, -60, 0.0, 0.0, maxRange, coreRadius, angle) < -10.0);

        // Verify rim zone (-9 <= signedDist <= 0.5) forms a complete 360-degree ring
        boolean hasBackRim = columns.stream().anyMatch(c -> c.signedDist() < 0.5f && c.dz() < -20 && Math.abs(c.dx()) <= 10);
        boolean hasLeftRim = columns.stream().anyMatch(c -> c.signedDist() < 0.5f && c.dx() > 20 && c.dz() > 0 && c.dz() < 120);
        boolean hasRightRim = columns.stream().anyMatch(c -> c.signedDist() < 0.5f && c.dx() < -20 && c.dz() > 0 && c.dz() < 120);
        boolean hasFarFrontRim = columns.stream().anyMatch(c -> c.signedDist() < 0.5f && c.dz() > 210 && Math.abs(c.dx()) <= 20);
        assertTrue(hasBackRim, "Missing back rim");
        assertTrue(hasLeftRim, "Missing left rim");
        assertTrue(hasRightRim, "Missing right rim");
        assertTrue(hasFarFrontRim, "Missing far front rim");
    }

    @Test
    void customCameraSettingsControlShapeAndRim() {
        CameraSettings clamped = new CameraSettings(999, 2, 300, false).sanitized();
        assertEquals(CameraSettings.MAX_FORWARD, clamped.forwardRange());
        assertEquals(CameraSettings.MIN_CORE, clamped.coreRadius());
        assertEquals(CameraSettings.MAX_ANGLE, clamped.horizontalAngle());
        assertFalse(clamped.cloudRim());

        // Narrow angle vs wide angle at (100, 150)
        assertTrue(MemorySnapshotBuilder.signedDistanceInside(100, 150, 0.0, 0.0, 200, 20, 50) < -5.0);
        assertTrue(MemorySnapshotBuilder.signedDistanceInside(100, 150, 0.0, 0.0, 200, 20, 140) > 0.0);

        // Island preset includes 60 blocks behind player inside core
        assertTrue(MemorySnapshotBuilder.signedDistanceInside(0, -60, 0.0, 0.0,
                CameraSettings.ISLAND.forwardRange(),
                CameraSettings.ISLAND.coreRadius(),
                CameraSettings.ISLAND.horizontalAngle()) > 0.0);

        // cloudRim = false produces zero negative signedDist columns
        var noRimColumns = MemorySnapshotBuilder.collectCaptureColumns(0.0, 0.0, 56, 20, 95, false);
        assertTrue(noRimColumns.stream().noneMatch(c -> c.signedDist() < 0.0f));
    }

    @Test
    void edgePalettesAdaptToBiomeAndTimeOfDay() {
        var cherry = MemoryEdgeDecorator.EdgePalette.forPhoto("minecraft:cherry_grove", 6000L, 0.0f);
        assertEquals(Blocks.STAINED_GLASS.pick(net.minecraft.world.item.DyeColor.PINK), cherry.secondaryCloud().getBlock());
        assertEquals(Blocks.CHERRY_LEAVES, cherry.ornament().getBlock());

        var snow = MemoryEdgeDecorator.EdgePalette.forPhoto("minecraft:snowy_peaks", 6000L, 0.0f);
        assertEquals(Blocks.SNOW_BLOCK, snow.cloudCore().getBlock());
        assertEquals(Blocks.SOUL_LANTERN, snow.accentLight().getBlock());

        var ocean = MemoryEdgeDecorator.EdgePalette.forPhoto("minecraft:deep_ocean", 6000L, 0.0f);
        assertEquals(Blocks.SEA_LANTERN, ocean.accentLight().getBlock());

        var sunset = MemoryEdgeDecorator.EdgePalette.forPhoto("minecraft:plains", 12600L, 0.0f);
        assertEquals(Blocks.STAINED_GLASS.pick(net.minecraft.world.item.DyeColor.ORANGE), sunset.secondaryCloud().getBlock());

        var night = MemoryEdgeDecorator.EdgePalette.forPhoto("minecraft:plains", 18000L, 0.0f);
        assertEquals(Blocks.AMETHYST_CLUSTER, night.ornament().getBlock());
    }

    @Test
    void undergroundShellFormsWatertightOneBlockRingAroundInterior() {
        for (boolean includeRim : new boolean[]{false, true}) {
            var columns = MemorySnapshotBuilder.collectCaptureColumns(0.0, 0.0, 56, 20, 95, includeRim, true);
            Set<String> interior = columns.stream()
                    .filter(c -> c.signedDist() >= 0.0f)
                    .map(c -> c.dx() + "," + c.dz())
                    .collect(Collectors.toSet());
            Set<String> shell = columns.stream()
                    .filter(MemorySnapshotBuilder.ColumnOffset::isUndergroundShell)
                    .map(c -> c.dx() + "," + c.dz())
                    .collect(Collectors.toSet());

            assertFalse(shell.isEmpty(), "Expected underground shell columns for includeRim=" + includeRim);
            for (var col : columns) {
                if (col.isUndergroundShell()) {
                    assertTrue(col.signedDist() < 0.0f, "Shell column must stay strictly outside interior");
                }
                if (col.signedDist() >= 0.0f) {
                    for (int[] off : MemorySnapshotBuilder.CARDINAL_OFFSETS) {
                        String nbKey = (col.dx() + off[0]) + "," + (col.dz() + off[1]);
                        if (!interior.contains(nbKey)) {
                            assertTrue(shell.contains(nbKey),
                                    "Missing shell column next to interior (" + col.dx() + "," + col.dz()
                                            + ") at " + nbKey + " (includeRim=" + includeRim + ")");
                        }
                    }
                }
            }
        }
    }

    @Test
    void undergroundShellMaterialAdaptsToDepthWaterAndStyle() {
        var oceanPalette = MemoryEdgeDecorator.EdgePalette.forPhoto("minecraft:deep_ocean", 6000L, 0.0f);
        var cherryPalette = MemoryEdgeDecorator.EdgePalette.forPhoto("minecraft:cherry_grove", 6000L, 0.0f);

        assertEquals(
                oceanPalette.waterMist().getBlock(),
                MemoryEdgeDecorator.pickUndergroundShellBlock(
                        EdgeStyle.CLOUD_LANTERN, oceanPalette, 10, 62, 10, 50, -64, true).getBlock()
        );
        assertEquals(
                Blocks.STAINED_GLASS.pick(net.minecraft.world.item.DyeColor.PINK),
                MemoryEdgeDecorator.pickUndergroundShellBlock(
                        EdgeStyle.CHERRY_VEIL, cherryPalette, 10, 62, 10, 50, -64, true).getBlock()
        );

        assertEquals(
                Blocks.DEEPSLATE,
                MemoryEdgeDecorator.pickUndergroundShellBlock(
                        EdgeStyle.MINIMAL_MIST, oceanPalette, 0, -64, 0, 64, -64, false).getBlock()
        );

        var deepBlock = MemoryEdgeDecorator.pickUndergroundShellBlock(
                EdgeStyle.CLOUD_LANTERN, oceanPalette, 5, -30, 5, 64, -64, false).getBlock();
        assertTrue(deepBlock == Blocks.DEEPSLATE || deepBlock == Blocks.TUFF);

        var shallowCherry = MemoryEdgeDecorator.pickUndergroundShellBlock(
                EdgeStyle.CHERRY_VEIL, cherryPalette, 5, 63, 5, 64, -64, false).getBlock();
        assertTrue(shallowCherry == Blocks.CALCITE || shallowCherry == Blocks.CONCRETE.white());

        var shallowCliff = MemoryEdgeDecorator.pickUndergroundShellBlock(
                EdgeStyle.FLOATING_CLIFF, oceanPalette, 5, 63, 5, 64, -64, false).getBlock();
        assertTrue(shallowCliff == Blocks.MOSS_BLOCK || shallowCliff == Blocks.COARSE_DIRT);
    }

    @Test
    void circularRangeCapturesFull360SymmetricallyWithWatertightShell() {
        assertTrue(CameraSettings.CIRCLE.circular());
        assertEquals(CameraSettings.CIRCLE_ANGLE, CameraSettings.CIRCLE.effectiveHorizontalAngle());

        for (double yaw : new double[]{0.0, 45.0, 180.0, -90.0}) {
            assertTrue(MemorySnapshotBuilder.signedDistanceInside(0, 60, yaw, 0.0, 64, 28, 360) > 0.0);
            assertTrue(MemorySnapshotBuilder.signedDistanceInside(0, -60, yaw, 0.0, 64, 28, 360) > 0.0);
            assertTrue(MemorySnapshotBuilder.signedDistanceInside(60, 0, yaw, 0.0, 64, 28, 360) > 0.0);
            assertTrue(MemorySnapshotBuilder.signedDistanceInside(-60, 0, yaw, 0.0, 64, 28, 360) > 0.0);

            assertTrue(MemorySnapshotBuilder.signedDistanceInside(0, 70, yaw, 0.0, 64, 28, 360) < 0.0);
            assertTrue(MemorySnapshotBuilder.signedDistanceInside(0, -70, yaw, 0.0, 64, 28, 360) < 0.0);
            assertTrue(MemorySnapshotBuilder.signedDistanceInside(70, 0, yaw, 0.0, 64, 28, 360) < 0.0);
            assertTrue(MemorySnapshotBuilder.signedDistanceInside(-70, 0, yaw, 0.0, 64, 28, 360) < 0.0);
        }

        var columns = MemorySnapshotBuilder.collectCaptureColumns(0.0, 0.0, 48, 28, 360, true, true);
        Set<String> interior = columns.stream()
                .filter(c -> c.signedDist() >= 0.0f)
                .map(c -> c.dx() + "," + c.dz())
                .collect(Collectors.toSet());
        Set<String> shell = columns.stream()
                .filter(MemorySnapshotBuilder.ColumnOffset::isUndergroundShell)
                .map(c -> c.dx() + "," + c.dz())
                .collect(Collectors.toSet());

        assertTrue(interior.contains("0,45"));
        assertTrue(interior.contains("0,-45"));
        assertTrue(interior.contains("45,0"));
        assertTrue(interior.contains("-45,0"));
        assertFalse(shell.isEmpty());

        for (var col : columns) {
            if (col.signedDist() >= 0.0f) {
                for (int[] off : MemorySnapshotBuilder.CARDINAL_OFFSETS) {
                    String nbKey = (col.dx() + off[0]) + "," + (col.dz() + off[1]);
                    if (!interior.contains(nbKey)) {
                        assertTrue(shell.contains(nbKey),
                                "Circular island shell missing at " + nbKey);
                    }
                }
            }
        }
    }
}
