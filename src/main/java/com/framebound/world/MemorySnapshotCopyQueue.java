package com.framebound.world;

import com.framebound.EdgeStyle;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

public final class MemorySnapshotCopyQueue {
    private static final long TICK_BUDGET_NANOS = 20_000_000L;
    private static final Deque<CopyTask> QUEUE = new ArrayDeque<>();
    private static final Deque<RestoreTask> RESTORE_QUEUE = new ArrayDeque<>();
    private static final Deque<ClusterCopyTask> CLUSTER_COPY_QUEUE = new ArrayDeque<>();
    private static final Deque<ClearChunksTask> CLEAR_QUEUE = new ArrayDeque<>();

    private MemorySnapshotCopyQueue() {
    }

    public static void enqueue(CopyTask task) {
        QUEUE.addLast(task);
    }

    public static void enqueueRestore(RestoreTask task) {
        RESTORE_QUEUE.addLast(task);
    }

    public static void enqueueClusterCopy(ClusterCopyTask task) {
        if (task != null && !task.jobs.isEmpty()) {
            CLUSTER_COPY_QUEUE.addLast(task);
        }
    }

    public static void enqueueClear(ClearChunksTask task) {
        if (task != null && !task.chunks.isEmpty()) {
            CLEAR_QUEUE.addLast(task);
        }
    }

    public static void cancelClusterTasks(int clusterIndex) {
        Iterator<ClusterCopyTask> it = CLUSTER_COPY_QUEUE.iterator();
        while (it.hasNext()) {
            if (it.next().clusterIndex == clusterIndex) {
                it.remove();
            }
        }
    }

    public static void flushSlot(MinecraftServer server, int slotIndex) {
        if (server == null) {
            return;
        }
        Iterator<CopyTask> it = QUEUE.iterator();
        while (it.hasNext()) {
            CopyTask task = it.next();
            if (task.slotIndex != slotIndex) {
                continue;
            }
            it.remove();
            ServerLevel srcLevel = server.getLevel(task.srcDimension);
            ServerLevel memoryLevel = server.getLevel(task.memoryDimension);
            if (srcLevel == null || memoryLevel == null) {
                continue;
            }
            HolderLookup.Provider registries = server.registryAccess();
            while (task.cursor < task.batches.size()) {
                MemorySnapshotBuilder.ChunkCopyBatch batch = task.batches.get(task.cursor++);
                MemorySnapshotBuilder.copyChunkBatch(
                        server,
                        srcLevel,
                        memoryLevel,
                        registries,
                        task.playerBlock,
                        task.centerX,
                        task.centerZ,
                        task.yOffset,
                        task.lookY,
                        task.tanVHalf,
                        task.edgeStyle,
                        task.palette,
                        task.biomeId,
                        batch,
                        task.observedBounds
                );
            }
            FrameboundSavedData savedData = FrameboundSavedData.get(server);
            savedData.getMemorySlot(task.slotIndex).ifPresent(slot -> {
                slot.minY = Math.min(slot.minY, task.observedBounds[0]);
                slot.maxY = Math.max(slot.maxY, task.observedBounds[1]);
                savedData.setDirty();
                MemorySnapshotBackup.saveSlotBackup(server, memoryLevel, slot);
            });
        }
    }

    public static boolean isSlotPending(int slotIndex) {
        for (CopyTask task : QUEUE) {
            if (task.slotIndex == slotIndex) {
                return true;
            }
        }
        for (RestoreTask task : RESTORE_QUEUE) {
            if (task.slotIndex == slotIndex) {
                return true;
            }
        }
        return false;
    }

    public static void clear() {
        QUEUE.clear();
        RESTORE_QUEUE.clear();
        CLUSTER_COPY_QUEUE.clear();
        CLEAR_QUEUE.clear();
    }

