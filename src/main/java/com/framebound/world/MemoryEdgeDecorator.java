package com.framebound.world;

import com.framebound.EdgeStyle;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EndRodBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

import java.util.Locale;
import java.util.OptionalLong;
import java.util.function.IntPredicate;
import net.minecraft.world.level.dimension.BuiltinDimensionTypes;
import net.minecraft.world.level.dimension.DimensionType;

public final class MemoryEdgeDecorator {
    private MemoryEdgeDecorator() {
    }

    public record EdgePalette(
            BlockState primaryCloud,
            BlockState secondaryCloud,
            BlockState cloudCore,
            BlockState accentLight,
            BlockState ornament,
            BlockState waterMist
    ) {
        public static EdgePalette forPhoto(String biomeId, long dayTime, float rainLevel) {
            String biome = biomeId == null ? "" : biomeId.toLowerCase(Locale.ROOT);
            long tod = Math.floorMod(dayTime, 24000L);

            if (isNetherBiome(biome)) {
                return new EdgePalette(
                        Blocks.STAINED_GLASS.pick(net.minecraft.world.item.DyeColor.RED).defaultBlockState(),
                        Blocks.STAINED_GLASS.pick(net.minecraft.world.item.DyeColor.ORANGE).defaultBlockState(),
                        Blocks.BLACKSTONE.defaultBlockState(),
                        Blocks.SOUL_LANTERN.defaultBlockState(),
                        Blocks.SHROOMLIGHT.defaultBlockState(),
                        Blocks.STAINED_GLASS.pick(net.minecraft.world.item.DyeColor.ORANGE).defaultBlockState()
                );
            }
            if (isEndBiome(biome)) {
                return new EdgePalette(
                        Blocks.STAINED_GLASS.pick(net.minecraft.world.item.DyeColor.PURPLE).defaultBlockState(),
                        Blocks.STAINED_GLASS.pick(net.minecraft.world.item.DyeColor.MAGENTA).defaultBlockState(),
                        Blocks.OBSIDIAN.defaultBlockState(),
                        Blocks.END_ROD.defaultBlockState().setValue(EndRodBlock.FACING, Direction.UP),
                        Blocks.AMETHYST_CLUSTER.defaultBlockState(),
                        Blocks.STAINED_GLASS.pick(net.minecraft.world.item.DyeColor.PURPLE).defaultBlockState()
                );
            }

            if (biome.contains("cherry") || biome.contains("flower") || biome.contains("meadow")) {
                return new EdgePalette(
                        Blocks.STAINED_GLASS.pick(net.minecraft.world.item.DyeColor.WHITE).defaultBlockState(),
                        Blocks.STAINED_GLASS.pick(net.minecraft.world.item.DyeColor.PINK).defaultBlockState(),
                        Blocks.WOOL.white().defaultBlockState(),
                        Blocks.LANTERN.defaultBlockState(),
                        Blocks.CHERRY_LEAVES.defaultBlockState(),
                        Blocks.STAINED_GLASS.pick(net.minecraft.world.item.DyeColor.PINK).defaultBlockState()
                );
            }
            if (biome.contains("snow") || biome.contains("ice") || biome.contains("frozen")
                    || biome.contains("peaks") || biome.contains("jagged") || biome.contains("grove")) {
                return new EdgePalette(
                        Blocks.STAINED_GLASS.pick(net.minecraft.world.item.DyeColor.WHITE).defaultBlockState(),
                        Blocks.STAINED_GLASS.pick(net.minecraft.world.item.DyeColor.LIGHT_BLUE).defaultBlockState(),
                        Blocks.SNOW_BLOCK.defaultBlockState(),
                        Blocks.SOUL_LANTERN.defaultBlockState(),
                        Blocks.END_ROD.defaultBlockState().setValue(EndRodBlock.FACING, Direction.UP),
                        Blocks.STAINED_GLASS.pick(net.minecraft.world.item.DyeColor.LIGHT_BLUE).defaultBlockState()
                );
            }
            if (biome.contains("ocean") || biome.contains("river") || biome.contains("beach") || biome.contains("coast")) {
                return new EdgePalette(
                        Blocks.STAINED_GLASS.pick(net.minecraft.world.item.DyeColor.WHITE).defaultBlockState(),
                        Blocks.STAINED_GLASS.pick(net.minecraft.world.item.DyeColor.LIGHT_BLUE).defaultBlockState(),
                        Blocks.STAINED_GLASS.pick(net.minecraft.world.item.DyeColor.CYAN).defaultBlockState(),
                        Blocks.SEA_LANTERN.defaultBlockState(),
                        Blocks.END_ROD.defaultBlockState().setValue(EndRodBlock.FACING, Direction.UP),
                        Blocks.STAINED_GLASS.pick(net.minecraft.world.item.DyeColor.CYAN).defaultBlockState()
                );
            }
            if ((tod >= 11800 && tod <= 13800) || tod >= 22500) {
                return new EdgePalette(
                        Blocks.STAINED_GLASS.pick(net.minecraft.world.item.DyeColor.WHITE).defaultBlockState(),
                        Blocks.STAINED_GLASS.pick(net.minecraft.world.item.DyeColor.ORANGE).defaultBlockState(),
                        Blocks.STAINED_GLASS.pick(net.minecraft.world.item.DyeColor.YELLOW).defaultBlockState(),
                        Blocks.LANTERN.defaultBlockState(),
                        Blocks.GLOWSTONE.defaultBlockState(),
                        Blocks.STAINED_GLASS.pick(net.minecraft.world.item.DyeColor.ORANGE).defaultBlockState()
                );
            }
            if (tod > 13800 && tod < 22500) {
                return new EdgePalette(
                        Blocks.STAINED_GLASS.pick(net.minecraft.world.item.DyeColor.LIGHT_BLUE).defaultBlockState(),
                        Blocks.STAINED_GLASS.pick(net.minecraft.world.item.DyeColor.BLUE).defaultBlockState(),
                        Blocks.STAINED_GLASS.pick(net.minecraft.world.item.DyeColor.PURPLE).defaultBlockState(),
                        Blocks.SOUL_LANTERN.defaultBlockState(),
                        Blocks.AMETHYST_CLUSTER.defaultBlockState(),
                        Blocks.STAINED_GLASS.pick(net.minecraft.world.item.DyeColor.BLUE).defaultBlockState()
                );
            }
            if (biome.contains("desert") || biome.contains("badlands") || biome.contains("savanna")) {
                return new EdgePalette(
                        Blocks.STAINED_GLASS.pick(net.minecraft.world.item.DyeColor.WHITE).defaultBlockState(),
                        Blocks.STAINED_GLASS.pick(net.minecraft.world.item.DyeColor.YELLOW).defaultBlockState(),
                        Blocks.SMOOTH_SANDSTONE.defaultBlockState(),
                        Blocks.LANTERN.defaultBlockState(),
                        Blocks.GLOWSTONE.defaultBlockState(),
                        Blocks.STAINED_GLASS.pick(net.minecraft.world.item.DyeColor.LIGHT_BLUE).defaultBlockState()
                );
            }
            if (rainLevel > 0.25f) {
                return new EdgePalette(
                        Blocks.STAINED_GLASS.pick(net.minecraft.world.item.DyeColor.LIGHT_GRAY).defaultBlockState(),
                        Blocks.STAINED_GLASS.pick(net.minecraft.world.item.DyeColor.LIGHT_BLUE).defaultBlockState(),
                        Blocks.CALCITE.defaultBlockState(),
                        Blocks.SOUL_LANTERN.defaultBlockState(),
                        Blocks.END_ROD.defaultBlockState().setValue(EndRodBlock.FACING, Direction.UP),
                        Blocks.STAINED_GLASS.pick(net.minecraft.world.item.DyeColor.LIGHT_BLUE).defaultBlockState()
                );
            }
            return new EdgePalette(
                    Blocks.STAINED_GLASS.pick(net.minecraft.world.item.DyeColor.WHITE).defaultBlockState(),
                    Blocks.STAINED_GLASS.pick(net.minecraft.world.item.DyeColor.LIGHT_GRAY).defaultBlockState(),
                    Blocks.CALCITE.defaultBlockState(),
                    Blocks.LANTERN.defaultBlockState(),
                    Blocks.END_ROD.defaultBlockState().setValue(EndRodBlock.FACING, Direction.UP),
                    Blocks.STAINED_GLASS.pick(net.minecraft.world.item.DyeColor.LIGHT_BLUE).defaultBlockState()
            );
        }
    }

