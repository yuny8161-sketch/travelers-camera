package com.framebound.world;

import com.framebound.CameraSettings;
import com.framebound.EdgeStyle;
import com.framebound.FrameboundMod;
import com.framebound.WeatherMode;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ThreadedLevelLightEngine;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.Container;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EndRodBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.StainedGlassBlock;
import net.minecraft.world.level.block.entity.BannerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.CampfireBlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class MemorySnapshotBuilder {
    public static final int IMMEDIATE_CORE_RADIUS = 18;
    public static final int CORE_RADIUS = 28;
    public static final int RIM_WIDTH = 9;
    public static final int SHELL_PAD = 2;
    public static final int[][] CARDINAL_OFFSETS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    private MemorySnapshotBuilder() {
    }

    public record ColumnOffset(int dx, int dz, int distSq, float signedDist, byte interiorNeighborMask) {
        public ColumnOffset(int dx, int dz, int distSq, float signedDist) {
            this(dx, dz, distSq, signedDist, (byte) 0);
        }

        public boolean isUndergroundShell() {
            return signedDist < 0.0f && interiorNeighborMask != 0;
        }
    }

    public record ChunkCopyBatch(int dstChunkX, int dstChunkZ, int chunkDistSq, List<ColumnOffset> columns) {
    }

    public static int mapSectionIndex(int srcSecIdx, int srcMinSectionY, int dstMinSectionY, int dstSectionCount) {
        int secY = srcMinSectionY + srcSecIdx;
        int dstIdx = secY - dstMinSectionY;
        return (dstIdx >= 0 && dstIdx < dstSectionCount) ? dstIdx : -1;
    }

    public static int computeMaxRange(int serverViewChunks, int clientRenderChunks, float zoom) {
        int viewBlocks = Math.max(serverViewChunks, clientRenderChunks) * 16;
        int base = Math.max(160, Math.min(256, viewBlocks));
        return Math.min(256, Math.max(base, (int) (base + (zoom - 1.0f) * 16.0f)));
    }

    public static int computeLoadedRange(ServerLevel srcLevel, BlockPos playerBlock, int desiredMaxRange, int coreRadius) {
        int pcx = playerBlock.getX() >> 4;
        int pcz = playerBlock.getZ() >> 4;
        int maxChunkRadius = Math.max(2, (desiredMaxRange / 16) + 1);
        int loadedChunks = 1;
        for (int r = 2; r <= maxChunkRadius; r++) {
            if (!srcLevel.hasChunk(pcx + r, pcz)
                    || !srcLevel.hasChunk(pcx - r, pcz)
                    || !srcLevel.hasChunk(pcx, pcz + r)
                    || !srcLevel.hasChunk(pcx, pcz - r)) {
                break;
            }
            loadedChunks = r;
        }
        int loadedLimit = Math.max(coreRadius + 4, Math.max(2, loadedChunks - 1) * 16 - 6);
        return Math.max(CameraSettings.MIN_FORWARD, Math.min(desiredMaxRange, loadedLimit));
    }

    public static double edgeRipple(double dx, double dz) {
        return Math.sin(dx * 0.085 + dz * 0.055) * 3.0 + Math.cos(dx * 0.045 - dz * 0.095) * 2.5;
    }

    public static double signedDistanceInside(
            double dx,
            double dz,
            double yaw,
            double pitch,
            int maxRange,
            int coreRadius,
            int horizontalAngleDeg
    ) {
        double ripple = edgeRipple(dx, dz);
        double dist = Math.hypot(dx, dz);
        if (horizontalAngleDeg >= CameraSettings.CIRCLE_ANGLE) {
            return maxRange - dist;
        }
        double dCore = (coreRadius + ripple * 0.6) - dist;

        double yawRad = Math.toRadians(yaw);
        double horizForwardX = -Math.sin(yawRad);
        double horizForwardZ = Math.cos(yawRad);

        double hHalfRad = Math.toRadians(Math.max(40.0, Math.min(165.0, horizontalAngleDeg)) * 0.5);
        double hHalfTan = Math.max(Math.tan(hHalfRad), Math.abs(pitch) > 50.0 ? 1.25 : 0.45);

        double forwardDist = dx * horizForwardX + dz * horizForwardZ;
        double sideDist = Math.abs(-dx * horizForwardZ + dz * horizForwardX);

        double dFar = (maxRange + ripple) - dist;
        double dBack = forwardDist + Math.min(12.0, coreRadius * 0.5);
        double dSide = ((forwardDist + Math.max(12.0, coreRadius * 0.6)) * hHalfTan + ripple - sideDist) / Math.hypot(1.0, hHalfTan);

        double dWedge = Math.min(dFar, Math.min(dBack, dSide));
        return Math.max(dCore, dWedge);
    }

    public static byte computeInteriorNeighborMask(
            int dx,
            int dz,
            double yaw,
            double pitch,
            int maxRange,
            int coreRadius,
            int horizontalAngleDeg,
            double selfSigned
    ) {
        if (selfSigned >= 0.0 || selfSigned < -2.5) {
            return 0;
        }
        byte mask = 0;
        for (int i = 0; i < CARDINAL_OFFSETS.length; i++) {
            double nbSigned = signedDistanceInside(
                    dx + CARDINAL_OFFSETS[i][0],
                    dz + CARDINAL_OFFSETS[i][1],
                    yaw, pitch, maxRange, coreRadius, horizontalAngleDeg
            );
            if (nbSigned >= 0.0) {
                mask |= (byte) (1 << i);
            }
        }
        return mask;
    }

    public static List<ColumnOffset> collectCaptureColumns(
            double yaw,
            double pitch,
            int maxRange,
            int coreRadius,
            int horizontalAngleDeg,
            boolean includeRim
    ) {
        return collectCaptureColumns(yaw, pitch, maxRange, coreRadius, horizontalAngleDeg, includeRim, false);
    }

    public static List<ColumnOffset> collectCaptureColumns(
            double yaw,
            double pitch,
            int maxRange,
            int coreRadius,
            int horizontalAngleDeg,
            boolean includeRim,
            boolean includeUndergroundShell
    ) {
        int rimPad = includeRim ? RIM_WIDTH : (includeUndergroundShell ? SHELL_PAD : 0);
        int outerMax = Math.max(maxRange, coreRadius) + rimPad + 6;
        int outerMaxSq = outerMax * outerMax;
        List<ColumnOffset> columns = new ArrayList<>();

        for (int dx = -outerMax; dx <= outerMax; dx++) {
            for (int dz = -outerMax; dz <= outerMax; dz++) {
                int distSq = dx * dx + dz * dz;
                if (distSq > outerMaxSq) {
                    continue;
                }
                double signed = signedDistanceInside(dx, dz, yaw, pitch, maxRange, coreRadius, horizontalAngleDeg);
                if (signed >= 0.0) {
                    columns.add(new ColumnOffset(dx, dz, distSq, (float) signed, (byte) 0));
                } else if (signed >= -rimPad) {
                    byte mask = includeUndergroundShell
                            ? computeInteriorNeighborMask(dx, dz, yaw, pitch, maxRange, coreRadius, horizontalAngleDeg, signed)
                            : 0;
                    if (includeRim || mask != 0) {
                        columns.add(new ColumnOffset(dx, dz, distSq, (float) signed, mask));
                    }
                }
            }
        }
        columns.sort(Comparator.comparingInt(ColumnOffset::distSq));
        return columns;
    }

    public static FrameboundSavedData.MemorySlotData createSnapshot(
            ServerPlayer player,
            UUID photoId,
            String title,
            String note,
            String biomeId,
            float yaw,
            float pitch,
            float zoom,
            float verticalFovDegrees,
            int clientRenderChunks,
            CameraSettings rawSettings,
            long dayTime,
            float rainLevel,
            float thunderLevel
    ) {
        MinecraftServer server = player.level().getServer();
        ServerLevel srcLevel = player.level();
        ServerLevel memoryLevel = server.getLevel(FrameboundMod.MEMORY_WORLD_KEY);
        if (memoryLevel == null) {
            throw new IllegalStateException("Memory world dimension framebound:memory_world is not loaded");
        }

        CameraSettings settings = (rawSettings != null ? rawSettings : CameraSettings.DEFAULT).sanitized();
        FrameboundSavedData savedData = FrameboundSavedData.get(server);
        int slotIndex = savedData.allocateSlotIndex();
        int centerX = FrameboundSavedData.slotCenterX(slotIndex);
        int centerZ = FrameboundSavedData.slotCenterZ(slotIndex);

        BlockPos playerBlock = player.blockPosition();
        int yOffset;
        if (srcLevel.getMinY() >= memoryLevel.getMinY()
                && srcLevel.getMaxY() + 1 <= memoryLevel.getMaxY() + 1) {
            yOffset = 0;
        } else {
            yOffset = FrameboundSavedData.SLOT_CENTER_Y - playerBlock.getY();
        }
        int spawnY = Math.max(memoryLevel.getMinY() + 4,
                Math.min(memoryLevel.getMaxY() + 1 - 8, playerBlock.getY() + yOffset));

        int serverViewChunks = server.getPlayerList().getViewDistance();
        int maxViewBlocks = Math.max(serverViewChunks, clientRenderChunks) * 16;
        int desiredMaxRange = Math.min(settings.forwardRange(), Math.max(CameraSettings.MIN_FORWARD, maxViewBlocks));
        int effectiveAngle = settings.effectiveHorizontalAngle();
        int minLoadedCore = settings.circular() ? CameraSettings.MIN_CORE : settings.coreRadius();
        int maxRange = computeLoadedRange(srcLevel, playerBlock, desiredMaxRange, minLoadedCore);
        int storedCoreRadius = settings.circular() ? Math.min(maxRange, settings.coreRadius()) : settings.coreRadius();
        List<ColumnOffset> allColumns = collectCaptureColumns(
                yaw, pitch, maxRange, storedCoreRadius, effectiveAngle, settings.edgeStyle().hasPhysicalRim(), true
        );

        int minDx = -storedCoreRadius;
        int maxDx = storedCoreRadius;
        int minDz = -storedCoreRadius;
        int maxDz = storedCoreRadius;
        for (ColumnOffset col : allColumns) {
            if (col.signedDist() >= 0.0f) {
                minDx = Math.min(minDx, col.dx());
                maxDx = Math.max(maxDx, col.dx());
                minDz = Math.min(minDz, col.dz());
                maxDz = Math.max(maxDz, col.dz());
            }
        }

        MemoryEdgeDecorator.EdgePalette palette = MemoryEdgeDecorator.EdgePalette.forPhoto(biomeId, dayTime, rainLevel);
        double vHalfRad = Math.toRadians(Math.max(50.0, verticalFovDegrees) * 0.5 + 18.0);
        double lookY = -Math.sin(Math.toRadians(pitch));
        double tanVHalf = Math.tan(vHalfRad);

        int centerChunkX = centerX >> 4;
        int centerChunkZ = centerZ >> 4;
        Map<Long, List<ColumnOffset>> byChunk = new LinkedHashMap<>();
        for (ColumnOffset col : allColumns) {
            int dcx = (centerX + col.dx()) >> 4;
            int dcz = (centerZ + col.dz()) >> 4;
            long key = ChunkPos.pack(dcx, dcz);
            byChunk.computeIfAbsent(key, k -> new ArrayList<>()).add(col);
        }

        List<ChunkCopyBatch> immediateBatches = new ArrayList<>();
        List<ChunkCopyBatch> deferredBatches = new ArrayList<>();
        for (Map.Entry<Long, List<ColumnOffset>> entry : byChunk.entrySet()) {
            long key = entry.getKey();
            int dcx = ChunkPos.getX(key);
            int dcz = ChunkPos.getZ(key);
            int cdx = dcx - centerChunkX;
            int cdz = dcz - centerChunkZ;
            int chunkDistSq = cdx * cdx + cdz * cdz;
            ChunkCopyBatch batch = new ChunkCopyBatch(dcx, dcz, chunkDistSq, entry.getValue());
            if (chunkDistSq <= 4) {
                immediateBatches.add(batch);
            } else {
                deferredBatches.add(batch);
            }
        }
        immediateBatches.sort(Comparator.comparingInt(ChunkCopyBatch::chunkDistSq));
        deferredBatches.sort(Comparator.comparingInt(ChunkCopyBatch::chunkDistSq));

        int initMinY = Math.max(memoryLevel.getMinY(), srcLevel.getMinY() + yOffset);
        int[] observedBounds = new int[]{initMinY, spawnY + 24};
        HolderLookup.Provider registries = server.registryAccess();

        for (ChunkCopyBatch batch : immediateBatches) {
            copyChunkBatch(server, srcLevel, memoryLevel, registries, playerBlock, centerX, centerZ, yOffset,
                    lookY, tanVHalf, settings.edgeStyle(), palette, biomeId, batch, observedBounds);
        }

        int flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
        BlockPos spawnFeet = new BlockPos(centerX, spawnY, centerZ);
        BlockPos spawnHead = spawnFeet.above();
        BlockPos spawnFloor = spawnFeet.below();
        if (!memoryLevel.getBlockState(spawnFeet).getCollisionShape(memoryLevel, spawnFeet).isEmpty()) {
            memoryLevel.setBlock(spawnFeet, Blocks.AIR.defaultBlockState(), flags);
        }
        if (!memoryLevel.getBlockState(spawnHead).getCollisionShape(memoryLevel, spawnHead).isEmpty()) {
            memoryLevel.setBlock(spawnHead, Blocks.AIR.defaultBlockState(), flags);
        }
        if (memoryLevel.getBlockState(spawnFloor).isAir()) {
            memoryLevel.setBlock(spawnFloor, Blocks.OAK_PLANKS.defaultBlockState(), flags);
        }

        FrameboundSavedData.MemorySlotData slotData = new FrameboundSavedData.MemorySlotData(
                slotIndex,
                photoId,
                centerX,
                spawnY,
                centerZ,
                centerX + minDx,
                centerX + maxDx,
                centerZ + minDz,
                centerZ + maxDz,
                Math.max(maxRange, settings.coreRadius()),
                observedBounds[0],
                observedBounds[1],
                yaw,
                pitch,
                zoom,
                verticalFovDegrees,
                maxRange,
                storedCoreRadius,
                effectiveAngle,
                settings.cloudRim(),
                biomeId,
                dayTime,
                rainLevel,
                thunderLevel,
                title,
                note,
                new HashSet<>(),
                false,
                settings.edgeStyle(),
                WeatherMode.AUTO,
                settings.filter(),
                settings.applyFilterInWorld()
        );
        savedData.putMemorySlot(slotData);

        if (deferredBatches.isEmpty()) {
            MemorySnapshotBackup.saveSlotBackup(server, memoryLevel, slotData);
        } else {
            MemorySnapshotCopyQueue.enqueue(new MemorySnapshotCopyQueue.CopyTask(
                    player.getUUID(),
                    srcLevel.dimension(),
                    memoryLevel.dimension(),
                    slotIndex,
                    title,
                    playerBlock,
                    centerX,
                    centerZ,
                    yOffset,
                    lookY,
                    tanVHalf,
                    settings.edgeStyle(),
                    palette,
                    biomeId,
                    deferredBatches
            ));
        }
        return slotData;
    }

    public static void copyChunkBatch(
            MinecraftServer server,
            ServerLevel srcLevel,
            ServerLevel memoryLevel,
            HolderLookup.Provider registries,
            BlockPos playerBlock,
            int centerX,
            int centerZ,
            int yOffset,
            double lookY,
            double tanVHalf,
            EdgeStyle edgeStyle,
            MemoryEdgeDecorator.EdgePalette palette,
            ChunkCopyBatch batch,
            int[] observedBounds
    ) {
        copyChunkBatch(server, srcLevel, memoryLevel, registries, playerBlock, centerX, centerZ, yOffset,
                lookY, tanVHalf, edgeStyle, palette, "", batch, observedBounds);
    }

    public static void copyChunkBatch(
            MinecraftServer server,
            ServerLevel srcLevel,
            ServerLevel memoryLevel,
            HolderLookup.Provider registries,
            BlockPos playerBlock,
            int centerX,
            int centerZ,
            int yOffset,
            double lookY,
            double tanVHalf,
            EdgeStyle edgeStyle,
            MemoryEdgeDecorator.EdgePalette palette,
            String biomeId,
            ChunkCopyBatch batch,
            int[] observedBounds
    ) {
        LevelChunk dstChunk = memoryLevel.getChunk(batch.dstChunkX(), batch.dstChunkZ());
        ThreadedLevelLightEngine lightEngine = memoryLevel.getChunkSource().getLightEngine();

        Map<Long, ChunkAccess> srcChunkCache = new HashMap<>();
        BlockPos.MutableBlockPos srcPos = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos dstPos = new BlockPos.MutableBlockPos();
        List<BlockPos> deferredBlockEntities = new ArrayList<>();

        int minSrcBound = srcLevel.getMinY();
        int maxSrcBound = srcLevel.getMaxY() + 1 - 1;
        int minMemBound = memoryLevel.getMinY();
        int maxMemBound = memoryLevel.getMaxY() + 1 - 1;
        boolean hasCeiling = srcLevel.dimensionType().hasCeiling();
        boolean underCeiling = hasCeiling && playerBlock.getY() < srcLevel.dimensionType().logicalHeight();

        for (ColumnOffset col : batch.columns()) {
            int wx = playerBlock.getX() + col.dx();
            int wz = playerBlock.getZ() + col.dz();
            int scx = wx >> 4;
            int scz = wz >> 4;
            long srcChunkKey = ChunkPos.pack(scx, scz);
            ChunkAccess srcChunk = srcChunkCache.computeIfAbsent(srcChunkKey,
                    k -> srcLevel.getChunk(scx, scz));

            int targetX = centerX + col.dx();
            int targetZ = centerZ + col.dz();
            int lx = targetX & 15;
            int lz = targetZ & 15;
            int sxLocal = wx & 15;
            int szLocal = wz & 15;

            int worldSurfaceTop = srcChunk.getHeight(Heightmap.Types.WORLD_SURFACE, sxLocal, szLocal);
            int surfaceBlockY = worldSurfaceTop > minSrcBound ? worldSurfaceTop - 1 : playerBlock.getY() - 1;

            if (col.signedDist() >= 0.0f) {
                int minY = minSrcBound;
                int maxY = hasCeiling ? maxSrcBound : Math.min(maxSrcBound, Math.max(worldSurfaceTop, playerBlock.getY() + 1));

                if (yOffset == 0) {
                    int minSecIdx = Math.max(0, srcChunk.getSectionIndex(minY));
                    int maxSecIdx = Math.min(srcChunk.getSections().length - 1, srcChunk.getSectionIndex(maxY));
                    int biomeMaxSecIdx = hasCeiling
                            ? maxSecIdx
                            : Math.min(srcChunk.getSections().length - 1,
                                    srcChunk.getSectionIndex(Math.min(maxSrcBound, Math.max(maxY, playerBlock.getY() + 32))));
                    int srcMinSecY = srcChunk.getMinSectionY();
                    int dstMinSecY = dstChunk.getMinSectionY();
                    int dstSecCount = dstChunk.getSections().length;
                    for (int srcSecIdx = minSecIdx; srcSecIdx <= biomeMaxSecIdx; srcSecIdx++) {
                        LevelChunkSection srcSec = srcChunk.getSection(srcSecIdx);
                        int dstSecIdx = mapSectionIndex(srcSecIdx, srcMinSecY, dstMinSecY, dstSecCount);
                        if (dstSecIdx < 0) {
                            continue;
                        }
                        LevelChunkSection dstSec = dstChunk.getSection(dstSecIdx);
                        if (srcSecIdx > maxSecIdx || srcSec.hasOnlyAir()) {
                            copySectionColumnBiomes(srcSec, sxLocal, szLocal, dstSec, lx, lz);
                            continue;
                        }
                        int secY = srcChunk.getSectionYFromSectionIndex(srcSecIdx);
                        int secBaseY = secY << 4;
                        int localYStart = Math.max(0, minY - secBaseY);
                        int localYEnd = Math.min(15, maxY - secBaseY);
                        boolean wasEmpty = dstSec.hasOnlyAir();
                        boolean copiedAny = false;

                        for (int ly = localYStart; ly <= localYEnd; ly++) {
                            BlockState state = srcSec.getBlockState(sxLocal, ly, szLocal);
                            if (state.is(Blocks.MOVING_PISTON))
                                state = settledPiston(srcChunk, srcPos.set(wx, secBaseY + ly, wz));
                            if (state.isAir()) {
                                continue;
                            }
                            dstSec.setBlockState(lx, ly, lz, state, false);
                            copiedAny = true;
                            int ty = secBaseY + ly;
                            if (ty < observedBounds[0]) {
                                observedBounds[0] = ty;
                            }
                            if (ty > observedBounds[1]) {
                                observedBounds[1] = ty;
                            }
                            if (state.hasBlockEntity()) {
                                deferredBlockEntities.add(new BlockPos(wx, ty, wz));
                            }
                        }

                        if (copiedAny && wasEmpty && !dstSec.hasOnlyAir()) {
                            lightEngine.updateSectionStatus(
                                    SectionPos.of(dstChunk.getPos(), secY),
                                    false
                            );
                        }
                        copySectionColumnBiomes(srcSec, sxLocal, szLocal, dstSec, lx, lz);
                    }
                } else {
                    int lastBiomeSection = Integer.MIN_VALUE;
                    for (int sy = minY; sy <= maxY; sy++) {
                        int ty = sy + yOffset;
                        if (ty < minMemBound || ty > maxMemBound) {
                            continue;
                        }
                        srcPos.set(wx, sy, wz);
                        BlockState state = srcChunk.getBlockState(srcPos);
                        if (state.is(Blocks.MOVING_PISTON)) state = settledPiston(srcChunk, srcPos);
                        if (state.isAir()) {
                            continue;
                        }
                        int dstSecIdx = dstChunk.getSectionIndex(ty);
                        if (dstSecIdx < 0 || dstSecIdx >= dstChunk.getSections().length) {
                            continue;
                        }
                        LevelChunkSection dstSec = dstChunk.getSection(dstSecIdx);
                        boolean wasEmpty = dstSec.hasOnlyAir();
                        dstSec.setBlockState(lx, ty & 15, lz, state, false);
                        if (wasEmpty && !dstSec.hasOnlyAir()) {
                            lightEngine.updateSectionStatus(SectionPos.of(dstChunk.getPos(), dstChunk.getSectionYFromSectionIndex(dstSecIdx)), false);
                        }
                        if (dstSecIdx != lastBiomeSection) {
                            copyBiomeCell(srcChunk, sy, sxLocal, szLocal, dstSec, ty, lx, lz);
                            lastBiomeSection = dstSecIdx;
                        }
                        if (ty < observedBounds[0]) {
                            observedBounds[0] = ty;
                        }
                        if (ty > observedBounds[1]) {
                            observedBounds[1] = ty;
                        }
                        if (state.hasBlockEntity()) {
                            deferredBlockEntities.add(new BlockPos(wx, sy, wz));
                        }
                    }
                }
            }

            if (col.isUndergroundShell()) {
                int minBottom = Integer.MAX_VALUE;
                int maxSolid = Integer.MIN_VALUE;
                int maxWater = Integer.MIN_VALUE;
                int mask = col.interiorNeighborMask() & 0xF;
                for (int i = 0; i < CARDINAL_OFFSETS.length; i++) {
                    if ((mask & (1 << i)) == 0) {
                        continue;
                    }
                    int nwx = wx + CARDINAL_OFFSETS[i][0];
                    int nwz = wz + CARDINAL_OFFSETS[i][1];
                    int nscx = nwx >> 4;
                    int nscz = nwz >> 4;
                    ChunkAccess nbChunk = srcChunkCache.computeIfAbsent(
                            ChunkPos.pack(nscx, nscz), k -> srcLevel.getChunk(nscx, nscz));
                    int[] span = findColumnVerticalSpan(nbChunk, nwx & 15, nwz & 15, minSrcBound, maxSrcBound);
                    if (span != null) {
                        minBottom = Math.min(minBottom, span[0]);
                        maxSolid = Math.max(maxSolid, span[1]);
                        maxWater = Math.max(maxWater, span[2]);
                    }
                }
                if (minBottom != Integer.MAX_VALUE) {
                    int shellBottomY = Math.max(minMemBound, Math.min(maxMemBound, minBottom + yOffset));
                    int maxCap = hasCeiling ? maxMemBound - 1 : maxMemBound;
                    int solidTopY = Math.max(minMemBound, Math.min(maxCap, maxSolid + yOffset));
                    int waterTopY = Math.max(minMemBound, Math.min(maxCap, maxWater + yOffset));
                    MemoryEdgeDecorator.fillUndergroundShellColumn(
                            dstChunk,
                            memoryLevel,
                            targetX,
                            targetZ,
                            lx,
                            lz,
                            shellBottomY,
                            solidTopY,
                            waterTopY,
                            edgeStyle,
                            palette,
                            observedBounds,
                            null,
                            biomeId
                    );
                }
            }

            if (!underCeiling && edgeStyle.hasPhysicalRim() && col.signedDist() < 0.5f) {
                int anchorY = Math.max(minMemBound + 4, Math.min(maxMemBound - 6, surfaceBlockY + yOffset));
                boolean adjacentIsWater = false;
                if (worldSurfaceTop > minSrcBound) {
                    srcPos.set(wx, surfaceBlockY, wz);
                    adjacentIsWater = srcChunk.getBlockState(srcPos).getFluidState().is(FluidTags.WATER);
                    int rimSecIdx = dstChunk.getSectionIndex(anchorY);
                    if (rimSecIdx >= 0 && rimSecIdx < dstChunk.getSections().length) {
                        copyBiomeCell(srcChunk, surfaceBlockY, sxLocal, szLocal, dstChunk.getSection(rimSecIdx), anchorY, lx, lz);
                    }
                }

                MemoryEdgeDecorator.decorateRimColumn(
                        dstChunk,
                        memoryLevel,
                        targetX,
                        targetZ,
                        lx,
                        lz,
                        anchorY,
                        col.signedDist(),
                        adjacentIsWater,
                        palette,
                        edgeStyle,
                        observedBounds
                );
            }
        }

        // Carry pending redstone pulses across the world/time offset.
        for (ChunkAccess source : srcChunkCache.values()) {
            if (!(source instanceof LevelChunk loaded)) continue;
            if (!(loaded.getBlockTicks() instanceof net.minecraft.world.ticks.LevelChunkTicks<Block> ticks)) continue;
            ticks.getAll().filter(t -> RedstoneRecovery.component(t.type())).toList().forEach(t -> {
                BlockPos target = t.pos().offset(centerX - playerBlock.getX(), yOffset, centerZ - playerBlock.getZ());
                if ((target.getX() >> 4) != batch.dstChunkX() || (target.getZ() >> 4) != batch.dstChunkZ()
                        || !dstChunk.getBlockState(target).is(t.type())) return;
                if (batch.columns().stream().noneMatch(c -> centerX + c.dx() == target.getX()
                        && centerZ + c.dz() == target.getZ())) return;
                memoryLevel.scheduleTick(target, t.type(), RedstoneRecovery.delay(t.triggerTick(), srcLevel.getGameTime()), t.priority());
            });
        }

        // Copy safe decorative block entities after terrain section edits
        for (BlockPos srcBeWorldPos : deferredBlockEntities) {
            SceneProps.restoreShell(dstChunk, srcBeWorldPos.offset(centerX - playerBlock.getX(),
                    yOffset, centerZ - playerBlock.getZ()));
            BlockEntity srcBe = srcLevel.getBlockEntity(srcBeWorldPos);
            if (isSafeDecorativeBlockEntity(srcBe)) {
                dstPos.set(centerX + (srcBeWorldPos.getX() - playerBlock.getX()),
                        srcBeWorldPos.getY() + yOffset,
                        centerZ + (srcBeWorldPos.getZ() - playerBlock.getZ()));
                BlockState state = dstChunk.getBlockState(dstPos);
                memoryLevel.setBlock(dstPos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                BlockEntity dstBe = memoryLevel.getBlockEntity(dstPos);
                if (dstBe != null) {
                    CompoundTag beTag = srcBe.saveWithoutMetadata(registries);
                    dstBe.loadWithComponents(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING, registries, beTag));
                    dstBe.setChanged();
                }
            }
        }

        ChunkLightingHelper.relightChunk(server, memoryLevel, dstChunk, false, false);
    }

    @SuppressWarnings("unchecked")
    private static void copySectionColumnBiomes(
            LevelChunkSection srcSec,
            int sxLocal,
            int szLocal,
            LevelChunkSection dstSec,
            int lx,
            int lz
    ) {
        if (!(dstSec.getBiomes() instanceof PalettedContainer<?> rawContainer)) {
            return;
        }
        PalettedContainer<Holder<Biome>> container = (PalettedContainer<Holder<Biome>>) rawContainer;
        int srcQx = sxLocal >> 2;
        int srcQz = szLocal >> 2;
        int dstQx = lx >> 2;
        int dstQz = lz >> 2;
        for (int qy = 0; qy < 4; qy++) {
            Holder<Biome> biome = srcSec.getNoiseBiome(srcQx, qy, srcQz);
            container.set(dstQx, qy, dstQz, biome);
        }
    }

    @SuppressWarnings("unchecked")
    private static void copyBiomeCell(
            ChunkAccess srcChunk,
            int sy,
            int sxLocal,
            int szLocal,
            LevelChunkSection dstSec,
            int ty,
            int lx,
            int lz
    ) {
        int srcSecIdx = srcChunk.getSectionIndex(sy);
        if (srcSecIdx < 0 || srcSecIdx >= srcChunk.getSections().length) {
            return;
        }
        LevelChunkSection srcSec = srcChunk.getSection(srcSecIdx);
        Holder<Biome> biome = srcSec.getNoiseBiome(sxLocal >> 2, (sy & 15) >> 2, szLocal >> 2);
        if (dstSec.getBiomes() instanceof PalettedContainer<?> rawContainer) {
            PalettedContainer<Holder<Biome>> container = (PalettedContainer<Holder<Biome>>) rawContainer;
            container.set(lx >> 2, (ty & 15) >> 2, lz >> 2, biome);
        }
    }

    public static int[] findColumnVerticalSpan(ChunkAccess chunk, int localX, int localZ, int minY, int maxY) {
        if (chunk == null) {
            return null;
        }
        int worldTop = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, localX, localZ);
        if (worldTop <= minY) {
            return null;
        }

        int scanTop = Math.min(maxY, worldTop);
        int solidTopY = Integer.MIN_VALUE;
        int waterTopY = Integer.MIN_VALUE;
        LevelChunkSection[] sections = chunk.getSections();

        for (int y = scanTop; y >= minY; y--) {
            int secIdx = chunk.getSectionIndex(y);
            if (secIdx < 0 || secIdx >= sections.length) {
                continue;
            }
            LevelChunkSection sec = sections[secIdx];
            if (sec.hasOnlyAir()) {
                y = (chunk.getSectionYFromSectionIndex(secIdx) << 4);
                continue;
            }
            BlockState state = sec.getBlockState(localX, y & 15, localZ);
            if (state.isAir()) {
                continue;
            }
            if (!state.getFluidState().isEmpty()) {
                if (state.getFluidState().is(FluidTags.LAVA)) {
                    solidTopY = y;
                    break;
                }
                if (waterTopY == Integer.MIN_VALUE) {
                    waterTopY = y;
                }
                continue;
            }
            if (isShellHeightSkipBlock(state)) {
                continue;
            }
            if (state.isSolid()) {
                solidTopY = y;
                break;
            }
        }

        if (solidTopY == Integer.MIN_VALUE && waterTopY == Integer.MIN_VALUE) {
            return null;
        }

        int lowestNonAirY = Integer.MAX_VALUE;
        int maxSec = Math.min(sections.length - 1, chunk.getSectionIndex(scanTop));
        int minSec = Math.max(0, chunk.getSectionIndex(minY));
        for (int secIdx = minSec; secIdx <= maxSec; secIdx++) {
            LevelChunkSection sec = sections[secIdx];
            if (sec.hasOnlyAir()) {
                continue;
            }
            int secBaseY = chunk.getSectionYFromSectionIndex(secIdx) << 4;
            int lyStart = Math.max(0, minY - secBaseY);
            int lyEnd = Math.min(15, scanTop - secBaseY);
            for (int ly = lyStart; ly <= lyEnd; ly++) {
                if (!sec.getBlockState(localX, ly, localZ).isAir()) {
                    lowestNonAirY = secBaseY + ly;
                    break;
                }
            }
            if (lowestNonAirY != Integer.MAX_VALUE) {
                break;
            }
        }

        if (lowestNonAirY == Integer.MAX_VALUE) {
            return null;
        }
        if (solidTopY == Integer.MIN_VALUE) {
            solidTopY = lowestNonAirY - 1;
        }
        if (waterTopY == Integer.MIN_VALUE) {
            waterTopY = solidTopY;
        }
        return new int[]{lowestNonAirY, solidTopY, waterTopY};
    }

    private static boolean isShellHeightSkipBlock(BlockState state) {
        return state.getBlock() instanceof StainedGlassBlock
                || state.getBlock() instanceof LanternBlock
                || state.getBlock() instanceof EndRodBlock
                || state.is(BlockTags.LEAVES)
                || state.is(BlockTags.LOGS)
                || state.is(BlockTags.FLOWERS)
                || state.is(BlockTags.SAPLINGS)
                || state.is(BlockTags.REPLACEABLE)
                || state.is(BlockTags.CROPS)
                || state.is(BlockTags.WOOL_CARPETS)
                || state.is(Blocks.SNOW)
                || state.is(Blocks.VINE)
                || state.is(Blocks.GLOW_LICHEN)
                || state.is(Blocks.MOSS_CARPET)
                || state.is(Blocks.LILY_PAD)
                || state.is(Blocks.BIG_DRIPLEAF)
                || state.is(Blocks.BIG_DRIPLEAF_STEM)
                || state.is(Blocks.SMALL_DRIPLEAF)
                || state.is(Blocks.BAMBOO)
                || state.is(Blocks.SUGAR_CANE);
    }

    // Moving piston placeholders cannot render without their source ticker.
    private static BlockState settledPiston(ChunkAccess chunk, BlockPos pos) {
        if (chunk.getBlockEntity(pos) instanceof net.minecraft.world.level.block.piston.PistonMovingBlockEntity piston)
            return piston.getMovedState();
        return Blocks.AIR.defaultBlockState();
    }

    private static boolean isSafeDecorativeBlockEntity(BlockEntity be) {
        if (be == null || be instanceof Container) {
            return false;
        }
        return be instanceof net.minecraft.world.level.block.entity.SkullBlockEntity
                || be instanceof SignBlockEntity
                || be instanceof BannerBlockEntity
                || be instanceof CampfireBlockEntity;
    }
}
