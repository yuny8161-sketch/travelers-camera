package com.framebound.world;

import com.framebound.FrameboundMod;
import net.minecraft.core.HolderLookup;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Streams pending gallery cluster chunks near players in memory_world, bounded by per-tick
 * chunk count, nanosecond budget, and async lighting backpressure.
 */
public final class ClusterChunkStreamer {
    public static final int MAX_CHUNKS_PER_TICK = 4;
    public static final long TICK_BUDGET_NANOS = 8_000_000L;
    public static final int MAX_LIGHT_IN_FLIGHT = 16;
    public static final int MIN_RADIUS = 4;
    public static final int MAX_RADIUS = 12;

    private ClusterChunkStreamer() {
    }

    public static int streamRadius(int viewDistance) {
        return Math.max(MIN_RADIUS, Math.min(MAX_RADIUS, viewDistance + 1));
    }

    public static List<Long> selectNearest(Set<Long> pending, List<int[]> playerChunks, int radius, int max) {
        if (pending == null || pending.isEmpty() || playerChunks == null || playerChunks.isEmpty()
                || radius < 0 || max <= 0) {
            return List.of();
        }
        Map<Long, Integer> bestDistSq = new HashMap<>();
        for (int[] pc : playerChunks) {
            if (pc == null || pc.length < 2) {
                continue;
            }
            int px = pc[0];
            int pz = pc[1];
            for (int dx = -radius; dx <= radius; dx++) {
                int cx = px + dx;
                for (int dz = -radius; dz <= radius; dz++) {
                    int cz = pz + dz;
                    long key = ChunkPos.pack(cx, cz);
                    if (!pending.contains(key)) {
                        continue;
                    }
                    int distSq = dx * dx + dz * dz;
                    bestDistSq.merge(key, distSq, Math::min);
                }
            }
        }
        if (bestDistSq.isEmpty()) {
            return List.of();
        }
        List<Map.Entry<Long, Integer>> sorted = new ArrayList<>(bestDistSq.entrySet());
        sorted.sort(Comparator.comparingInt((Map.Entry<Long, Integer> e) -> e.getValue())
                .thenComparingLong(Map.Entry::getKey));
        int limit = Math.min(max, sorted.size());
        List<Long> result = new ArrayList<>(limit);
        for (int i = 0; i < limit; i++) {
            result.add(sorted.get(i).getKey());
        }
        return result;
    }

    public static void tick(MinecraftServer server) {
        if (server == null) {
            return;
        }
        ServerLevel memoryLevel = server.getLevel(FrameboundMod.MEMORY_WORLD_KEY);
        if (memoryLevel == null || memoryLevel.players().isEmpty()) {
            return;
        }
        if (GalleryClusterManager.LIGHT_IN_FLIGHT.get() >= MAX_LIGHT_IN_FLIGHT) {
            return;
        }

        FrameboundSavedData savedData = FrameboundSavedData.get(server);
        Map<Integer, List<int[]>> playersByCluster = new HashMap<>();
        for (ServerPlayer player : memoryLevel.players()) {
            Optional<FrameboundSavedData.ActiveClusterState> acOpt = savedData.getActiveCluster(player.getUUID());
            if (acOpt.isEmpty()) {
                continue;
            }
            int clusterIdx = acOpt.get().clusterIndex();
            ChunkPos cp = player.chunkPosition();
            playersByCluster.computeIfAbsent(clusterIdx, k -> new ArrayList<>())
                    .add(new int[]{cp.x(), cp.z()});
        }
        if (playersByCluster.isEmpty()) {
            return;
        }

        int radius = streamRadius(server.getPlayerList().getViewDistance());
        HolderLookup.Provider registries = server.registryAccess();
        long deadline = System.nanoTime() + TICK_BUDGET_NANOS;
        int done = 0;

        for (Map.Entry<Integer, List<int[]>> entry : playersByCluster.entrySet()) {
            if (done >= MAX_CHUNKS_PER_TICK || System.nanoTime() >= deadline
                    || GalleryClusterManager.LIGHT_IN_FLIGHT.get() >= MAX_LIGHT_IN_FLIGHT) {
                break;
            }
            Optional<FrameboundSavedData.GalleryClusterRecord> clOpt = savedData.getCluster(entry.getKey());
            if (clOpt.isEmpty()) {
                continue;
            }
            FrameboundSavedData.GalleryClusterRecord cluster = clOpt.get();
            if (cluster.pendingChunks.isEmpty()) {
                continue;
            }

            List<Long> batch = selectNearest(
                    cluster.pendingChunks.keySet(), entry.getValue(), radius, MAX_CHUNKS_PER_TICK - done);
            if (batch.isEmpty()) {
                continue;
            }

            boolean modified = false;
            for (long key : batch) {
                if (done >= MAX_CHUNKS_PER_TICK || System.nanoTime() >= deadline
                        || GalleryClusterManager.LIGHT_IN_FLIGHT.get() >= MAX_LIGHT_IN_FLIGHT) {
                    break;
                }
                Integer islandIdx = cluster.pendingChunks.get(key);
                if (islandIdx == null) {
                    continue;
                }
                if (islandIdx < 0 || islandIdx >= cluster.islands.size()) {
                    cluster.pendingChunks.remove(key);
                    modified = true;
                    continue;
                }
                FrameboundSavedData.GalleryIslandNode island = cluster.islands.get(islandIdx);
                Optional<FrameboundSavedData.MemorySlotData> slotOpt =
                        savedData.getMemorySlot(island.canonicalSlotIndex);
                if (slotOpt.isEmpty()) {
                    continue;
                }
                GalleryClusterManager.copyIslandChunk(
                        server,
                        memoryLevel,
                        registries,
                        slotOpt.get(),
                        island,
                        ChunkPos.getX(key),
                        ChunkPos.getZ(key),
                        cluster.bridges
                );
                cluster.pendingChunks.remove(key);
                cluster.copiedChunks.add(key);
                modified = true;
                done++;
            }
            if (modified) {
                savedData.setDirty();
            }
        }
    }
}