    public static void decorateRimColumn(
            LevelChunk dstChunk,
            ServerLevel memoryLevel,
            int targetX,
            int targetZ,
            int lx,
            int lz,
            int anchorY,
            float signedDist,
            boolean adjacentIsWater,
            EdgePalette palette,
            int[] observedBounds
    ) {
        decorateRimColumn(
                dstChunk, memoryLevel, targetX, targetZ, lx, lz, anchorY,
                signedDist, adjacentIsWater, palette, EdgeStyle.CLOUD_LANTERN, observedBounds
        );
    }

    public static void decorateRimColumn(
            LevelChunk dstChunk,
            ServerLevel memoryLevel,
            int targetX,
            int targetZ,
            int lx,
            int lz,
            int anchorY,
            float signedDist,
            boolean adjacentIsWater,
            EdgePalette palette,
            EdgeStyle edgeStyle,
            int[] observedBounds
    ) {
        if (edgeStyle == null) {
            edgeStyle = EdgeStyle.CLOUD_LANTERN;
        }
        if (edgeStyle == EdgeStyle.MINIMAL_MIST || signedDist < -9.0f || signedDist > 0.5f) {
            return;
        }

        switch (edgeStyle) {
            case CLOUD_LANTERN -> decorateCloudLantern(
                    dstChunk, memoryLevel, targetX, targetZ, lx, lz, anchorY,
                    signedDist, adjacentIsWater, palette, observedBounds
            );
            case CHERRY_VEIL -> decorateCherryVeil(
                    dstChunk, memoryLevel, targetX, targetZ, lx, lz, anchorY,
                    signedDist, adjacentIsWater, observedBounds
            );
            case FLOATING_CLIFF -> decorateFloatingCliff(
                    dstChunk, memoryLevel, targetX, targetZ, lx, lz, anchorY,
                    signedDist, adjacentIsWater, observedBounds
            );
            case MINIMAL_MIST -> {
                // Intentionally no physical rim blocks
            }
        }
    }