    public static void tick(MinecraftServer server) {
        if (QUEUE.isEmpty() && RESTORE_QUEUE.isEmpty() && CLUSTER_COPY_QUEUE.isEmpty() && CLEAR_QUEUE.isEmpty()) {
            return;
        }

        long deadline = System.nanoTime() + TICK_BUDGET_NANOS;
        HolderLookup.Provider registries = server.registryAccess();

        while (!QUEUE.isEmpty() && System.nanoTime() < deadline) {
            CopyTask task = QUEUE.peekFirst();
            ServerLevel srcLevel = server.getLevel(task.srcDimension);
            ServerLevel memoryLevel = server.getLevel(task.memoryDimension);
            if (srcLevel == null || memoryLevel == null) {
                QUEUE.pollFirst();
                continue;
            }

            while (task.cursor < task.batches.size() && System.nanoTime() < deadline) {
                MemorySnapshotBuilder.ChunkCopyBatch batch = task.batches.get(task.cursor++);
                MemorySnapshotBuilder.copyChunkBatch(
                        server,
                        srcLevel,
                        memoryLevel,
                        registries,
                        task.playerBlock,
                        task.centerX,
                        task.centerZ,
                        task.yOffset,
                        task.lookY,
                        task.tanVHalf,
                        task.edgeStyle,
                        task.palette,
                        task.biomeId,
                        batch,
                        task.observedBounds
                );
            }

            if (task.cursor >= task.batches.size()) {
                QUEUE.pollFirst();
                FrameboundSavedData savedData = FrameboundSavedData.get(server);
                savedData.getMemorySlot(task.slotIndex).ifPresent(slot -> {
                    slot.minY = Math.min(slot.minY, task.observedBounds[0]);
                    slot.maxY = Math.max(slot.maxY, task.observedBounds[1]);
                    savedData.setDirty();
                    MemorySnapshotBackup.saveSlotBackup(server, memoryLevel, slot);
                    GalleryClusterManager.onCanonicalSlotCopyFinished(server, slot.slotIndex);
                });

                ServerPlayer owner = server.getPlayerList().getPlayer(task.ownerId);
                if (owner != null) {
                    owner.displayClientMessage(
                            Component.translatable("message.framebound.memory_developed", task.title)
                                    .withStyle(ChatFormatting.GOLD),
                            true
                    );
                }
            }
        }

        HolderLookup.RegistryLookup<Block> blockLookup = registries.lookupOrThrow(Registries.BLOCK);
        while (!RESTORE_QUEUE.isEmpty() && System.nanoTime() < deadline) {
            RestoreTask task = RESTORE_QUEUE.peekFirst();
            ServerLevel memoryLevel = server.getLevel(task.memoryDimension);
            if (memoryLevel == null) {
                RESTORE_QUEUE.pollFirst();
                continue;
            }

            while (task.cursor < task.chunks.size() && System.nanoTime() < deadline) {
                MemorySnapshotBackup.RestoredChunkData chunkData = task.chunks.get(task.cursor++);
                MemorySnapshotBackup.restoreChunk(server, memoryLevel, registries, blockLookup, chunkData);
            }

            if (task.cursor >= task.chunks.size()) {
                RESTORE_QUEUE.pollFirst();
                if (task.requesterId != null) {
                    ServerPlayer owner = server.getPlayerList().getPlayer(task.requesterId);
                    if (owner != null) {
                        owner.displayClientMessage(
                                Component.translatable("message.framebound.memory_reset_done", task.title)
                                        .withStyle(ChatFormatting.GOLD),
                                true
                        );
                    }
                }
            }
        }

        ServerLevel memoryLevel = server.getLevel(com.framebound.FrameboundMod.MEMORY_WORLD_KEY);
        if (memoryLevel != null) {
            FrameboundSavedData savedData = FrameboundSavedData.get(server);
            while (!CLUSTER_COPY_QUEUE.isEmpty() && System.nanoTime() < deadline) {
                ClusterCopyTask task = CLUSTER_COPY_QUEUE.peekFirst();
                while (task.cursor < task.jobs.size() && System.nanoTime() < deadline) {
                    IslandChunkJob job = task.jobs.get(task.cursor++);
                    savedData.getMemorySlot(job.canonicalSlotIndex()).ifPresent(srcSlot ->
                            GalleryClusterManager.copyIslandChunk(
                                    server, memoryLevel, registries, srcSlot,
                                    job.island(), job.dstChunkX(), job.dstChunkZ()
                            )
                    );
                }
                if (task.cursor >= task.jobs.size()) {
                    CLUSTER_COPY_QUEUE.pollFirst();
                    if (task.ownerId != null) {
                        ServerPlayer owner = server.getPlayerList().getPlayer(task.ownerId);
                        if (owner != null) {
                            owner.displayClientMessage(
                                    Component.translatable("message.framebound.gallery_cluster_ready")
                                            .withStyle(ChatFormatting.GOLD),
                                    true
                            );
                        }
                    }
                }
            }

            int cleared = 0;
            while (!CLEAR_QUEUE.isEmpty() && cleared < 4 && System.nanoTime() < deadline) {
                if (GalleryClusterManager.LIGHT_IN_FLIGHT.get() >= ClusterChunkStreamer.MAX_LIGHT_IN_FLIGHT) {
                    break;
                }
                ClearChunksTask task = CLEAR_QUEUE.peekFirst();
                while (task.cursor < task.chunks.size() && cleared < 4 && System.nanoTime() < deadline) {
                    if (GalleryClusterManager.LIGHT_IN_FLIGHT.get() >= ClusterChunkStreamer.MAX_LIGHT_IN_FLIGHT) {
                        break;
                    }
                    ChunkPos cp = task.chunks.get(task.cursor++);
                    GalleryClusterManager.clearChunk(server, memoryLevel, cp.x, cp.z);
                    cleared++;
                }
                if (task.cursor >= task.chunks.size()) {
                    CLEAR_QUEUE.pollFirst();
                }
            }
        }
    }

