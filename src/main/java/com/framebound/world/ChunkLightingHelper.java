package com.framebound.world;

import com.framebound.FrameboundMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundLightUpdatePacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ThreadedLevelLightEngine;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.lighting.LayerLightEventListener;
import net.minecraft.world.level.lighting.LevelLightEngine;

import java.util.ArrayDeque;
import java.util.BitSet;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * Coordinates two-stage vanilla chunk lighting (initializeLight -> lightChunk)
 * with pre-allocated section DataLayers, region ticket retention, neighbor chunk
 * light packet resync, and live dark-chunk self-healing in memory_world.
 */
public final class ChunkLightingHelper {
    public static final int REPAIR_CHUNKS_PER_TICK = 4;
    private static final long RELIGHT_COOLDOWN_TICKS = 100L;
    private static final TicketType<ChunkPos> RELIGHT_TICKET =
            TicketType.create("framebound_relight", Comparator.comparingLong(ChunkPos::toLong), 60);

    private static final ArrayDeque<Long> PENDING_REPAIR_CHUNKS = new ArrayDeque<>();
    private static final Set<Long> PENDING_REPAIR_SET = new HashSet<>();
    private static final Map<Long, Long> RECENTLY_RELIT_TICK = new HashMap<>();
    private static int scanCursor = 0;

    private ChunkLightingHelper() {
    }

    public static void clearRuntimeCache() {
        PENDING_REPAIR_CHUNKS.clear();
        PENDING_REPAIR_SET.clear();
        RECENTLY_RELIT_TICK.clear();
        scanCursor = 0;
    }

    public static int pendingRepairCount() {
        return PENDING_REPAIR_CHUNKS.size();
    }

    public static void queueRegionRepair(int minCx, int maxCx, int minCz, int maxCz) {
        for (int cx = minCx; cx <= maxCx; cx++) {
            for (int cz = minCz; cz <= maxCz; cz++) {
                long key = ChunkPos.asLong(cx, cz);
                if (PENDING_REPAIR_SET.add(key)) {
                    PENDING_REPAIR_CHUNKS.addLast(key);
                }
            }
        }
    }

    public static void tick(MinecraftServer server) {
        if (server == null) {
            return;
        }
        ServerLevel memoryLevel = server.getLevel(FrameboundMod.MEMORY_WORLD_KEY);
        if (memoryLevel == null) {
            return;
        }

        int processed = 0;
        while (processed < REPAIR_CHUNKS_PER_TICK
                && !PENDING_REPAIR_CHUNKS.isEmpty()
                && GalleryClusterManager.LIGHT_IN_FLIGHT.get() < ClusterChunkStreamer.MAX_LIGHT_IN_FLIGHT) {
            long key = PENDING_REPAIR_CHUNKS.pollFirst();
            PENDING_REPAIR_SET.remove(key);
            LevelChunk chunk = memoryLevel.getChunk(ChunkPos.getX(key), ChunkPos.getZ(key));
            if (hasNonEmptySections(chunk)) {
                relightChunk(server, memoryLevel, chunk, true, false);
                processed++;
            }
        }

        long nowTick = server.getTickCount();
        if (nowTick % 5L == 0L
                && GalleryClusterManager.LIGHT_IN_FLIGHT.get() < ClusterChunkStreamer.MAX_LIGHT_IN_FLIGHT
                && !memoryLevel.players().isEmpty()) {
            scanAndHealNearbyDarkChunks(server, memoryLevel, nowTick);
        }
    }