    private static void decorateCloudLantern(
            LevelChunk dstChunk,
            ServerLevel memoryLevel,
            int targetX,
            int targetZ,
            int lx,
            int lz,
            int anchorY,
            float signedDist,
            boolean adjacentIsWater,
            EdgePalette palette,
            int[] observedBounds
    ) {
        double wave = Math.sin(targetX * 0.14 + targetZ * 0.09) + Math.cos(targetX * 0.07 - targetZ * 0.16);
        int outwardSteps = Math.max(0, (int) Math.round(-signedDist));

        if (adjacentIsWater && signedDist >= -2.5f) {
            setBlockIfAir(dstChunk, memoryLevel, lx, anchorY, lz, palette.waterMist(), observedBounds);
            setBlockIfAir(dstChunk, memoryLevel, lx, anchorY - 1, lz, palette.primaryCloud(), observedBounds);
        }

        int cloudTopY = anchorY - Math.min(4, outwardSteps / 2) + (wave > 0.45 ? 1 : 0);
        int thickness;
        if (signedDist > -2.5f) {
            thickness = wave > 0.0 ? 8 : 6;
        } else if (signedDist > -4.5f) {
            thickness = wave > 0.0 ? 5 : 4;
        } else if (signedDist > -6.5f) {
            thickness = wave > -0.2 ? 3 : 2;
        } else {
            thickness = wave > -0.2 ? 2 : 1;
        }

        int hash = mixHash(targetX, targetZ);
        if (signedDist <= -6.5f && (hash & 3) == 0) {
            thickness = Math.max(0, thickness - 1);
        }

        for (int i = 0; i < thickness; i++) {
            int y = cloudTopY - i;
            BlockState block;
            if (i == 1 && thickness >= 3 && wave > 0.3 && signedDist > -5.5f) {
                block = palette.cloudCore();
            } else if (((targetX * 3 + targetZ * 5 + i) & 3) == 0 || wave < -0.15) {
                block = palette.secondaryCloud();
            } else {
                block = palette.primaryCloud();
            }
            setBlockIfAir(dstChunk, memoryLevel, lx, y, lz, block, observedBounds);
        }

        if (signedDist <= -3.5f && signedDist >= -8.5f && (hash & 31) == 0) {
            int wispY = cloudTopY + 1 + ((hash >>> 5) & 2);
            setBlockIfAir(dstChunk, memoryLevel, lx, wispY, lz,
                    ((hash & 64) == 0) ? palette.primaryCloud() : palette.secondaryCloud(), observedBounds);
        }

        if (signedDist >= -3.0f && signedDist < -2.0f
                && (Math.floorMod(targetX, 20) == 0 || Math.floorMod(targetZ, 20) == 0)) {
            placePostLight(dstChunk, memoryLevel, lx, cloudTopY + 1, lz,
                    palette.cloudCore(), palette.accentLight(), palette.ornament(), observedBounds);
        }
    }