    public static final class CopyTask {
        public final UUID ownerId;
        public final ResourceKey<Level> srcDimension;
        public final ResourceKey<Level> memoryDimension;
        public final int slotIndex;
        public final String title;
        public final BlockPos playerBlock;
        public final int centerX;
        public final int centerZ;
        public final int yOffset;
        public final double lookY;
        public final double tanVHalf;
        public final EdgeStyle edgeStyle;
        public final MemoryEdgeDecorator.EdgePalette palette;
        public final String biomeId;
        public final List<MemorySnapshotBuilder.ChunkCopyBatch> batches;
        public final int[] observedBounds = new int[]{Integer.MAX_VALUE, Integer.MIN_VALUE};
        public int cursor = 0;

        public CopyTask(
                UUID ownerId,
                ResourceKey<Level> srcDimension,
                ResourceKey<Level> memoryDimension,
                int slotIndex,
                String title,
                BlockPos playerBlock,
                int centerX,
                int centerZ,
                int yOffset,
                double lookY,
                double tanVHalf,
                EdgeStyle edgeStyle,
                MemoryEdgeDecorator.EdgePalette palette,
                List<MemorySnapshotBuilder.ChunkCopyBatch> batches
        ) {
            this(ownerId, srcDimension, memoryDimension, slotIndex, title, playerBlock,
                    centerX, centerZ, yOffset, lookY, tanVHalf, edgeStyle, palette, "", batches);
        }

        public CopyTask(
                UUID ownerId,
                ResourceKey<Level> srcDimension,
                ResourceKey<Level> memoryDimension,
                int slotIndex,
                String title,
                BlockPos playerBlock,
                int centerX,
                int centerZ,
                int yOffset,
                double lookY,
                double tanVHalf,
                EdgeStyle edgeStyle,
                MemoryEdgeDecorator.EdgePalette palette,
                String biomeId,
                List<MemorySnapshotBuilder.ChunkCopyBatch> batches
        ) {
            this.ownerId = ownerId;
            this.srcDimension = srcDimension;
            this.memoryDimension = memoryDimension;
            this.slotIndex = slotIndex;
            this.title = title;
            this.playerBlock = playerBlock;
            this.centerX = centerX;
            this.centerZ = centerZ;
            this.yOffset = yOffset;
            this.lookY = lookY;
            this.tanVHalf = tanVHalf;
            this.edgeStyle = edgeStyle != null ? edgeStyle : EdgeStyle.CLOUD_LANTERN;
            this.palette = palette;
            this.biomeId = biomeId != null ? biomeId : "";
            this.batches = batches;
        }
    }

    public static final class RestoreTask {
        public final UUID requesterId;
        public final ResourceKey<Level> memoryDimension;
        public final int slotIndex;
        public final String title;
        public final List<MemorySnapshotBackup.RestoredChunkData> chunks;
        public int cursor = 0;

        public RestoreTask(
                UUID requesterId,
                ResourceKey<Level> memoryDimension,
                int slotIndex,
                String title,
                List<MemorySnapshotBackup.RestoredChunkData> chunks
        ) {
            this.requesterId = requesterId;
            this.memoryDimension = memoryDimension;
            this.slotIndex = slotIndex;
            this.title = title;
            this.chunks = chunks;
        }
    }

    public record IslandChunkJob(
            int canonicalSlotIndex,
            FrameboundSavedData.GalleryIslandNode island,
            int dstChunkX,
            int dstChunkZ,
            int distSq
    ) {
    }

    public static final class ClusterCopyTask {
        public final UUID ownerId;
        public final int clusterIndex;
        public final List<IslandChunkJob> jobs;
        public int cursor = 0;

        public ClusterCopyTask(UUID ownerId, int clusterIndex, List<IslandChunkJob> jobs) {
            this.ownerId = ownerId;
            this.clusterIndex = clusterIndex;
            this.jobs = jobs;
        }
    }

    public static final class ClearChunksTask {
        public final int clusterIndex;
        public final List<ChunkPos> chunks;
        public int cursor = 0;

        public ClearChunksTask(int clusterIndex, List<ChunkPos> chunks) {
            this.clusterIndex = clusterIndex;
            this.chunks = chunks;
        }
    }
}
