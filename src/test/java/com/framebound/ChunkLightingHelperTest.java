package com.framebound;

import com.framebound.world.ChunkLightingHelper;
import com.framebound.world.FrameboundSavedData;
import com.mojang.serialization.Lifecycle;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.RegistrationInfo;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeGenerationSettings;
import net.minecraft.world.level.biome.BiomeSpecialEffects;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LightChunk;
import net.minecraft.world.level.chunk.LightChunkGetter;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.lighting.LevelLightEngine;
import org.junit.jupiter.api.Test;

import java.util.BitSet;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChunkLightingHelperTest {
    @Test
    void cardinalNeighborsReturnsExactNorthSouthWestEastOffsets() {
        List<ChunkPos> neighbors = ChunkLightingHelper.cardinalNeighbors(new ChunkPos(5, -3));
        assertEquals(4, neighbors.size());
        assertTrue(neighbors.contains(new ChunkPos(5, -4)));
        assertTrue(neighbors.contains(new ChunkPos(5, -2)));
        assertTrue(neighbors.contains(new ChunkPos(4, -3)));
        assertTrue(neighbors.contains(new ChunkPos(6, -3)));
    }

    @Test
    void highestNonEmptySectionIndexHandlesEmptySingleAndMultiSectionChunks() {
        assertEquals(-1, ChunkLightingHelper.computeHighestNonEmptySectionIndex(null));
        assertEquals(-1, ChunkLightingHelper.computeHighestNonEmptySectionIndex(new boolean[]{true, true, true}));
        assertEquals(0, ChunkLightingHelper.computeHighestNonEmptySectionIndex(new boolean[]{false, true, true}));
        assertEquals(3, ChunkLightingHelper.computeHighestNonEmptySectionIndex(new boolean[]{true, false, true, false, true}));
    }

    @Test
    void queueRegionRepairDeduplicatesAndClearsCleanly() {
        ChunkLightingHelper.clearRuntimeCache();
        assertEquals(0, ChunkLightingHelper.pendingRepairCount());

        ChunkLightingHelper.queueRegionRepair(0, 2, -1, 1); // 3 x 3 = 9 chunks
        assertEquals(9, ChunkLightingHelper.pendingRepairCount());

        // Overlapping queue [1..3] x [0..2] adds only 5 new chunks (total 14)
        ChunkLightingHelper.queueRegionRepair(1, 3, 0, 2);
        assertEquals(14, ChunkLightingHelper.pendingRepairCount());

        ChunkLightingHelper.clearRuntimeCache();
        assertEquals(0, ChunkLightingHelper.pendingRepairCount());
    }

    @Test
    void memorySlotLightRepairedRoundTripsAndDefaultsFalseForLegacySaves() {
        FrameboundSavedData.MemorySlotData slot = new FrameboundSavedData.MemorySlotData(
                0,
                UUID.randomUUID(),
                0,
                64,
                0,
                -32,
                32,
                -32,
                32,
                32,
                0,
                128,
                0.0f,
                0.0f,
                1.0f,
                70.0f,
                32,
                28,
                115,
                true,
                "minecraft:plains",
                6000L,
                0.0f,
                0.0f,
                "Meadow",
                "",
                Set.of()
        );
        assertTrue(slot.lightRepaired);

        CompoundTag saved = slot.toTag();
        assertTrue(saved.getBooleanOr("lightRepaired", false));
        assertTrue(FrameboundSavedData.MemorySlotData.fromTag(saved).lightRepaired);

        saved.remove("lightRepaired");
        assertFalse(FrameboundSavedData.MemorySlotData.fromTag(saved).lightRepaired);
    }

    @Test
    void twoStageRelightLightsCopiedCanopyAndOpenSkyInsideVoidChunk() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();

        MappedRegistry<Biome> biomeReg = new MappedRegistry<>(Registries.BIOME, Lifecycle.stable());
        Biome plains = new Biome.BiomeBuilder()
                .hasPrecipitation(true)
                .temperature(0.8f)
                .downfall(0.4f)
                .specialEffects(new BiomeSpecialEffects.Builder()
                        
                        .waterColor(0x3F76E4)
                        
                        
                        .build())
                .mobSpawnSettings(MobSpawnSettings.EMPTY)
                .generationSettings(BiomeGenerationSettings.EMPTY)
                .build();
        biomeReg.register(Biomes.PLAINS, plains, RegistrationInfo.BUILT_IN);
        biomeReg.freeze();

        LevelHeightAccessor height = LevelHeightAccessor.create(-64, 384);
        ChunkPos pos = new ChunkPos(0, 0);
        ProtoChunk chunk = new ProtoChunk(pos, UpgradeData.EMPTY, height, net.minecraft.world.level.chunk.PalettedContainerFactory.create(new net.minecraft.core.RegistryAccess.ImmutableRegistryAccess(java.util.List.of(biomeReg,net.minecraft.core.registries.BuiltInRegistries.BLOCK))), null);

        LevelLightEngine[] engineRef = new LevelLightEngine[1];
        LightChunkGetter getter = new LightChunkGetter() {
            @Override
            public LightChunk getChunkForLighting(int cx, int cz) {
                return (cx == 0 && cz == 0) ? chunk : null;
            }

            @Override
            public void onLightUpdate(LightLayer layer, SectionPos sectionPos) {
            }

            @Override
            public BlockGetter getLevel() {
                return EmptyBlockGetter.INSTANCE;
            }
        };
        LevelLightEngine lightEngine = new LevelLightEngine(getter, true, true);
        engineRef[0] = lightEngine;

        // First simulate previously generated empty void chunk
        chunk.initializeLightSources();
        lightEngine.setLightEnabled(pos, true);
        lightEngine.propagateLightSources(pos);
        lightEngine.runLightUpdates();

        // Populate stone floor at y = 63 and oak leaf canopy at y = 70..75 on x = 0..7
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                chunk.setBlockState(new BlockPos(x, 63, z), Blocks.STONE.defaultBlockState(), 0);
                if (x < 8) {
                    for (int y = 70; y <= 75; y++) {
                        chunk.setBlockState(new BlockPos(x, y, z), Blocks.OAK_LEAVES.defaultBlockState(), 0);
                    }
                }
            }
        }
        Heightmap.primeHeightmaps(chunk, EnumSet.of(
                Heightmap.Types.WORLD_SURFACE,
                Heightmap.Types.MOTION_BLOCKING,
                Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                Heightmap.Types.OCEAN_FLOOR
        ));
        chunk.initializeLightSources();

        assertTrue(ChunkLightingHelper.hasDarkOpenSkySample(chunk, lightEngine, height.getMinY(), height.getMaxY() + 1));

        // Mirror ChunkLightingHelper.relightChunk two-stage execution
        lightEngine.setLightEnabled(pos, false);
        var sections = chunk.getSections();
        boolean[] emptyFlags = new boolean[sections.length];
        for (int secIdx = 0; secIdx < sections.length; secIdx++) {
            boolean empty = sections[secIdx].hasOnlyAir();
            emptyFlags[secIdx] = empty;
            SectionPos sp = SectionPos.of(pos, chunk.getSectionYFromSectionIndex(secIdx));
            if (empty) {
                lightEngine.updateSectionStatus(sp, true);
            } else {
                lightEngine.updateSectionStatus(sp, false);
                lightEngine.queueSectionData(LightLayer.SKY, sp, new DataLayer());
                lightEngine.queueSectionData(LightLayer.BLOCK, sp, new DataLayer());
            }
        }
        int highestNonEmpty = ChunkLightingHelper.computeHighestNonEmptySectionIndex(emptyFlags);
        SectionPos shellAbove = SectionPos.of(pos, chunk.getSectionYFromSectionIndex(highestNonEmpty + 1));
        lightEngine.queueSectionData(LightLayer.SKY, shellAbove, new DataLayer());
        lightEngine.queueSectionData(LightLayer.BLOCK, shellAbove, new DataLayer());

        // Stage 1: allocate DataLayers in visible/updating maps
        lightEngine.runLightUpdates();
        assertTrue(ChunkLightingHelper.hasDarkOpenSkySample(chunk, lightEngine, height.getMinY(), height.getMaxY() + 1));

        // Stage 2: propagate sky light into now-allocated sections
        lightEngine.propagateLightSources(pos);
        lightEngine.setLightEnabled(pos, true);
        lightEngine.runLightUpdates();

        var sky = lightEngine.getLayerListener(LightLayer.SKY);
        assertEquals(15, sky.getLightValue(new BlockPos(4, 76, 4)));
        assertEquals(14, sky.getLightValue(new BlockPos(4, 75, 4)));
        assertTrue(sky.getLightValue(new BlockPos(4, 64, 4)) >= 8,
                "Sky light beneath canopy should be >= 8, was " + sky.getLightValue(new BlockPos(4, 64, 4)));
        assertEquals(15, sky.getLightValue(new BlockPos(12, 64, 12)));
        assertFalse(ChunkLightingHelper.hasDarkOpenSkySample(chunk, lightEngine, height.getMinY(), height.getMaxY() + 1));
    }

    @Test
    void dirtySectionRangeCoversNonEmptySectionsPlusOnePaddingAndClampsToBounds() {
        assertNull(ChunkLightingHelper.computeDirtySectionRange(null, -4));
        assertNull(ChunkLightingHelper.computeDirtySectionRange(new boolean[]{true, true, true}, -4));

        // 24 sections from minSectionY = -4 (up to 19 inclusive)
        boolean[] middle = new boolean[24];
        java.util.Arrays.fill(middle, true);
        middle[8] = false;  // secY = 4
        middle[10] = false; // secY = 6
        assertArrayEquals(new int[]{3, 7}, ChunkLightingHelper.computeDirtySectionRange(middle, -4));

        boolean[] extremes = new boolean[24];
        java.util.Arrays.fill(extremes, true);
        extremes[0] = false;
        extremes[23] = false;
        assertArrayEquals(new int[]{-4, 19}, ChunkLightingHelper.computeDirtySectionRange(extremes, -4));
    }

    @Test
    void maskDirtySectionRangeCoversTouchedSectionsWithinWorldBounds() {
        BitSet skyMask = new BitSet();
        BitSet emptySkyMask = new BitSet();
        BitSet blockMask = new BitSet();
        BitSet emptyBlockMask = new BitSet();
        assertNull(ChunkLightingHelper.computeMaskDirtySectionRange(
                skyMask, emptySkyMask, blockMask, emptyBlockMask, -5, -4, 20));

        // minLightSec = -5, so secY = -1 -> idx = 4; secY = 8 -> idx = 13
        skyMask.set(4);
        emptyBlockMask.set(13);
        // out-of-bounds secY = 20 -> idx = 25 should be ignored
        blockMask.set(25);
        assertArrayEquals(new int[]{-1, 8}, ChunkLightingHelper.computeMaskDirtySectionRange(
                skyMask, emptySkyMask, blockMask, emptyBlockMask, -5, -4, 20));
    }

    @Test
    void clientApplyLightDataThenEnableChunkLightRequiresRunLightUpdatesAfterEnable() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();

        MappedRegistry<Biome> biomeReg = new MappedRegistry<>(Registries.BIOME, Lifecycle.stable());
        Biome plains = new Biome.BiomeBuilder()
                .hasPrecipitation(true)
                .temperature(0.8f)
                .downfall(0.4f)
                .specialEffects(new BiomeSpecialEffects.Builder()
                        
                        .waterColor(0x3F76E4)
                        
                        
                        .build())
                .mobSpawnSettings(MobSpawnSettings.EMPTY)
                .generationSettings(BiomeGenerationSettings.EMPTY)
                .build();
        biomeReg.register(Biomes.PLAINS, plains, RegistrationInfo.BUILT_IN);
        biomeReg.freeze();

        LevelHeightAccessor height = LevelHeightAccessor.create(-64, 384);
        ChunkPos pos = new ChunkPos(2, -1);
        ProtoChunk chunk = new ProtoChunk(pos, UpgradeData.EMPTY, height, net.minecraft.world.level.chunk.PalettedContainerFactory.create(new net.minecraft.core.RegistryAccess.ImmutableRegistryAccess(java.util.List.of(biomeReg,net.minecraft.core.registries.BuiltInRegistries.BLOCK))), null);

        LightChunkGetter getter = new LightChunkGetter() {
            @Override
            public LightChunk getChunkForLighting(int cx, int cz) {
                return (cx == pos.x() && cz == pos.z()) ? chunk : null;
            }

            @Override
            public void onLightUpdate(LightLayer layer, SectionPos sectionPos) {
            }

            @Override
            public BlockGetter getLevel() {
                return EmptyBlockGetter.INSTANCE;
            }
        };

        LevelLightEngine clientLight = new LevelLightEngine(getter, true, true);
        SectionPos sp = SectionPos.of(pos, 4); // y = 64..79
        BlockPos samplePos = new BlockPos((pos.x() << 4) + 8, 68, (pos.z() << 4) + 8);
        var sky = clientLight.getLayerListener(LightLayer.SKY);
        var block = clientLight.getLayerListener(LightLayer.BLOCK);

        // Step 1: Simulate ClientPacketListener.applyLightData for a brand-new chunk
        clientLight.queueSectionData(LightLayer.BLOCK, sp, new DataLayer(12));
        clientLight.queueSectionData(LightLayer.SKY, sp, new DataLayer(10));
        clientLight.setLightEnabled(pos, true);
        clientLight.runLightUpdates();

        // Neither queued layer moved into visibleSectionData because storingLightForSection(sp) is still false!
        assertEquals(0, block.getLightValue(samplePos));
        assertEquals(15, sky.getLightValue(samplePos));

        // Step 2: Simulate ClientPacketListener.enableChunkLight calling updateSectionStatus(sp, false)
        clientLight.updateSectionStatus(sp, false);
        // Still only in updatingSectionData, NOT visibleSectionData until runLightUpdates()!
        assertEquals(0, block.getLightValue(samplePos));
        assertEquals(15, sky.getLightValue(samplePos));

        // Step 3: Simulate our mixin running runLightUpdates() at enableChunkLight RETURN
        clientLight.runLightUpdates();
        assertEquals(12, block.getLightValue(samplePos));
        assertEquals(10, sky.getLightValue(samplePos));

        // Step 4: Simulate a subsequent standalone light update packet on an already-enabled section
        clientLight.queueSectionData(LightLayer.SKY, sp, new DataLayer(0));
        clientLight.runLightUpdates();
        assertEquals(0, sky.getLightValue(samplePos));

        clientLight.queueSectionData(LightLayer.SKY, sp, new DataLayer(15));
        clientLight.runLightUpdates();
        assertEquals(15, sky.getLightValue(samplePos));
    }
}