    private static void decorateCherryVeil(
            LevelChunk dstChunk,
            ServerLevel memoryLevel,
            int targetX,
            int targetZ,
            int lx,
            int lz,
            int anchorY,
            float signedDist,
            boolean adjacentIsWater,
            int[] observedBounds
    ) {
        double wave = Math.sin(targetX * 0.16 + targetZ * 0.11) + Math.cos(targetX * 0.08 - targetZ * 0.14);
        int hash = mixHash(targetX, targetZ);

        BlockState pink = Blocks.STAINED_GLASS.pick(net.minecraft.world.item.DyeColor.PINK).defaultBlockState();
        BlockState white = Blocks.STAINED_GLASS.pick(net.minecraft.world.item.DyeColor.WHITE).defaultBlockState();
        BlockState magenta = Blocks.STAINED_GLASS.pick(net.minecraft.world.item.DyeColor.MAGENTA).defaultBlockState();
        BlockState leaves = Blocks.CHERRY_LEAVES.defaultBlockState();

        if (adjacentIsWater && signedDist >= -2.5f) {
            setBlockIfAir(dstChunk, memoryLevel, lx, anchorY, lz, pink, observedBounds);
        }

        int topY = anchorY - Math.min(3, Math.max(0, (int) Math.round(-signedDist) / 2));
        int depth = signedDist > -2.5f ? 7 : (signedDist > -5.5f ? 4 : 2);
        for (int i = 0; i < depth; i++) {
            BlockState veil = (i == 0 && wave > 0.35 && signedDist > -4.0f)
                    ? leaves
                    : (((hash + i) & 5) == 0 ? magenta : ((i & 1) == 0 ? pink : white));
            setBlockIfAir(dstChunk, memoryLevel, lx, topY - i, lz, veil, observedBounds);
        }

        // Drifting cherry blossom clusters in the upper curtain
        if (signedDist <= -2.0f && signedDist >= -7.5f && (hash & 15) == 0) {
            int petalY = topY + 2 + ((hash >>> 4) & 3);
            setBlockIfAir(dstChunk, memoryLevel, lx, petalY, lz,
                    (hash & 32) == 0 ? leaves : Blocks.STAINED_GLASS_PANE.pink().defaultBlockState(), observedBounds);
        }

        if (signedDist >= -3.0f && signedDist < -2.0f
                && (Math.floorMod(targetX, 20) == 0 || Math.floorMod(targetZ, 20) == 0)) {
            placePostLight(dstChunk, memoryLevel, lx, topY + 1, lz,
                    Blocks.WOOL.white().defaultBlockState(),
                    Blocks.LANTERN.defaultBlockState(),
                    leaves,
                    observedBounds);
        }
    }

