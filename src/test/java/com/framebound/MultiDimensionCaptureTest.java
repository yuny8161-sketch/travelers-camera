package com.framebound;

import com.framebound.world.MemoryEdgeDecorator;
import com.framebound.world.MemorySnapshotBuilder;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.valueproviders.ConstantInt;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.dimension.BuiltinDimensionTypes;
import net.minecraft.world.level.dimension.DimensionType;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.OptionalLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MultiDimensionCaptureTest {
    @BeforeAll
    static void bootstrapRegistries() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void sectionMappingAlignsWorldYAcrossDimensions() {
        // Overworld [-4..19] -> memory_world [-4..19] (24 sections)
        assertEquals(0, MemorySnapshotBuilder.mapSectionIndex(0, -4, -4, 24));
        assertEquals(4, MemorySnapshotBuilder.mapSectionIndex(4, -4, -4, 24));
        assertEquals(23, MemorySnapshotBuilder.mapSectionIndex(23, -4, -4, 24));

        // Nether / End [0..15] -> memory_world [-4..19] (secY 0 is dstSecIdx 4)
        assertEquals(4, MemorySnapshotBuilder.mapSectionIndex(0, 0, -4, 24));
        assertEquals(8, MemorySnapshotBuilder.mapSectionIndex(4, 0, -4, 24));
        assertEquals(19, MemorySnapshotBuilder.mapSectionIndex(15, 0, -4, 24));

        // Out-of-bounds returns -1 cleanly
        assertEquals(-1, MemorySnapshotBuilder.mapSectionIndex(0, -8, -4, 24));
        assertEquals(-1, MemorySnapshotBuilder.mapSectionIndex(24, 0, -4, 24));
    }

    @Test
    void netherAndEndBiomesUseThematicPalettesAndShellCladding() {
        assertTrue(MemoryEdgeDecorator.isNetherBiome("minecraft:nether_wastes"));
        assertTrue(MemoryEdgeDecorator.isNetherBiome("minecraft:crimson_forest"));
        assertFalse(MemoryEdgeDecorator.isNetherBiome("minecraft:plains"));

        assertTrue(MemoryEdgeDecorator.isEndBiome("minecraft:the_end"));
        assertTrue(MemoryEdgeDecorator.isEndBiome("minecraft:end_highlands"));
        assertFalse(MemoryEdgeDecorator.isEndBiome("minecraft:plains"));

        var netherPalette = MemoryEdgeDecorator.EdgePalette.forPhoto("minecraft:crimson_forest", 6000L, 0.0f);
        assertEquals(Blocks.RED_STAINED_GLASS, netherPalette.primaryCloud().getBlock());
        assertEquals(Blocks.BLACKSTONE, netherPalette.cloudCore().getBlock());

        var endPalette = MemoryEdgeDecorator.EdgePalette.forPhoto("minecraft:the_end", 6000L, 0.0f);
        assertEquals(Blocks.PURPLE_STAINED_GLASS, endPalette.primaryCloud().getBlock());
        assertEquals(Blocks.OBSIDIAN, endPalette.cloudCore().getBlock());

        var netherShell = MemoryEdgeDecorator.pickUndergroundShellBlock(
                EdgeStyle.CLOUD_LANTERN, netherPalette, 5, 40, 7, 60, 0, false, "minecraft:nether_wastes");
        assertTrue(netherShell.is(Blocks.NETHERRACK)
                || netherShell.is(Blocks.BLACKSTONE)
                || netherShell.is(Blocks.BASALT));

        var endShell = MemoryEdgeDecorator.pickUndergroundShellBlock(
                EdgeStyle.CLOUD_LANTERN, endPalette, 3, 45, 9, 60, 0, false, "minecraft:the_end");
        assertTrue(endShell.is(Blocks.END_STONE)
                || endShell.is(Blocks.END_STONE_BRICKS)
                || endShell.is(Blocks.OBSIDIAN));
    }

    @Test
    void dimensionBackdropRgbDistinguishesEndAndAllNetherBiomes() {
        assertNull(MemoryEdgeDecorator.dimensionBackdropRgb("minecraft:plains"));
        assertNull(MemoryEdgeDecorator.dimensionBackdropRgb(""));

        float[] endRgb = MemoryEdgeDecorator.dimensionBackdropRgb("minecraft:the_end");
        assertNotNull(endRgb);
        assertEquals(0.094f, endRgb[0], 0.001f);
        assertEquals(0.075f, endRgb[1], 0.001f);
        assertEquals(0.094f, endRgb[2], 0.001f);

        float[] wastes = MemoryEdgeDecorator.dimensionBackdropRgb("minecraft:nether_wastes");
        float[] crimson = MemoryEdgeDecorator.dimensionBackdropRgb("minecraft:crimson_forest");
        float[] warped = MemoryEdgeDecorator.dimensionBackdropRgb("minecraft:warped_forest");
        float[] soulSand = MemoryEdgeDecorator.dimensionBackdropRgb("minecraft:soul_sand_valley");
        float[] basalt = MemoryEdgeDecorator.dimensionBackdropRgb("minecraft:basalt_deltas");

        assertNotNull(wastes);
        assertNotNull(crimson);
        assertNotNull(warped);
        assertNotNull(soulSand);
        assertNotNull(basalt);

        assertTrue(crimson[0] > crimson[1] && crimson[0] > crimson[2], "Crimson forest should be deep red");
        assertTrue(warped[0] > warped[1] && warped[2] > warped[1], "Warped forest should be deep purple-magenta");
        assertTrue(soulSand[1] > soulSand[0] && soulSand[2] > soulSand[0], "Soul sand valley should be teal");
        assertTrue(basalt[2] > basalt[0] && basalt[0] > 0.35f, "Basalt deltas should be misty violet-gray");
        assertFalse(Math.abs(wastes[0] - crimson[0]) < 1e-4f && Math.abs(wastes[2] - crimson[2]) < 1e-4f,
                "Nether wastes and crimson forest colors should differ");
    }

    @Test
    void dimensionTypeOverrideTargetsIrisEndAndNetherPipelinesWhilePreservingBounds() {
        DimensionType memoryBase = new DimensionType(
                OptionalLong.empty(),
                true,
                false,
                false,
                true,
                1.0,
                true,
                false,
                -64,
                384,
                384,
                BlockTags.INFINIBURN_OVERWORLD,
                BuiltinDimensionTypes.OVERWORLD_EFFECTS,
                0.0f,
                new DimensionType.MonsterSettings(false, false, ConstantInt.of(0), 0)
        );

        assertNull(MemoryEdgeDecorator.buildDimensionTypeOverride(memoryBase, "minecraft:plains"));

        DimensionType endType = MemoryEdgeDecorator.buildDimensionTypeOverride(memoryBase, "minecraft:the_end");
        assertNotNull(endType);
        assertEquals(BuiltinDimensionTypes.END_EFFECTS, endType.effectsLocation());
        assertFalse(endType.hasSkyLight());
        assertFalse(endType.hasCeiling());
        assertFalse(endType.ultraWarm());
        assertFalse(endType.natural());
        assertEquals(0.0f, endType.ambientLight(), 1e-6f);
        assertEquals(OptionalLong.of(6000L), endType.fixedTime());
        assertEquals(-64, endType.minY());
        assertEquals(384, endType.height());
        assertEquals(384, endType.logicalHeight());

        DimensionType netherType = MemoryEdgeDecorator.buildDimensionTypeOverride(memoryBase, "minecraft:crimson_forest");
        assertNotNull(netherType);
        assertEquals(BuiltinDimensionTypes.NETHER_EFFECTS, netherType.effectsLocation());
        assertFalse(netherType.hasSkyLight());
        assertFalse(netherType.hasCeiling());
        assertTrue(netherType.ultraWarm());
        assertFalse(netherType.natural());
        assertEquals(0.1f, netherType.ambientLight(), 1e-6f);
        assertEquals(OptionalLong.of(18000L), netherType.fixedTime());
        assertEquals(-64, netherType.minY());
        assertEquals(384, netherType.height());
        assertEquals(384, netherType.logicalHeight());
    }

    @Test
    void fireSpreadIsSuppressedOnlyInMemoryWorld() {
        assertTrue(FrameboundMod.shouldSuppressFireSpread(FrameboundMod.MEMORY_WORLD_KEY));
        assertFalse(FrameboundMod.shouldSuppressFireSpread(Level.OVERWORLD));
        assertFalse(FrameboundMod.shouldSuppressFireSpread(Level.NETHER));
        assertFalse(FrameboundMod.shouldSuppressFireSpread(Level.END));
        assertFalse(FrameboundMod.shouldSuppressFireSpread(null));
    }
}