    private static void scanAndHealNearbyDarkChunks(
            MinecraftServer server,
            ServerLevel memoryLevel,
            long nowTick
    ) {
        int radius = Math.max(2, Math.min(8, server.getPlayerList().getViewDistance()));
        int diameter = radius * 2 + 1;
        int totalCells = diameter * diameter;
        LevelLightEngine lightEngine = memoryLevel.getChunkSource().getLightEngine();
        int minBuild = memoryLevel.getMinBuildHeight();
        int maxBuild = memoryLevel.getMaxBuildHeight();

        int scansDone = 0;
        for (ServerPlayer player : memoryLevel.players()) {
            ChunkPos pc = player.chunkPosition();
            for (int attempt = 0; attempt < 4 && scansDone < 2; attempt++) {
                int idx = Math.floorMod(scanCursor++, totalCells);
                int dx = (idx % diameter) - radius;
                int dz = (idx / diameter) - radius;
                int cx = pc.x + dx;
                int cz = pc.z + dz;
                long key = ChunkPos.asLong(cx, cz);
                if (PENDING_REPAIR_SET.contains(key)) {
                    continue;
                }
                Long lastRelit = RECENTLY_RELIT_TICK.get(key);
                if (lastRelit != null && nowTick - lastRelit < RELIGHT_COOLDOWN_TICKS) {
                    continue;
                }
                LevelChunk chunk = memoryLevel.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null || !hasNonEmptySections(chunk)) {
                    continue;
                }
                if (hasDarkOpenSkySample(chunk, lightEngine, minBuild, maxBuild)) {
                    relightChunk(server, memoryLevel, chunk, true, false);
                    scansDone++;
                    if (GalleryClusterManager.LIGHT_IN_FLIGHT.get() >= ClusterChunkStreamer.MAX_LIGHT_IN_FLIGHT) {
                        return;
                    }
                }
            }
        }
    }

    private static boolean hasNonEmptySections(ChunkAccess chunk) {
        LevelChunkSection[] sections = chunk.getSections();
        boolean[] emptyFlags = new boolean[sections.length];
        for (int i = 0; i < sections.length; i++) {
            emptyFlags[i] = sections[i].hasOnlyAir();
        }
        return computeHighestNonEmptySectionIndex(emptyFlags) >= 0;
    }

    public static boolean hasDarkOpenSkySample(
            ChunkAccess chunk,
            LevelLightEngine lightEngine,
            int minBuildY,
            int maxBuildY
    ) {
        if (chunk == null || lightEngine == null) {
            return false;
        }
        LayerLightEventListener sky = lightEngine.getLayerListener(LightLayer.SKY);
        ChunkPos pos = chunk.getPos();
        int baseX = pos.x << 4;
        int baseZ = pos.z << 4;
        int[][] samples = {{3, 3}, {3, 12}, {12, 3}, {12, 12}};
        BlockPos.MutableBlockPos checkPos = new BlockPos.MutableBlockPos();
        for (int[] s : samples) {
            int lx = s[0];
            int lz = s[1];
            // ChunkAccess.getHeight returns the Y of the highest non-air block (firstAvailable - 1)
            int topBlockY = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, lx, lz);
            if (topBlockY >= minBuildY && topBlockY + 1 < maxBuildY) {
                int topBlockSecY = SectionPos.blockToSectionCoord(topBlockY);
                int topBlockSecIdx = chunk.getSectionIndexFromSectionY(topBlockSecY);
                if (topBlockSecIdx >= 0 && topBlockSecIdx < chunk.getSections().length
                        && !chunk.getSection(topBlockSecIdx).hasOnlyAir()
                        && sky.getDataLayerData(SectionPos.of(pos, topBlockSecY)) == null) {
                    return true;
                }
                checkPos.set(baseX + lx, topBlockY + 1, baseZ + lz);
                if (sky.getLightValue(checkPos) < 15) {
                    return true;
                }
                checkPos.set(baseX + lx, topBlockY, baseZ + lz);
                BlockState topState = chunk.getBlockState(checkPos);
                if (!topState.isAir() && topState.getLightBlock(chunk, checkPos) < 15
                        && sky.getLightValue(checkPos) <= 0) {
                    return true;
                }
            }
        }
        return false;
    }

    public static List<ChunkPos> cardinalNeighbors(ChunkPos center) {
        return List.of(
                new ChunkPos(center.x, center.z - 1),
                new ChunkPos(center.x, center.z + 1),
                new ChunkPos(center.x - 1, center.z),
                new ChunkPos(center.x + 1, center.z)
        );
    }

    public static int computeHighestNonEmptySectionIndex(boolean[] hasOnlyAirFlags) {
        if (hasOnlyAirFlags == null) {
            return -1;
        }
        for (int i = hasOnlyAirFlags.length - 1; i >= 0; i--) {
            if (!hasOnlyAirFlags[i]) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Returns the inclusive [minSectionY, maxSectionY] range covering all non-empty
     * sections plus a 1-section padding above and below, or {@code null} if all sections are empty.
     */
    public static int[] computeDirtySectionRange(boolean[] hasOnlyAirFlags, int minSectionY) {
        if (hasOnlyAirFlags == null || hasOnlyAirFlags.length == 0) {
            return null;
        }
        int lowestNonEmpty = -1;
        int highestNonEmpty = -1;
        for (int i = 0; i < hasOnlyAirFlags.length; i++) {
            if (!hasOnlyAirFlags[i]) {
                if (lowestNonEmpty < 0) {
                    lowestNonEmpty = i;
                }
                highestNonEmpty = i;
            }
        }
        if (lowestNonEmpty < 0) {
            return null;
        }
        int maxSectionYInclusive = minSectionY + hasOnlyAirFlags.length - 1;
        int rangeMin = Math.max(minSectionY, minSectionY + lowestNonEmpty - 1);
        int rangeMax = Math.min(maxSectionYInclusive, minSectionY + highestNonEmpty + 1);
        return new int[]{rangeMin, rangeMax};
    }

    /**
     * Returns the inclusive [minSectionY, maxSectionY] range covering all sections
     * touched by any of the supplied light packet BitSets within [minSec, maxSec),
     * or {@code null} if no section was touched.
     */
    public static int[] computeMaskDirtySectionRange(
            BitSet skyMask,
            BitSet emptySkyMask,
            BitSet blockMask,
            BitSet emptyBlockMask,
            int minLightSec,
            int minSec,
            int maxSec
    ) {
        int minHit = Integer.MAX_VALUE;
        int maxHit = Integer.MIN_VALUE;
        for (int secY = minSec; secY < maxSec; secY++) {
            int idx = secY - minLightSec;
            if (idx < 0) {
                continue;
            }
            boolean touched = (skyMask != null && skyMask.get(idx))
                    || (emptySkyMask != null && emptySkyMask.get(idx))
                    || (blockMask != null && blockMask.get(idx))
                    || (emptyBlockMask != null && emptyBlockMask.get(idx));
            if (touched) {
                minHit = Math.min(minHit, secY);
                maxHit = Math.max(maxHit, secY);
            }
        }
        if (minHit > maxHit) {
            return null;
        }
        return new int[]{minHit, maxHit};
    }

    public static void relightChunk(
            MinecraftServer server,
            ServerLevel memoryLevel,
            LevelChunk dstChunk,
            boolean trackInFlight,
            boolean sendImmediateBlocks
    ) {
        if (server == null || memoryLevel == null || dstChunk == null) {
            return;
        }
        Heightmap.primeHeightmaps(dstChunk, EnumSet.of(
                Heightmap.Types.WORLD_SURFACE,
                Heightmap.Types.MOTION_BLOCKING,
                Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                Heightmap.Types.OCEAN_FLOOR
        ));
        dstChunk.initializeLightSources();
        dstChunk.setLightCorrect(false);
        dstChunk.setUnsaved(true);

        ThreadedLevelLightEngine lightEngine = memoryLevel.getChunkSource().getLightEngine();
        ChunkPos pos = dstChunk.getPos();
        RECENTLY_RELIT_TICK.put(pos.toLong(), (long) server.getTickCount());

        // Hold chunk + 3x3 neighbors at FULL level through Stage 1 + Stage 2 + client packet sync
        memoryLevel.getChunkSource().addRegionTicket(RELIGHT_TICKET, pos, 2, pos);

        if (sendImmediateBlocks) {
            List<ServerPlayer> immediateWatchers = memoryLevel.getChunkSource().chunkMap.getPlayers(pos, false);
            if (!immediateWatchers.isEmpty()) {
                ClientboundLevelChunkWithLightPacket initialPacket =
                        new ClientboundLevelChunkWithLightPacket(dstChunk, lightEngine, null, null);
                for (ServerPlayer watcher : immediateWatchers) {
                    watcher.connection.send(initialPacket);
                }
            }
        }

        lightEngine.setLightEnabled(pos, false);
        LevelChunkSection[] sections = dstChunk.getSections();
        boolean[] emptyFlags = new boolean[sections.length];
        for (int secIdx = 0; secIdx < sections.length; secIdx++) {
            boolean empty = sections[secIdx].hasOnlyAir();
            emptyFlags[secIdx] = empty;
            SectionPos sp = SectionPos.of(pos, dstChunk.getSectionYFromSectionIndex(secIdx));
            if (empty) {
                lightEngine.updateSectionStatus(sp, true);
            } else {
                lightEngine.updateSectionStatus(sp, false);
                lightEngine.queueSectionData(LightLayer.SKY, sp, new DataLayer());
                lightEngine.queueSectionData(LightLayer.BLOCK, sp, new DataLayer());
            }
        }
        int highestNonEmptySecIdx = computeHighestNonEmptySectionIndex(emptyFlags);
        if (highestNonEmptySecIdx >= 0 && highestNonEmptySecIdx + 1 < sections.length) {
            SectionPos shellAbove = SectionPos.of(pos, dstChunk.getSectionYFromSectionIndex(highestNonEmptySecIdx + 1));
            lightEngine.queueSectionData(LightLayer.SKY, shellAbove, new DataLayer());
            lightEngine.queueSectionData(LightLayer.BLOCK, shellAbove, new DataLayer());
        }

        if (trackInFlight) {
            GalleryClusterManager.LIGHT_IN_FLIGHT.incrementAndGet();
        }
        CompletableFuture<ChunkAccess> stage1 = lightEngine.initializeLight(dstChunk, false);
        lightEngine.tryScheduleUpdate();
        stage1.thenComposeAsync(ignored -> {
                    CompletableFuture<ChunkAccess> stage2 = lightEngine.lightChunk(dstChunk, false);
                    lightEngine.tryScheduleUpdate();
                    return stage2;
                }, server)
                .whenComplete((c, err) -> {
                    if (trackInFlight) {
                        GalleryClusterManager.LIGHT_IN_FLIGHT.updateAndGet(v -> Math.max(0, v - 1));
                    }
                    if (err != null) {
                        FrameboundMod.LOGGER.warn("Chunk relight failed for {}", pos, err);
                    }
                })
                .thenRunAsync(() -> syncChunkAndNeighborLighting(memoryLevel, dstChunk, lightEngine), server);
    }

    private static void syncChunkAndNeighborLighting(
            ServerLevel memoryLevel,
            LevelChunk dstChunk,
            ThreadedLevelLightEngine lightEngine
    ) {
        ChunkPos pos = dstChunk.getPos();
        List<ServerPlayer> watchers = memoryLevel.getChunkSource().chunkMap.getPlayers(pos, false);
        if (!watchers.isEmpty()) {
            ClientboundLevelChunkWithLightPacket packet =
                    new ClientboundLevelChunkWithLightPacket(dstChunk, lightEngine, null, null);
            for (ServerPlayer watcher : watchers) {
                watcher.connection.send(packet);
            }
        }
        for (ChunkPos nbPos : cardinalNeighbors(pos)) {
            List<ServerPlayer> nbWatchers = memoryLevel.getChunkSource().chunkMap.getPlayers(nbPos, false);
            if (!nbWatchers.isEmpty()) {
                ClientboundLightUpdatePacket nbPacket =
                        new ClientboundLightUpdatePacket(nbPos, lightEngine, null, null);
                for (ServerPlayer watcher : nbWatchers) {
                    watcher.connection.send(nbPacket);
                }
            }
        }
    }
}