    private static void decorateFloatingCliff(
            LevelChunk dstChunk,
            ServerLevel memoryLevel,
            int targetX,
            int targetZ,
            int lx,
            int lz,
            int anchorY,
            float signedDist,
            boolean adjacentIsWater,
            int[] observedBounds
    ) {
        if (signedDist < -7.5f) {
            return;
        }
        double wave = Math.sin(targetX * 0.18 - targetZ * 0.12) + Math.cos(targetX * 0.11 + targetZ * 0.15);
        int hash = mixHash(targetX, targetZ);

        // Tapered rocky cliff lip that hugs the edge and tapers underneath like a floating sky island
        int topY = anchorY - (signedDist < -4.0f ? 1 : 0) + (wave > 0.65 && signedDist > -3.5f ? 1 : 0);
        int rockDepth;
        if (signedDist > -2.0f) {
            rockDepth = 9 + (hash & 3);
        } else if (signedDist > -4.0f) {
            rockDepth = 6 + ((hash >>> 2) & 2);
        } else if (signedDist > -6.0f) {
            rockDepth = 3 + ((hash >>> 3) & 1);
        } else {
            rockDepth = wave > -0.25 ? 2 : 1;
        }

        BlockState topCap = adjacentIsWater
                ? Blocks.GRAVEL.defaultBlockState()
                : ((hash & 3) == 0 ? Blocks.MOSS_BLOCK.defaultBlockState() : Blocks.GRASS_BLOCK.defaultBlockState());

        for (int i = 0; i < rockDepth; i++) {
            int y = topY - i;
            BlockState rock;
            if (i == 0 && signedDist > -5.5f) {
                rock = topCap;
            } else if (i < 3) {
                rock = (hash & 7) == 0 ? Blocks.MOSSY_COBBLESTONE.defaultBlockState() : Blocks.ANDESITE.defaultBlockState();
            } else if (i < 6) {
                rock = ((hash + i) & 3) == 0 ? Blocks.COBBLESTONE.defaultBlockState() : Blocks.STONE.defaultBlockState();
            } else {
                rock = ((hash + i) & 1) == 0 ? Blocks.TUFF.defaultBlockState() : Blocks.DEEPSLATE.defaultBlockState();
            }
            setBlockIfAir(dstChunk, memoryLevel, lx, y, lz, rock, observedBounds);
        }

        if (signedDist >= -3.0f && signedDist < -2.0f
                && (Math.floorMod(targetX, 20) == 0 || Math.floorMod(targetZ, 20) == 0)) {
            placePostLight(dstChunk, memoryLevel, lx, topY + 1, lz,
                    Blocks.COBBLESTONE_WALL.defaultBlockState(),
                    Blocks.LANTERN.defaultBlockState(),
                    Blocks.MOSSY_COBBLESTONE_WALL.defaultBlockState(),
                    observedBounds);
        }
    }

    private static void placePostLight(
            LevelChunk dstChunk,
            ServerLevel memoryLevel,
            int lx,
            int baseY,
            int lz,
            BlockState basePost,
            BlockState accentLight,
            BlockState ornament,
            int[] observedBounds
    ) {
        setBlockIfAir(dstChunk, memoryLevel, lx, baseY, lz, basePost, observedBounds);
        if (accentLight.getBlock() instanceof LanternBlock) {
            setBlockIfAir(dstChunk, memoryLevel, lx, baseY + 3, lz, basePost, observedBounds);
            setBlockIfAir(dstChunk, memoryLevel, lx, baseY + 2, lz, accentLight.setValue(LanternBlock.HANGING, true), observedBounds);
            setBlockIfAir(dstChunk, memoryLevel, lx, baseY + 4, lz, ornament, observedBounds);
        } else {
            setBlockIfAir(dstChunk, memoryLevel, lx, baseY + 1, lz, accentLight, observedBounds);
            setBlockIfAir(dstChunk, memoryLevel, lx, baseY + 2, lz, ornament, observedBounds);
        }
    }

    private static void setBlockIfAir(
            LevelChunk dstChunk,
            ServerLevel memoryLevel,
            int lx,
            int y,
            int lz,
            BlockState state,
            int[] observedBounds
    ) {
        if (y < memoryLevel.getMinY() || y >= memoryLevel.getMaxY() + 1) {
            return;
        }
        int sectionIdx = dstChunk.getSectionIndex(y);
        if (sectionIdx < 0 || sectionIdx >= dstChunk.getSections().length) {
            return;
        }
        LevelChunkSection section = dstChunk.getSection(sectionIdx);
        int sy = y & 15;
        if (!section.getBlockState(lx, sy, lz).isAir()) {
            return;
        }
        boolean wasEmpty = section.hasOnlyAir();
        section.setBlockState(lx, sy, lz, state, false);
        if (wasEmpty && !section.hasOnlyAir()) {
            memoryLevel.getChunkSource().getLightEngine()
                    .updateSectionStatus(SectionPos.of(dstChunk.getPos(), dstChunk.getSectionYFromSectionIndex(sectionIdx)), false);
        }
        if (y < observedBounds[0]) {
            observedBounds[0] = y;
        }
        if (y > observedBounds[1]) {
            observedBounds[1] = y;
        }
    }

    public static boolean isNetherBiome(String biomeId) {
        if (biomeId == null || biomeId.isBlank()) {
            return false;
        }
        String b = biomeId.toLowerCase(Locale.ROOT);
        return b.contains("nether")
                || b.contains("crimson_forest")
                || b.contains("warped_forest")
                || b.contains("soul_sand_valley")
                || b.contains("basalt_deltas");
    }

    public static boolean isEndBiome(String biomeId) {
        if (biomeId == null || biomeId.isBlank()) {
            return false;
        }
        String b = biomeId.toLowerCase(Locale.ROOT);
        return b.contains(":the_end")
                || b.equals("the_end")
                || b.contains("end_highlands")
                || b.contains("end_midlands")
                || b.contains("end_barrens")
                || b.contains("small_end_islands");
    }

    public static float[] dimensionBackdropRgb(String biomeId) {
        if (biomeId == null || biomeId.isBlank()) {
            return null;
        }
        String b = biomeId.toLowerCase(Locale.ROOT);
        if (isEndBiome(b)) {
            return new float[]{0.094f, 0.075f, 0.094f};
        }
        if (isNetherBiome(b)) {
            if (b.contains("crimson_forest")) {
                return new float[]{0.200f, 0.012f, 0.012f};
            }
            if (b.contains("warped_forest")) {
                return new float[]{0.102f, 0.020f, 0.102f};
            }
            if (b.contains("soul_sand_valley")) {
                return new float[]{0.106f, 0.278f, 0.271f};
            }
            if (b.contains("basalt_deltas")) {
                return new float[]{0.408f, 0.373f, 0.439f};
            }
            return new float[]{0.200f, 0.031f, 0.031f};
        }
        return null;
    }

    public static DimensionType buildDimensionTypeOverride(DimensionType base, String biomeId) {
        if (base == null) {
            return null;
        }
        if (isEndBiome(biomeId)) {
            return new DimensionType(true, false, false, false, base.coordinateScale(),
                    base.minY(), base.height(), base.logicalHeight(), base.infiniburn(), 0f,base.monsterSettings(),
                    DimensionType.Skybox.END,net.minecraft.world.level.CardinalLighting.Type.DEFAULT,
                    base.attributes(), base.timelines(), base.defaultClock());
        }
        if (isNetherBiome(biomeId)) {
            return new DimensionType(true, false, false, false, base.coordinateScale(),
                    base.minY(), base.height(), base.logicalHeight(), base.infiniburn(), .1f,base.monsterSettings(),
                    DimensionType.Skybox.NONE,net.minecraft.world.level.CardinalLighting.Type.NETHER,
                    base.attributes(), base.timelines(), base.defaultClock());
        }
        return null;
    }

    public static BlockState pickUndergroundShellBlock(
            EdgeStyle edgeStyle,
            EdgePalette palette,
            int targetX,
            int y,
            int targetZ,
            int solidTopY,
            int minBuildY,
            boolean inWaterBand
    ) {
        return pickUndergroundShellBlock(
                edgeStyle, palette, targetX, y, targetZ, solidTopY, minBuildY, inWaterBand, "");
    }

    public static BlockState pickUndergroundShellBlock(
            EdgeStyle edgeStyle,
            EdgePalette palette,
            int targetX,
            int y,
            int targetZ,
            int solidTopY,
            int minBuildY,
            boolean inWaterBand,
            String biomeId
    ) {
        if (edgeStyle == null) {
            edgeStyle = EdgeStyle.CLOUD_LANTERN;
        }
        if (inWaterBand) {
            if (edgeStyle == EdgeStyle.CHERRY_VEIL) {
                return Blocks.STAINED_GLASS.pick(net.minecraft.world.item.DyeColor.PINK).defaultBlockState();
            }
            return palette != null ? palette.waterMist() : Blocks.STAINED_GLASS.pick(net.minecraft.world.item.DyeColor.LIGHT_BLUE).defaultBlockState();
        }
        int hash = mixHash(targetX * 31 + y * 17, targetZ * 31 - y * 13);
        if (isNetherBiome(biomeId)) {
            if (y <= minBuildY + 2) {
                return Blocks.BLACKSTONE.defaultBlockState();
            }
            if ((hash & 7) == 0) {
                return Blocks.BLACKSTONE.defaultBlockState();
            }
            if ((hash & 15) == 1) {
                return Blocks.BASALT.defaultBlockState();
            }
            return Blocks.NETHERRACK.defaultBlockState();
        }
        if (isEndBiome(biomeId)) {
            if (y <= minBuildY + 2 && (hash & 3) == 0) {
                return Blocks.OBSIDIAN.defaultBlockState();
            }
            if ((hash & 7) == 0) {
                return Blocks.END_STONE_BRICKS.defaultBlockState();
            }
            return Blocks.END_STONE.defaultBlockState();
        }
        if (y <= minBuildY + 1) {
            return Blocks.DEEPSLATE.defaultBlockState();
        }

        int depthBelowTop = solidTopY - y;
        return switch (edgeStyle) {
            case CHERRY_VEIL -> {
                if (depthBelowTop < 3) {
                    yield ((hash & 3) == 0 ? Blocks.CONCRETE.white() : Blocks.CALCITE).defaultBlockState();
                } else if (y >= 0) {
                    yield ((hash & 3) == 0 ? Blocks.CALCITE : Blocks.SMOOTH_STONE).defaultBlockState();
                } else {
                    yield ((hash & 3) == 0 ? Blocks.TUFF : Blocks.DEEPSLATE).defaultBlockState();
                }
            }
            case FLOATING_CLIFF -> {
                if (depthBelowTop < 2) {
                    yield ((hash & 3) == 0 ? Blocks.MOSS_BLOCK : Blocks.COARSE_DIRT).defaultBlockState();
                } else if (y >= 8) {
                    yield ((hash & 3) == 0 ? Blocks.COBBLESTONE
                            : ((hash & 7) == 1 ? Blocks.ANDESITE : Blocks.STONE)).defaultBlockState();
                } else if (y >= 0) {
                    yield ((hash & 1) == 0 ? Blocks.TUFF : Blocks.STONE).defaultBlockState();
                } else {
                    yield ((hash & 3) == 0 ? Blocks.TUFF : Blocks.DEEPSLATE).defaultBlockState();
                }
            }
            case CLOUD_LANTERN, MINIMAL_MIST -> {
                if (y >= 8) {
                    yield ((hash & 3) == 0 ? Blocks.ANDESITE : Blocks.STONE).defaultBlockState();
                } else if (y >= 0) {
                    yield ((hash & 2) == 0 ? Blocks.TUFF
                            : ((hash & 1) == 0 ? Blocks.STONE : Blocks.DEEPSLATE)).defaultBlockState();
                } else {
                    yield ((hash & 3) == 0 ? Blocks.TUFF : Blocks.DEEPSLATE).defaultBlockState();
                }
            }
        };
    }

    public static void fillUndergroundShellColumn(
            LevelChunk dstChunk,
            ServerLevel memoryLevel,
            int targetX,
            int targetZ,
            int lx,
            int lz,
            int shellBottomY,
            int solidTopY,
            int waterTopY,
            EdgeStyle edgeStyle,
            EdgePalette palette,
            int[] observedBounds,
            IntPredicate skipY
    ) {
        fillUndergroundShellColumn(
                dstChunk, memoryLevel, targetX, targetZ, lx, lz,
                shellBottomY, solidTopY, waterTopY, edgeStyle, palette, observedBounds, skipY, "");
    }

    public static void fillUndergroundShellColumn(
            LevelChunk dstChunk,
            ServerLevel memoryLevel,
            int targetX,
            int targetZ,
            int lx,
            int lz,
            int shellBottomY,
            int solidTopY,
            int waterTopY,
            EdgeStyle edgeStyle,
            EdgePalette palette,
            int[] observedBounds,
            IntPredicate skipY,
            String biomeId
    ) {
        int minBuild = memoryLevel.getMinY();
        int maxBuild = memoryLevel.getMaxY() + 1 - 1;
        int topY = Math.min(maxBuild, Math.max(solidTopY, waterTopY));
        int bottomY = Math.max(minBuild, shellBottomY);
        if (bottomY > topY) {
            return;
        }

        int lastSecIdx = Integer.MIN_VALUE;
        LevelChunkSection section = null;
        boolean sectionWasEmpty = false;
        boolean sectionUpdated = false;
        int minObserved = Integer.MAX_VALUE;
        int maxObserved = Integer.MIN_VALUE;

        for (int y = bottomY; y <= topY; y++) {
            if (skipY != null && skipY.test(y)) {
                continue;
            }
            int secIdx = dstChunk.getSectionIndex(y);
            if (secIdx < 0 || secIdx >= dstChunk.getSections().length) {
                continue;
            }
            if (secIdx != lastSecIdx) {
                if (sectionUpdated && sectionWasEmpty && section != null && !section.hasOnlyAir()) {
                    memoryLevel.getChunkSource().getLightEngine().updateSectionStatus(
                            SectionPos.of(dstChunk.getPos(), dstChunk.getSectionYFromSectionIndex(lastSecIdx)),
                            false
                    );
                }
                lastSecIdx = secIdx;
                section = dstChunk.getSection(secIdx);
                sectionWasEmpty = section.hasOnlyAir();
                sectionUpdated = false;
            }
            int sy = y & 15;
            if (!section.getBlockState(lx, sy, lz).isAir()) {
                continue;
            }
            boolean inWaterBand = y > solidTopY && y <= waterTopY;
            BlockState block = pickUndergroundShellBlock(
                    edgeStyle, palette, targetX, y, targetZ, solidTopY, minBuild, inWaterBand, biomeId);
            section.setBlockState(lx, sy, lz, block, false);
            sectionUpdated = true;
            if (y < minObserved) {
                minObserved = y;
            }
            if (y > maxObserved) {
                maxObserved = y;
            }
        }

        if (sectionUpdated && sectionWasEmpty && section != null && !section.hasOnlyAir()) {
            memoryLevel.getChunkSource().getLightEngine().updateSectionStatus(
                    SectionPos.of(dstChunk.getPos(), dstChunk.getSectionYFromSectionIndex(lastSecIdx)),
                    false
            );
        }
        if (observedBounds != null && minObserved <= maxObserved) {
            if (minObserved < observedBounds[0]) {
                observedBounds[0] = minObserved;
            }
            if (maxObserved > observedBounds[1]) {
                observedBounds[1] = maxObserved;
            }
        }
    }

    private static int mixHash(int x, int z) {
        int h = x * 374761393 + z * 668265263;
        h = (h ^ (h >>> 13)) * 1274126177;
        return h ^ (h >>> 16);
    }
}
