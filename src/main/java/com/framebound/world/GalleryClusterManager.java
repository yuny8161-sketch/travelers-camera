package com.framebound.world;

import com.framebound.FrameboundMod;
import com.framebound.PhotoKind;
import com.framebound.PhotoMetadata;
import com.framebound.entity.PhotoFrameEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ThreadedLevelLightEngine;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.Container;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EndRodBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StainedGlassBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.entity.BannerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.CampfireBlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntPredicate;

/**
 * Materializes adjacent wall paintings as a real 2D connected floating archipelago
 * in memory_world's gallery lane (West-East for left/right and North-South for up/down),
 * including staggered branch bridges, dogleg bridges for multiple small frames, and
 * glowing oak wall signposts at branching gateways.
 */
public final class GalleryClusterManager {
    public static final int CURRENT_LAYOUT_VERSION = 11;
    public static final AtomicInteger LIGHT_IN_FLIGHT = new AtomicInteger();
    private static final int CHASM_BLOCKS = 20;
    private static final int ISLAND_CLEARANCE = CHASM_BLOCKS + 16;

    private GalleryClusterManager() {
    }

    private record SurfaceHit(int y, boolean drySolid) {
    }

    private record LandingAnchor(int primary, int y, boolean drySolid, int inwardSteps) {
    }

    private record PlannedBridge(
            int fromIdx,
            int toIdx,
            boolean alongZ,
            boolean dogleg,
            int startCross,
            int endCross,
            double contactRatioFrom,
            double contactRatioTo
    ) {
    }

    public static final class IslandExtents {
        public final int maxRange;
        public final int negX;
        public final int posX;
        public final int negZ;
        public final int posZ;
        public final Map<Integer, int[]> zSpanMap;

        public IslandExtents(int maxRange, int negX, int posX, int negZ, int posZ, Map<Integer, int[]> zSpanMap) {
            this.maxRange = maxRange;
            this.negX = negX;
            this.posX = posX;
            this.negZ = negZ;
            this.posZ = posZ;
            this.zSpanMap = zSpanMap;
        }

        public int minXAt(int rz) {
            int[] span = zSpanMap.get(rz);
            return span != null ? span[0] : 0;
        }

        public int maxXAt(int rz) {
            int[] span = zSpanMap.get(rz);
            return span != null ? span[1] : 0;
        }
    }

    public static Rotation rotationToAlignNorth(float yaw) {
        float norm = ((yaw % 360.0f) + 360.0f) % 360.0f;
        if (norm >= 135.0f && norm < 225.0f) {
            return Rotation.NONE;
        }
        if (norm >= 225.0f && norm < 315.0f) {
            return Rotation.COUNTERCLOCKWISE_90;
        }
        if (norm >= 45.0f && norm < 135.0f) {
            return Rotation.CLOCKWISE_90;
        }
        return Rotation.CLOCKWISE_180;
    }

    public static Rotation inverseRotation(Rotation rot) {
        return switch (rot) {
            case CLOCKWISE_90 -> Rotation.COUNTERCLOCKWISE_90;
            case COUNTERCLOCKWISE_90 -> Rotation.CLOCKWISE_90;
            default -> rot;
        };
    }

    public static float alignedYaw(float yaw, Rotation rot) {
        return switch (rot) {
            case NONE -> Mth.wrapDegrees(yaw);
            case CLOCKWISE_90 -> Mth.wrapDegrees(yaw + 90.0f);
            case CLOCKWISE_180 -> Mth.wrapDegrees(yaw + 180.0f);
            case COUNTERCLOCKWISE_90 -> Mth.wrapDegrees(yaw - 90.0f);
        };
    }

    public static int[] rotateOffset(int dx, int dz, Rotation rot) {
        return switch (rot) {
            case NONE -> new int[]{dx, dz};
            case CLOCKWISE_90 -> new int[]{-dz, dx};
            case CLOCKWISE_180 -> new int[]{-dx, -dz};
            case COUNTERCLOCKWISE_90 -> new int[]{dz, -dx};
        };
    }

    public static double[] rotateOffset(double dx, double dz, Rotation rot) {
        return switch (rot) {
            case NONE -> new double[]{dx, dz};
            case CLOCKWISE_90 -> new double[]{-dz, dx};
            case CLOCKWISE_180 -> new double[]{-dx, -dz};
            case COUNTERCLOCKWISE_90 -> new double[]{dz, -dx};
        };
    }

    public static double[] unrotateOffset(double rx, double rz, Rotation rot) {
        return switch (rot) {
            case NONE -> new double[]{rx, rz};
            case CLOCKWISE_90 -> new double[]{rz, -rx};
            case CLOCKWISE_180 -> new double[]{-rx, -rz};
            case COUNTERCLOCKWISE_90 -> new double[]{-rz, rx};
        };
    }

    public static int[] unrotateOffset(int rx, int rz, Rotation rot) {
        return switch (rot) {
            case NONE -> new int[]{rx, rz};
            case CLOCKWISE_90 -> new int[]{rz, -rx};
            case CLOCKWISE_180 -> new int[]{-rx, -rz};
            case COUNTERCLOCKWISE_90 -> new int[]{-rz, rx};
        };
    }

    public static IslandExtents computeIslandExtents(
            FrameboundSavedData.MemorySlotData slot,
            Rotation rot,
            float alignedYaw
    ) {
        int rimPad = slot.edgeStyle.hasPhysicalRim() ? MemorySnapshotBuilder.RIM_WIDTH + 1 : 2;
        int outerMax = Math.max(slot.maxRange, slot.coreRadius) + rimPad + 6;
        int outerMaxSq = outerMax * outerMax;

        int minRx = 0;
        int maxRx = 0;
        int minRz = 0;
        int maxRz = 0;
        Map<Integer, int[]> zSpanMap = new HashMap<>();

        for (int dx = -outerMax; dx <= outerMax; dx++) {
            for (int dz = -outerMax; dz <= outerMax; dz++) {
                if (dx * dx + dz * dz > outerMaxSq) {
                    continue;
                }
                double signed = MemorySnapshotBuilder.signedDistanceInside(
                        dx, dz, slot.yaw, slot.pitch,
                        slot.maxRange, slot.coreRadius, slot.horizontalAngle
                );
                if (signed >= -rimPad) {
                    int[] r = rotateOffset(dx, dz, rot);
                    int rx = r[0];
                    int rz = r[1];
                    minRx = Math.min(minRx, rx);
                    maxRx = Math.max(maxRx, rx);
                    minRz = Math.min(minRz, rz);
                    maxRz = Math.max(maxRz, rz);
                    int[] span = zSpanMap.computeIfAbsent(rz, k -> new int[]{rx, rx});
                    if (rx < span[0]) {
                        span[0] = rx;
                    }
                    if (rx > span[1]) {
                        span[1] = rx;
                    }
                }
            }
        }
        return new IslandExtents(slot.maxRange, minRx, maxRx, minRz, maxRz, zSpanMap);
    }

    public static int computeMinSeparationChunks(IslandExtents left, IslandExtents right) {
        int maxSum = Integer.MIN_VALUE;
        for (Map.Entry<Integer, int[]> entry : left.zSpanMap.entrySet()) {
            int rz = entry.getKey();
            int leftMax = entry.getValue()[1];
            int[] rightSpan = right.zSpanMap.get(rz);
            if (rightSpan != null) {
                maxSum = Math.max(maxSum, leftMax - rightSpan[0]);
            }
        }
        if (maxSum == Integer.MIN_VALUE) {
            maxSum = left.posX - right.negX;
        }
        int neededBlocks = Math.max(64, maxSum + CHASM_BLOCKS + 16);
        return (neededBlocks + 15) / 16;
    }

    public static int pickBestBridgeZOffset(IslandExtents left, IslandExtents right, int sepBlocks) {
        int maxBack = Math.min(48, Math.min(left.maxRange, right.maxRange));
        int bestRz = 0;
        double bestScore = Double.MAX_VALUE;
        for (int rz = -maxBack; rz <= 4; rz++) {
            int[] leftSpan = left.zSpanMap.get(rz);
            int[] rightSpan = right.zSpanMap.get(rz);
            if (leftSpan == null || rightSpan == null) {
                continue;
            }
            int gap = (sepBlocks + rightSpan[0]) - leftSpan[1];
            double score = gap + Math.abs(rz + 8) * 0.55;
            if (score < bestScore) {
                bestScore = score;
                bestRz = rz;
            }
        }
        return bestRz;
    }

    /**
     * Ensures a real floating archipelago exists in memory_world when {@code enteredFrame}
     * belongs to a connected 2D wall component of 2 or more MEMORY paintings.
     */
    public static Optional<FrameboundSavedData.GalleryClusterRecord> ensureClusterForWallFrame(
            MinecraftServer server,
            PhotoFrameEntity enteredFrame
    ) {
        if (server == null || enteredFrame == null || enteredFrame.isBridgePortal()) {
            return Optional.empty();
        }
        GalleryLinkService.WallGraph graph = GalleryLinkService.collectMemoryWallGraph(enteredFrame);
        FrameboundSavedData savedData = FrameboundSavedData.get(server);

        if (graph.frames().size() < 2) {
            savedData.findClusterByWallFrame(enteredFrame.getUUID())
                    .ifPresent(old -> dismantleCluster(server, old, null));
            return Optional.empty();
        }

        Optional<FrameboundSavedData.GalleryClusterRecord> existingOpt =
                savedData.findClusterByWallFrame(enteredFrame.getUUID());
        if (existingOpt.isPresent()
                && existingOpt.get().layoutVersion == CURRENT_LAYOUT_VERSION
                && existingOpt.get().matchesWallGraph(graph.frames(), graph.edges())) {
            return existingOpt;
        }

        // Dismantle any conflicting clusters involving frames in this connected component
        Set<Integer> staleClusterIds = new HashSet<>();
        for (PhotoFrameEntity f : graph.frames()) {
            savedData.findClusterByWallFrame(f.getUUID()).ifPresent(c -> staleClusterIds.add(c.clusterIndex));
        }
        for (int staleId : staleClusterIds) {
            savedData.getCluster(staleId).ifPresent(c -> dismantleCluster(server, c, null));
        }

        return Optional.ofNullable(buildCluster(server, savedData, graph, enteredFrame));
    }

    private static boolean isValidMemoryFrame(PhotoFrameEntity frame) {
        PhotoMetadata meta = frame.getPhotoMetadata();
        return meta != null && meta.kind().isMemorySlice() && meta.memorySlot() >= 0;
    }

    private record NeighborBranch(int toIdx, GalleryLinkService.WallEdgeSide side, boolean alongZ, double ratio) {
    }

    /**
     * Computes non-overlapping, chunk-aligned (X, Z) island centers relative to cluster origin (0, 0)
     * for any 2D wall adjacency graph.
     */
    public static int[][] computeClusterLayout(
            List<GalleryLinkService.WallRect> rects,
            List<GalleryLinkService.WallGraphEdge> edges,
            List<IslandExtents> extents,
            int rootIndex
    ) {
        int n = extents.size();
        int[][] coords = new int[n][2];
        if (n <= 1) {
            return coords;
        }
        int safeRoot = Mth.clamp(rootIndex, 0, n - 1);

        List<List<NeighborBranch>> adj = new ArrayList<>(n);
        boolean[][] hasHorizEdge = new boolean[n][n];
        boolean[][] hasVertEdge = new boolean[n][n];
        for (int i = 0; i < n; i++) {
            adj.add(new ArrayList<>());
        }
        for (GalleryLinkService.WallGraphEdge e : edges) {
            int a = e.fromIndex();
            int b = e.toIndex();
            if (!e.alongZ()) {
                adj.get(a).add(new NeighborBranch(b, GalleryLinkService.WallEdgeSide.RIGHT, false, e.contactRatioFrom()));
                adj.get(b).add(new NeighborBranch(a, GalleryLinkService.WallEdgeSide.LEFT, false, e.contactRatioTo()));
                hasHorizEdge[a][b] = true;
                hasHorizEdge[b][a] = true;
            } else {
                adj.get(a).add(new NeighborBranch(b, GalleryLinkService.WallEdgeSide.DOWN, true, e.contactRatioFrom()));
                adj.get(b).add(new NeighborBranch(a, GalleryLinkService.WallEdgeSide.UP, true, e.contactRatioTo()));
                hasVertEdge[a][b] = true;
                hasVertEdge[b][a] = true;
            }
        }

        // Phase A: BFS initial placement with per-side branch ordering
        boolean[] placed = new boolean[n];
        Queue<Integer> queue = new ArrayDeque<>();
        placed[safeRoot] = true;
        queue.add(safeRoot);

        while (!queue.isEmpty()) {
            int u = queue.poll();
            for (GalleryLinkService.WallEdgeSide side : GalleryLinkService.WallEdgeSide.values()) {
                List<NeighborBranch> branchGroup = new ArrayList<>();
                for (NeighborBranch nb : adj.get(u)) {
                    if (nb.side == side && !placed[nb.toIdx]) {
                        branchGroup.add(nb);
                    }
                }
                if (branchGroup.isEmpty()) {
                    continue;
                }
                if (side.isVerticalOnWall()) {
                    branchGroup.sort(Comparator.comparingDouble(b -> b.ratio));
                } else {
                    // Highest contactRatio = top of wall -> most negative Z (North)
                    branchGroup.sort(Comparator.comparingDouble((NeighborBranch b) -> b.ratio).reversed());
                }

                int m = branchGroup.size();
                IslandExtents extU = extents.get(u);
                int[] crossPositions = new int[m];
                if (m > 1) {
                    int totalSpan = 0;
                    int[] sepNeeded = new int[m - 1];
                    for (int k = 0; k < m - 1; k++) {
                        IslandExtents ePrev = extents.get(branchGroup.get(k).toIdx);
                        IslandExtents eNext = extents.get(branchGroup.get(k + 1).toIdx);
                        int gap = side.isVerticalOnWall()
                                ? (ePrev.posX - eNext.negX + ISLAND_CLEARANCE)
                                : (ePrev.posZ - eNext.negZ + ISLAND_CLEARANCE);
                        sepNeeded[k] = Math.max(64, gap);
                        totalSpan += sepNeeded[k];
                    }
                    int cursor = -totalSpan / 2;
                    crossPositions[0] = cursor;
                    for (int k = 0; k < m - 1; k++) {
                        cursor += sepNeeded[k];
                        crossPositions[k + 1] = cursor;
                    }
                }

                for (int k = 0; k < m; k++) {
                    NeighborBranch nb = branchGroup.get(k);
                    int v = nb.toIdx;
                    if (placed[v]) {
                        continue;
                    }
                    IslandExtents extV = extents.get(v);
                    int primarySep = switch (side) {
                        case RIGHT -> Math.max(64, (extU.posX - extV.negX) + ISLAND_CLEARANCE);
                        case LEFT -> -Math.max(64, (extV.posX - extU.negX) + ISLAND_CLEARANCE);
                        case DOWN -> Math.max(64, (extU.posZ - extV.negZ) + ISLAND_CLEARANCE);
                        case UP -> -Math.max(64, (extV.posZ - extU.negZ) + ISLAND_CLEARANCE);
                    };
                    if (side.isVerticalOnWall()) {
                        coords[v][0] = coords[u][0] + crossPositions[k];
                        coords[v][1] = coords[u][1] + primarySep;
                    } else {
                        coords[v][0] = coords[u][0] + primarySep;
                        coords[v][1] = coords[u][1] + crossPositions[k];
                    }
                    placed[v] = true;
                    queue.add(v);
                }
            }
        }

        // Phase B: Iterative edge-direction & pairwise non-overlap relaxation
        for (int iter = 0; iter < 64; iter++) {
            boolean moved = false;
            for (GalleryLinkService.WallGraphEdge e : edges) {
                int a = e.fromIndex();
                int b = e.toIndex();
                IslandExtents ea = extents.get(a);
                IslandExtents eb = extents.get(b);
                if (!e.alongZ()) {
                    int gap = (coords[b][0] + eb.negX) - (coords[a][0] + ea.posX);
                    if (gap < ISLAND_CLEARANCE) {
                        int push = ISLAND_CLEARANCE - gap;
                        coords[b][0] += (push + 1) / 2;
                        coords[a][0] -= push / 2;
                        moved = true;
                    }
                } else {
                    int gap = (coords[b][1] + eb.negZ) - (coords[a][1] + ea.posZ);
                    if (gap < ISLAND_CLEARANCE) {
                        int push = ISLAND_CLEARANCE - gap;
                        coords[b][1] += (push + 1) / 2;
                        coords[a][1] -= push / 2;
                        moved = true;
                    }
                }
            }

            for (int i = 0; i < n; i++) {
                IslandExtents ei = extents.get(i);
                for (int j = i + 1; j < n; j++) {
                    IslandExtents ej = extents.get(j);
                    int ovX = Math.min(coords[i][0] + ei.posX, coords[j][0] + ej.posX)
                            - Math.max(coords[i][0] + ei.negX, coords[j][0] + ej.negX) + ISLAND_CLEARANCE;
                    int ovZ = Math.min(coords[i][1] + ei.posZ, coords[j][1] + ej.posZ)
                            - Math.max(coords[i][1] + ei.negZ, coords[j][1] + ej.negZ) + ISLAND_CLEARANCE;
                    if (ovX > 0 && ovZ > 0) {
                        boolean pushZ;
                        if (hasVertEdge[i][j]) {
                            pushZ = true;
                        } else if (hasHorizEdge[i][j]) {
                            pushZ = false;
                        } else {
                            pushZ = ovZ <= ovX;
                        }
                        if (pushZ) {
                            double vi = i < rects.size() ? rects.get(i).vCenter() : 0.0;
                            double vj = j < rects.size() ? rects.get(j).vCenter() : 0.0;
                            int dir = (coords[i][1] != coords[j][1])
                                    ? (coords[i][1] < coords[j][1] ? -1 : 1)
                                    : (vi >= vj ? -1 : 1);
                            coords[i][1] += dir * (ovZ / 2);
                            coords[j][1] -= dir * ((ovZ + 1) / 2);
                        } else {
                            double ui = i < rects.size() ? rects.get(i).uCenter() : 0.0;
                            double uj = j < rects.size() ? rects.get(j).uCenter() : 0.0;
                            int dir = (coords[i][0] != coords[j][0])
                                    ? (coords[i][0] < coords[j][0] ? -1 : 1)
                                    : (ui <= uj ? -1 : 1);
                            coords[i][0] += dir * (ovX / 2);
                            coords[j][0] -= dir * ((ovX + 1) / 2);
                        }
                        moved = true;
                    }
                }
            }
            if (!moved) {
                break;
            }
        }

        // Phase C: Snap to 16-block chunk grid and eliminate any residual chunk overlap
        for (int i = 0; i < n; i++) {
            coords[i][0] = Math.round(coords[i][0] / 16.0f) * 16;
            coords[i][1] = Math.round(coords[i][1] / 16.0f) * 16;
        }
        for (int pass = 0; pass < 64; pass++) {
            boolean fixed = false;
            for (GalleryLinkService.WallGraphEdge e : edges) {
                int a = e.fromIndex();
                int b = e.toIndex();
                IslandExtents ea = extents.get(a);
                IslandExtents eb = extents.get(b);
                if (!e.alongZ()) {
                    int gap = (coords[b][0] + eb.negX) - (coords[a][0] + ea.posX);
                    if (gap < ISLAND_CLEARANCE) {
                        int chunks = ((ISLAND_CLEARANCE - gap) + 15) / 16;
                        coords[b][0] += chunks * 16;
                        fixed = true;
                    }
                } else {
                    int gap = (coords[b][1] + eb.negZ) - (coords[a][1] + ea.posZ);
                    if (gap < ISLAND_CLEARANCE) {
                        int chunks = ((ISLAND_CLEARANCE - gap) + 15) / 16;
                        coords[b][1] += chunks * 16;
                        fixed = true;
                    }
                }
            }
            for (int i = 0; i < n; i++) {
                IslandExtents ei = extents.get(i);
                for (int j = i + 1; j < n; j++) {
                    IslandExtents ej = extents.get(j);
                    int ovX = Math.min(coords[i][0] + ei.posX, coords[j][0] + ej.posX)
                            - Math.max(coords[i][0] + ei.negX, coords[j][0] + ej.negX) + ISLAND_CLEARANCE;
                    int ovZ = Math.min(coords[i][1] + ei.posZ, coords[j][1] + ej.posZ)
                            - Math.max(coords[i][1] + ei.negZ, coords[j][1] + ej.negZ) + ISLAND_CLEARANCE;
                    if (ovX > 0 && ovZ > 0) {
                        boolean pushZ = hasVertEdge[i][j] || (!hasHorizEdge[i][j] && ovZ <= ovX);
                        if (pushZ) {
                            int chunks = (ovZ + 15) / 16;
                            if (coords[i][1] <= coords[j][1]) {
                                coords[j][1] += chunks * 16;
                            } else {
                                coords[i][1] += chunks * 16;
                            }
                        } else {
                            int chunks = (ovX + 15) / 16;
                            if (coords[i][0] <= coords[j][0]) {
                                coords[j][0] += chunks * 16;
                            } else {
                                coords[i][0] += chunks * 16;
                            }
                        }
                        fixed = true;
                    }
                }
            }
            if (!fixed) {
                break;
            }
        }

        // Center layout neatly around cluster origin (chunk-aligned)
        int minX = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxZ = Integer.MIN_VALUE;
        for (int i = 0; i < n; i++) {
            minX = Math.min(minX, coords[i][0]);
            maxX = Math.max(maxX, coords[i][0]);
            minZ = Math.min(minZ, coords[i][1]);
            maxZ = Math.max(maxZ, coords[i][1]);
        }
        int recenterX = -((minX + maxX) / 2);
        int recenterZ = -((minZ + maxZ) / 2);
        recenterX = Math.round(recenterX / 16.0f) * 16;
        recenterZ = Math.round(recenterZ / 16.0f) * 16;
        for (int i = 0; i < n; i++) {
            coords[i][0] += recenterX;
            coords[i][1] += recenterZ;
        }
        return coords;
    }

    private static FrameboundSavedData.GalleryClusterRecord buildCluster(
            MinecraftServer server,
            FrameboundSavedData savedData,
            GalleryLinkService.WallGraph graph,
            PhotoFrameEntity enteredFrame
    ) {
        ServerLevel memoryLevel = server.getLevel(FrameboundMod.MEMORY_WORLD_KEY);
        if (memoryLevel == null) {
            return null;
        }

        List<PhotoFrameEntity> frames = graph.frames();
        int n = frames.size();
        List<FrameboundSavedData.MemorySlotData> srcSlots = new ArrayList<>(n);
        List<Rotation> rots = new ArrayList<>(n);
        List<Float> alignedYaws = new ArrayList<>(n);
        List<IslandExtents> extents = new ArrayList<>(n);

        for (PhotoFrameEntity frame : frames) {
            PhotoMetadata meta = frame.getPhotoMetadata();
            if (meta == null) {
                return null;
            }
            Optional<FrameboundSavedData.MemorySlotData> slotOpt = savedData.getMemorySlot(meta.memorySlot());
            if (slotOpt.isEmpty()) {
                return null;
            }
            FrameboundSavedData.MemorySlotData slot = slotOpt.get();
            Rotation rot = rotationToAlignNorth(slot.yaw);
            float aYaw = alignedYaw(slot.yaw, rot);
            srcSlots.add(slot);
            rots.add(rot);
            alignedYaws.add(aYaw);
            extents.add(computeIslandExtents(slot, rot, aYaw));
        }

        int enteredIdx = 0;
        for (int i = 0; i < n; i++) {
            if (enteredFrame != null && frames.get(i).getUUID().equals(enteredFrame.getUUID())) {
                enteredIdx = i;
                break;
            }
        }

        int clusterIndex = savedData.allocateClusterIndex();
        int clusterBaseZ = FrameboundSavedData.clusterCenterZ(clusterIndex);
        int[][] layout = computeClusterLayout(graph.rects(), graph.edges(), extents, enteredIdx);
        int anchorY = Mth.clamp(srcSlots.get(enteredIdx).centerY,
                memoryLevel.getMinBuildHeight() + 48, memoryLevel.getMaxBuildHeight() - 64);

        List<FrameboundSavedData.GalleryIslandNode> islands = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            PhotoFrameEntity frame = frames.get(i);
            FrameboundSavedData.MemorySlotData slot = srcSlots.get(i);
            IslandExtents ext = extents.get(i);
            int cx = layout[i][0];
            int cz = clusterBaseZ + layout[i][1];
            int islandCenterY = computeAlignedIslandY(
                    slot.centerY, anchorY, memoryLevel.getMinBuildHeight(), memoryLevel.getMaxBuildHeight());
            int minCx = (cx + ext.negX) >> 4;
            int maxCx = (cx + ext.posX) >> 4;
            int minCz = (cz + ext.negZ) >> 4;
            int maxCz = (cz + ext.posZ) >> 4;
            Vec3 wPos = frame.position();
            islands.add(new FrameboundSavedData.GalleryIslandNode(
                    frame.getUUID(),
                    wPos.x,
                    wPos.y,
                    wPos.z,
                    frame.getDirection(),
                    slot.slotIndex,
                    slot.photoId,
                    slot.title,
                    cx,
                    islandCenterY,
                    cz,
                    rots.get(i),
                    alignedYaws.get(i),
                    minCx,
                    maxCx,
                    minCz,
                    maxCz
            ));
        }

        // Count outgoing bridges per island and per side (used for gateway branch signposts)
        int[] totalBranches = new int[n];
        int[][] sideBranches = new int[n][4];
        for (GalleryLinkService.WallGraphEdge e : graph.edges()) {
            totalBranches[e.fromIndex()]++;
            totalBranches[e.toIndex()]++;
            GalleryLinkService.WallEdgeSide fromSide = e.alongZ()
                    ? GalleryLinkService.WallEdgeSide.DOWN : GalleryLinkService.WallEdgeSide.RIGHT;
            sideBranches[e.fromIndex()][fromSide.ordinal()]++;
            sideBranches[e.toIndex()][fromSide.opposite().ordinal()]++;
        }

        for (int i = 0; i < n; i++) {
            FrameboundSavedData.MemorySlotData slot = srcSlots.get(i);
            MemorySnapshotCopyQueue.flushSlot(server, slot.slotIndex);
        }

        List<PlannedBridge> plannedBridges = planAllBridges(graph.edges(), islands, srcSlots, extents);

        // Precompute chunks needed synchronously around entered island + true outer edges of all bridge corridors
        Set<Long> immediateChunkKeys = new HashSet<>();
        int enteredCenterCx = islands.get(enteredIdx).centerX >> 4;
        int enteredCenterCz = islands.get(enteredIdx).centerZ >> 4;

        FrameboundSavedData.GalleryIslandNode enteredNode = islands.get(enteredIdx);
        for (int cx = enteredNode.minChunkX; cx <= enteredNode.maxChunkX; cx++) {
            for (int cz = enteredNode.minChunkZ; cz <= enteredNode.maxChunkZ; cz++) {
                int dcx = cx - enteredCenterCx;
                int dcz = cz - enteredCenterCz;
                if (dcx * dcx + dcz * dcz <= 9) {
                    immediateChunkKeys.add(ChunkPos.asLong(cx, cz));
                }
            }
        }

        for (PlannedBridge pb : plannedBridges) {
            FrameboundSavedData.GalleryIslandNode fromIsl = islands.get(pb.fromIdx);
            FrameboundSavedData.GalleryIslandNode toIsl = islands.get(pb.toIdx);
            FrameboundSavedData.MemorySlotData fromSlot = srcSlots.get(pb.fromIdx);
            FrameboundSavedData.MemorySlotData toSlot = srcSlots.get(pb.toIdx);
            IslandExtents fromExt = extents.get(pb.fromIdx);
            IslandExtents toExt = extents.get(pb.toIdx);

            int fromFallback = pb.alongZ ? (fromIsl.centerZ + fromExt.posZ) : (fromIsl.centerX + fromExt.posX);
            int toFallback = pb.alongZ ? (toIsl.centerZ + toExt.negZ) : (toIsl.centerX + toExt.negX);
            int minFromEdge = Integer.MAX_VALUE;
            int maxFromEdge = Integer.MIN_VALUE;
            int minToEdge = Integer.MAX_VALUE;
            int maxToEdge = Integer.MIN_VALUE;

            for (int cOff : new int[]{-8, -4, 0, 4, 8}) {
                int fe = findExactOuterEdgePrimary(
                        fromIsl.centerX, fromIsl.centerZ, fromIsl.rotation, fromSlot,
                        pb.startCross + cOff, true, pb.alongZ, 0.5
                );
                if (fe != Integer.MIN_VALUE) {
                    minFromEdge = Math.min(minFromEdge, fe);
                    maxFromEdge = Math.max(maxFromEdge, fe);
                }
                int te = findExactOuterEdgePrimary(
                        toIsl.centerX, toIsl.centerZ, toIsl.rotation, toSlot,
                        pb.endCross + cOff, false, pb.alongZ, 0.5
                );
                if (te != Integer.MIN_VALUE) {
                    minToEdge = Math.min(minToEdge, te);
                    maxToEdge = Math.max(maxToEdge, te);
                }
            }
            if (minFromEdge == Integer.MAX_VALUE) {
                minFromEdge = fromFallback - 8;
                maxFromEdge = fromFallback + 8;
            }
            if (minToEdge == Integer.MAX_VALUE) {
                minToEdge = toFallback - 8;
                maxToEdge = toFallback + 8;
            }

            addPrimaryCrossChunks(immediateChunkKeys, pb.alongZ, minFromEdge - 40, maxFromEdge + 12,
                    pb.startCross - 16, pb.startCross + 16);
            addPrimaryCrossChunks(immediateChunkKeys, pb.alongZ, minToEdge - 12, maxToEdge + 40,
                    pb.endCross - 16, pb.endCross + 16);
            if (pb.dogleg || pb.startCross != pb.endCross) {
                int approxMidP = (maxFromEdge + minToEdge) / 2;
                addPrimaryCrossChunks(immediateChunkKeys, pb.alongZ, approxMidP - 12, approxMidP + 12,
                        Math.min(pb.startCross, pb.endCross) - 12, Math.max(pb.startCross, pb.endCross) + 12);
            }
        }

        HolderLookup.Provider registries = server.registryAccess();
        Set<Long> copiedNow = new HashSet<>();
        Map<Long, Integer> pendingNow = new HashMap<>();

        for (int i = 0; i < n; i++) {
            FrameboundSavedData.GalleryIslandNode island = islands.get(i);
            FrameboundSavedData.MemorySlotData srcSlot = srcSlots.get(i);
            for (int cx = island.minChunkX; cx <= island.maxChunkX; cx++) {
                for (int cz = island.minChunkZ; cz <= island.maxChunkZ; cz++) {
                    long key = ChunkPos.asLong(cx, cz);
                    if (immediateChunkKeys.contains(key)) {
                        copyIslandChunk(server, memoryLevel, registries, srcSlot, island, cx, cz);
                        copiedNow.add(key);
                    } else {
                        pendingNow.put(key, i);
                    }
                }
            }
        }

        // Track finalized cross coordinates per island-side so multiple straight bridges never merge rails
        Map<Integer, List<Integer>> finalizedCrossBySide = new HashMap<>();
        List<FrameboundSavedData.GalleryBridgeSpan> bridges = new ArrayList<>(plannedBridges.size());
        for (PlannedBridge pb : plannedBridges) {
            GalleryLinkService.WallEdgeSide fromSide = pb.alongZ
                    ? GalleryLinkService.WallEdgeSide.DOWN : GalleryLinkService.WallEdgeSide.RIGHT;
            GalleryLinkService.WallEdgeSide toSide = fromSide.opposite();
            boolean showFromSign = totalBranches[pb.fromIdx] >= 2 || sideBranches[pb.fromIdx][fromSide.ordinal()] >= 2;
            boolean showToSign = totalBranches[pb.toIdx] >= 2 || sideBranches[pb.toIdx][toSide.ordinal()] >= 2;

            List<Integer> usedFrom = finalizedCrossBySide.computeIfAbsent(pb.fromIdx * 4 + fromSide.ordinal(), k -> new ArrayList<>());
            List<Integer> usedTo = finalizedCrossBySide.computeIfAbsent(pb.toIdx * 4 + toSide.ordinal(), k -> new ArrayList<>());

            FrameboundSavedData.GalleryBridgeSpan span = buildPlannedBridge(
                    memoryLevel,
                    pb,
                    islands.get(pb.fromIdx),
                    srcSlots.get(pb.fromIdx),
                    islands.get(pb.toIdx),
                    srcSlots.get(pb.toIdx),
                    showFromSign,
                    showToSign,
                    usedFrom,
                    usedTo
            );
            usedFrom.add(span.startCross);
            usedTo.add(span.endCross);
            bridges.add(span);
        }

        for (FrameboundSavedData.GalleryBridgeSpan bridge : bridges) {
            List<FrameboundSavedData.GalleryBridgeSpan> singleBridge = List.of(bridge);
            for (int cx = (bridge.minX >> 4); cx <= (bridge.maxX >> 4); cx++) {
                for (int cz = (bridge.minZ >> 4); cz <= (bridge.maxZ >> 4); cz++) {
                    if (isChunkOverlappingAnyBridge(cx, cz, singleBridge, 0)) {
                        copiedNow.add(ChunkPos.asLong(cx, cz));
                    }
                }
            }
        }

        FrameboundSavedData.GalleryClusterRecord record = new FrameboundSavedData.GalleryClusterRecord(
                clusterIndex,
                frames.get(0).level().dimension().location(),
                islands,
                bridges,
                CURRENT_LAYOUT_VERSION
        );
        record.pendingChunks.putAll(pendingNow);
        record.copiedChunks.addAll(copiedNow);
        savedData.putCluster(record);

        return record;
    }

    public static int computeAlignedIslandY(int slotCenterY, int anchorY, int minBuildY, int maxBuildY) {
        int diff = slotCenterY - anchorY;
        if (Math.abs(diff) <= 10) {
            return slotCenterY;
        }
        int targetY = anchorY + Mth.clamp(diff, -10, 10);
        return Mth.clamp(targetY, minBuildY + 36, maxBuildY - 48);
    }

    public static int[] computeBridgeYProfile(int startY, int endY, int len) {
        int safeLen = Math.max(1, len);
        int[] y = new int[safeLen + 1];
        y[0] = startY;
        int absDy = Math.abs(endY - startY);
        double slack = Math.max(0.0, (safeLen - absDy) * 0.5);
        double archPeak = (absDy == 0)
                ? Math.min(3.5, Math.max(1.5, safeLen * 0.08))
                : Math.min(3.5, Math.min(safeLen * 0.08, slack * 0.45));
        int maxStep = (absDy <= safeLen) ? 1 : Math.max(1, (absDy + safeLen - 1) / safeLen);

        int prev = startY;
        for (int i = 1; i <= safeLen; i++) {
            double t = i / (double) safeLen;
            int desired = (int) Math.round(startY + (endY - startY) * t + Math.sin(Math.PI * t) * archPeak);
            int remaining = safeLen - i;
            int minReachable = endY - remaining * maxStep;
            int maxReachable = endY + remaining * maxStep;
            int lo = Math.max(prev - maxStep, minReachable);
            int hi = Math.min(prev + maxStep, maxReachable);
            int cur = Mth.clamp(desired, Math.min(lo, hi), Math.max(lo, hi));
            y[i] = cur;
            prev = cur;
        }
        y[safeLen] = endY;
        return y;
    }

    public static String[] splitSignTitle(String title) {
        String safe = (title == null || title.isBlank()) ? "Untitled" : title.trim();
        int maxUnits = 16;
        StringBuilder line1 = new StringBuilder();
        int units1 = 0;
        int idx = 0;
        while (idx < safe.length()) {
            int cp = safe.codePointAt(idx);
            int w = (cp > 0x7F) ? 2 : 1;
            if (units1 + w > maxUnits) {
                break;
            }
            line1.appendCodePoint(cp);
            units1 += w;
            idx += Character.charCount(cp);
        }
        StringBuilder line2 = new StringBuilder();
        int units2 = 0;
        boolean truncated = false;
        while (idx < safe.length()) {
            int cp = safe.codePointAt(idx);
            int w = (cp > 0x7F) ? 2 : 1;
            if (units2 + w > maxUnits - 1) {
                truncated = true;
                break;
            }
            line2.appendCodePoint(cp);
            units2 += w;
            idx += Character.charCount(cp);
        }
        if (truncated && !line2.isEmpty()) {
            line2.append("…");
        }
        return new String[]{line1.toString(), line2.toString()};
    }

    private static void addPrimaryCrossChunks(
            Set<Long> keys,
            boolean alongZ,
            int minP,
            int maxP,
            int minC,
            int maxC
    ) {
        int minCx = (alongZ ? minC : minP) >> 4;
        int maxCx = (alongZ ? maxC : maxP) >> 4;
        int minCz = (alongZ ? minP : minC) >> 4;
        int maxCz = (alongZ ? maxP : maxC) >> 4;
        for (int cx = minCx; cx <= maxCx; cx++) {
            for (int cz = minCz; cz <= maxCz; cz++) {
                keys.add(ChunkPos.asLong(cx, cz));
            }
        }
    }

    public static boolean isChunkOverlappingAnyBridge(
            int chunkX,
            int chunkZ,
            List<FrameboundSavedData.GalleryBridgeSpan> bridges,
            int padBlocks
    ) {
        int bxMin = (chunkX << 4) - padBlocks;
        int bxMax = (chunkX << 4) + 15 + padBlocks;
        int bzMin = (chunkZ << 4) - padBlocks;
        int bzMax = (chunkZ << 4) + 15 + padBlocks;
        for (FrameboundSavedData.GalleryBridgeSpan b : bridges) {
            if (b.startCross == b.endCross) {
                if (bxMax >= b.minX && bxMin <= b.maxX && bzMax >= b.minZ && bzMin <= b.maxZ) {
                    return true;
                }
                continue;
            }
            int pMin = b.alongZ ? bzMin : bxMin;
            int pMax = b.alongZ ? bzMax : bxMax;
            int cMin = b.alongZ ? bxMin : bzMin;
            int cMax = b.alongZ ? bxMax : bzMax;
            int loP = b.alongZ ? b.minZ : b.minX;
            int hiP = b.alongZ ? b.maxZ : b.maxX;
            int cLo = Math.min(b.startCross, b.endCross);
            int cHi = Math.max(b.startCross, b.endCross);

            // Leg 1: loP..midX+3 along startCross ± 3
            if (pMax >= loP && pMin <= b.midX + 3
                    && cMax >= b.startCross - 3 && cMin <= b.startCross + 3) {
                return true;
            }
            // Cross leg: midX±3 along cLo..cHi ± 3
            if (pMax >= b.midX - 3 && pMin <= b.midX + 3
                    && cMax >= cLo - 3 && cMin <= cHi + 3) {
                return true;
            }
            // Leg 3: midX-3..hiP along endCross ± 3
            if (pMax >= b.midX - 3 && pMin <= hiP
                    && cMax >= b.endCross - 3 && cMin <= b.endCross + 3) {
                return true;
            }
        }
        return false;
    }

    private static boolean isColumnProtectedByBridges(
            int wx,
            int wz,
            List<FrameboundSavedData.GalleryBridgeSpan> bridges,
            int pad
    ) {
        if (bridges == null || bridges.isEmpty()) {
            return false;
        }
        for (FrameboundSavedData.GalleryBridgeSpan b : bridges) {
            if (b.containsColumn(wx, wz, pad)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isBlockProtectedByBridges(
            int wx,
            int wy,
            int wz,
            List<FrameboundSavedData.GalleryBridgeSpan> bridges,
            int pad
    ) {
        if (bridges == null || bridges.isEmpty()) {
            return false;
        }
        for (FrameboundSavedData.GalleryBridgeSpan b : bridges) {
            if (b.protectsBlock(wx, wy, wz, pad)) {
                return true;
            }
        }
        return false;
    }

    private static List<PlannedBridge> planAllBridges(
            List<GalleryLinkService.WallGraphEdge> edges,
            List<FrameboundSavedData.GalleryIslandNode> islands,
            List<FrameboundSavedData.MemorySlotData> srcSlots,
            List<IslandExtents> extents
    ) {
        Map<Integer, List<Integer>> usedSideCross = new HashMap<>();
        List<PlannedBridge> planned = new ArrayList<>(edges.size());
        for (GalleryLinkService.WallGraphEdge edge : edges) {
            int u = edge.fromIndex();
            int v = edge.toIndex();
            boolean alongZ = edge.alongZ();
            FrameboundSavedData.GalleryIslandNode islU = islands.get(u);
            FrameboundSavedData.GalleryIslandNode islV = islands.get(v);
            FrameboundSavedData.MemorySlotData slotU = srcSlots.get(u);
            FrameboundSavedData.MemorySlotData slotV = srcSlots.get(v);
            IslandExtents extU = extents.get(u);
            IslandExtents extV = extents.get(v);

            int[] rangeU = usableCrossRange(islU, extU, alongZ);
            int[] rangeV = usableCrossRange(islV, extV, alongZ);
            int targetU = desiredCrossCoord(rangeU, alongZ, edge.contactRatioFrom());
            int targetV = desiredCrossCoord(rangeV, alongZ, edge.contactRatioTo());

            GalleryLinkService.WallEdgeSide sideU = alongZ
                    ? GalleryLinkService.WallEdgeSide.DOWN : GalleryLinkService.WallEdgeSide.RIGHT;
            GalleryLinkService.WallEdgeSide sideV = sideU.opposite();
            List<Integer> usedU = usedSideCross.computeIfAbsent(u * 4 + sideU.ordinal(), k -> new ArrayList<>());
            List<Integer> usedV = usedSideCross.computeIfAbsent(v * 4 + sideV.ordinal(), k -> new ArrayList<>());

            int ovLo = Math.max(rangeU[0], rangeV[0]);
            int ovHi = Math.min(rangeU[1], rangeV[1]);
            Integer straightCross = null;
            if (ovHi - ovLo >= 6) {
                int midTarget = Mth.clamp((targetU + targetV) / 2, ovLo, ovHi);
                straightCross = pickClearSolidCross(midTarget, ovLo, ovHi, usedU, usedV,
                        islU, slotU, islV, slotV, alongZ);
                if (straightCross == null) {
                    straightCross = pickClearCross(midTarget, ovLo, ovHi, usedU, usedV);
                    if (straightCross == Integer.MIN_VALUE) {
                        straightCross = null;
                    }
                }
            }

            if (straightCross != null) {
                usedU.add(straightCross);
                usedV.add(straightCross);
                planned.add(new PlannedBridge(
                        u, v, alongZ, false, straightCross, straightCross,
                        edge.contactRatioFrom(), edge.contactRatioTo()
                ));
            } else {
                int sc = pickSingleSolidCross(targetU, rangeU[0], rangeU[1], usedU, islU, slotU, alongZ);
                if (sc == Integer.MIN_VALUE) {
                    sc = pickClearCross(targetU, rangeU[0], rangeU[1], usedU, List.of());
                }
                if (sc == Integer.MIN_VALUE) {
                    sc = targetU;
                }
                int ec = pickSingleSolidCross(targetV, rangeV[0], rangeV[1], usedV, islV, slotV, alongZ);
                if (ec == Integer.MIN_VALUE) {
                    ec = pickClearCross(targetV, rangeV[0], rangeV[1], usedV, List.of());
                }
                if (ec == Integer.MIN_VALUE) {
                    ec = targetV;
                }
                usedU.add(sc);
                usedV.add(ec);
                planned.add(new PlannedBridge(
                        u, v, alongZ, true, sc, ec,
                        edge.contactRatioFrom(), edge.contactRatioTo()
                ));
            }
        }
        return planned;
    }

    private static boolean hasSolidSpanAtCross(
            FrameboundSavedData.GalleryIslandNode isl,
            FrameboundSavedData.MemorySlotData slot,
            int crossCoord,
            boolean alongZ
    ) {
        int posEdge = findExactOuterEdgePrimary(isl.centerX, isl.centerZ, isl.rotation, slot, crossCoord, true, alongZ, 1.0);
        int negEdge = findExactOuterEdgePrimary(isl.centerX, isl.centerZ, isl.rotation, slot, crossCoord, false, alongZ, 1.0);
        return posEdge != Integer.MIN_VALUE && negEdge != Integer.MIN_VALUE && (posEdge - negEdge) >= 12;
    }

    private static Integer pickClearSolidCross(
            int preferred,
            int lo,
            int hi,
            List<Integer> usedA,
            List<Integer> usedB,
            FrameboundSavedData.GalleryIslandNode islA,
            FrameboundSavedData.MemorySlotData slotA,
            FrameboundSavedData.GalleryIslandNode islB,
            FrameboundSavedData.MemorySlotData slotB,
            boolean alongZ
    ) {
        int clampedPref = Mth.clamp(preferred, lo, hi);
        for (int delta = 0; delta <= (hi - lo); delta += 2) {
            int[] cands = (delta == 0) ? new int[]{clampedPref} : new int[]{clampedPref + delta, clampedPref - delta};
            for (int c : cands) {
                if (c >= lo && c <= hi
                        && isClearOfCrossList(c, usedA)
                        && isClearOfCrossList(c, usedB)
                        && hasSolidSpanAtCross(islA, slotA, c, alongZ)
                        && hasSolidSpanAtCross(islB, slotB, c, alongZ)) {
                    return c;
                }
            }
        }
        return null;
    }

    private static int pickSingleSolidCross(
            int preferred,
            int lo,
            int hi,
            List<Integer> used,
            FrameboundSavedData.GalleryIslandNode isl,
            FrameboundSavedData.MemorySlotData slot,
            boolean alongZ
    ) {
        int clampedPref = Mth.clamp(preferred, lo, hi);
        for (int delta = 0; delta <= (hi - lo); delta += 2) {
            int[] cands = (delta == 0) ? new int[]{clampedPref} : new int[]{clampedPref + delta, clampedPref - delta};
            for (int c : cands) {
                if (c >= lo && c <= hi
                        && isClearOfCrossList(c, used)
                        && hasSolidSpanAtCross(isl, slot, c, alongZ)) {
                    return c;
                }
            }
        }
        return Integer.MIN_VALUE;
    }

    private static int[] usableCrossRange(
            FrameboundSavedData.GalleryIslandNode isl,
            IslandExtents ext,
            boolean alongZ
    ) {
        if (!alongZ) {
            int fullLo = isl.centerZ + ext.negZ + 10;
            int fullHi = isl.centerZ + ext.posZ - 6;
            int lo = Math.max(fullLo, isl.centerZ - 44);
            int hi = Math.min(fullHi, isl.centerZ + 12);
            if (lo > hi) {
                int mid = (fullLo + fullHi) / 2;
                return new int[]{mid - 4, mid + 4};
            }
            return new int[]{lo, hi};
        }
        int fullLo = isl.centerX + ext.negX + 10;
        int fullHi = isl.centerX + ext.posX - 10;
        int lo = Math.max(fullLo, isl.centerX - 32);
        int hi = Math.min(fullHi, isl.centerX + 32);
        if (lo > hi) {
            int mid = (fullLo + fullHi) / 2;
            return new int[]{mid - 4, mid + 4};
        }
        return new int[]{lo, hi};
    }

    private static int desiredCrossCoord(int[] range, boolean alongZ, double ratio) {
        double clamped = Mth.clamp(ratio, 0.0, 1.0);
        if (!alongZ) {
            // Higher ratio (top on wall) -> North (smaller Z = range[0])
            return (int) Math.round(range[1] + (range[0] - range[1]) * clamped);
        }
        // Higher ratio (right on wall) -> East (larger X = range[1])
        return (int) Math.round(range[0] + (range[1] - range[0]) * clamped);
    }

    private static int pickClearCross(
            int preferred,
            int lo,
            int hi,
            List<Integer> usedA,
            List<Integer> usedB
    ) {
        int clampedPref = Mth.clamp(preferred, lo, hi);
        for (int delta = 0; delta <= (hi - lo); delta += 2) {
            int[] cands = (delta == 0) ? new int[]{clampedPref} : new int[]{clampedPref + delta, clampedPref - delta};
            for (int c : cands) {
                if (c >= lo && c <= hi && isClearOfCrossList(c, usedA) && isClearOfCrossList(c, usedB)) {
                    return c;
                }
            }
        }
        return Integer.MIN_VALUE;
    }

    private static boolean isClearOfCrossList(int c, List<Integer> used) {
        for (int u : used) {
            if (Math.abs(c - u) < 10) {
                return false;
            }
        }
        return true;
    }

    private static FrameboundSavedData.GalleryBridgeSpan buildPlannedBridge(
            ServerLevel level,
            PlannedBridge pb,
            FrameboundSavedData.GalleryIslandNode fromIsl,
            FrameboundSavedData.MemorySlotData fromSlot,
            FrameboundSavedData.GalleryIslandNode toIsl,
            FrameboundSavedData.MemorySlotData toSlot,
            boolean showFromSign,
            boolean showToSign,
            List<Integer> usedFrom,
            List<Integer> usedTo
    ) {
        if (pb.dogleg || pb.startCross != pb.endCross) {
            return buildDoglegBridge2D(
                    level, pb, fromIsl, fromSlot, toIsl, toSlot, showFromSign, showToSign);
        }
        return buildStraightBridge2D(
                level, pb, fromIsl, fromSlot, toIsl, toSlot, showFromSign, showToSign, usedFrom, usedTo);
    }

    private static FrameboundSavedData.GalleryBridgeSpan buildStraightBridge2D(
            ServerLevel level,
            PlannedBridge pb,
            FrameboundSavedData.GalleryIslandNode fromIsl,
            FrameboundSavedData.MemorySlotData fromSlot,
            FrameboundSavedData.GalleryIslandNode toIsl,
            FrameboundSavedData.MemorySlotData toSlot,
            boolean showFromSign,
            boolean showToSign,
            List<Integer> usedFrom,
            List<Integer> usedTo
    ) {
        boolean alongZ = pb.alongZ;
        int baseCross = pb.startCross;
        int chosenCross = baseCross;
        LandingAnchor bestFrom = null;
        LandingAnchor bestTo = null;
        double bestScore = Double.MAX_VALUE;

        for (int cOffset : new int[]{0, -4, 4, -8, 8}) {
            int candCross = baseCross + cOffset;
            if (!isClearOfCrossList(candCross, usedFrom) || !isClearOfCrossList(candCross, usedTo)) {
                continue;
            }
            LandingAnchor fromAnchor = findGroundedLanding2D(level, fromIsl, fromSlot, candCross, true, alongZ);
            LandingAnchor toAnchor = findGroundedLanding2D(level, toIsl, toSlot, candCross, false, alongZ);
            if (fromAnchor == null || toAnchor == null || toAnchor.primary <= fromAnchor.primary + 4) {
                continue;
            }
            int gap = toAnchor.primary - fromAnchor.primary;
            double score = Math.abs(fromAnchor.y - toAnchor.y) * 2.5
                    + gap * 0.3
                    + (fromAnchor.drySolid ? 0.0 : 18.0)
                    + (toAnchor.drySolid ? 0.0 : 18.0)
                    + (fromAnchor.inwardSteps + toAnchor.inwardSteps) * 0.8
                    + Math.abs(cOffset) * 0.4;
            if (score < bestScore) {
                bestScore = score;
                chosenCross = candCross;
                bestFrom = fromAnchor;
                bestTo = toAnchor;
            }
        }

        if (bestFrom == null) {
            bestFrom = findGroundedLanding2D(level, fromIsl, fromSlot, chosenCross, true, alongZ);
        }
        if (bestTo == null) {
            bestTo = findGroundedLanding2D(level, toIsl, toSlot, chosenCross, false, alongZ);
        }

        int fromCenterP = alongZ ? fromIsl.centerZ : fromIsl.centerX;
        int toCenterP = alongZ ? toIsl.centerZ : toIsl.centerX;
        int fallbackFromEdge = findExactOuterEdgePrimary(
                fromIsl.centerX, fromIsl.centerZ, fromIsl.rotation, fromSlot, chosenCross, true, alongZ, 0.5);
        int fallbackToEdge = findExactOuterEdgePrimary(
                toIsl.centerX, toIsl.centerZ, toIsl.rotation, toSlot, chosenCross, false, alongZ, 0.5);
        int startP = bestFrom != null ? bestFrom.primary
                : (fallbackFromEdge != Integer.MIN_VALUE ? fallbackFromEdge - 2 : fromCenterP + 8);
        int startY = bestFrom != null ? bestFrom.y : fromIsl.centerY - 1;
        int endP = bestTo != null ? bestTo.primary
                : (fallbackToEdge != Integer.MIN_VALUE ? fallbackToEdge + 2 : toCenterP - 8);
        int endY = bestTo != null ? bestTo.y : toIsl.centerY - 1;

        if (endP <= startP + 2) {
            startP = fromCenterP + 8;
            endP = toCenterP - 8;
        }

        int len = Math.max(1, endP - startP);
        boolean hasRail = len >= BridgeRailwayHelper.MIN_RAIL_BRIDGE_LEN;
        // Guarantee <= 1:1 walkable slope and cap max vertical climb/drop across a chasm
        int maxClimb = Math.min(hasRail ? Math.max(1, len - 4) : len, 24);
        int bridgeStartY = startY;
        int bridgeEndY = Mth.clamp(endY, startY - maxClimb, startY + maxClimb);
        int[] deckY = hasRail
                ? BridgeRailwayHelper.computeStraightRailDeckY(bridgeStartY, bridgeEndY, len)
                : computeBridgeYProfile(bridgeStartY, bridgeEndY, len);
        bridgeEndY = deckY[len];
        int minY = Math.min(bridgeStartY, bridgeEndY);
        int maxY = Math.max(bridgeStartY, bridgeEndY) + 5;

        BlockState plank = Blocks.OAK_PLANKS.defaultBlockState();
        BlockState log = Blocks.STRIPPED_OAK_LOG.defaultBlockState();
        BlockState darkLog = Blocks.STRIPPED_DARK_OAK_LOG.defaultBlockState();
        BlockState fence = Blocks.OAK_FENCE.defaultBlockState();
        BlockState lantern = Blocks.LANTERN.defaultBlockState();
        Direction fwdDir = alongZ ? Direction.SOUTH : Direction.EAST;
        Direction bwdDir = fwdDir.getOpposite();
        BlockState stairFwd = Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, fwdDir);
        BlockState stairBwd = Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, bwdDir);
        BlockState air = Blocks.AIR.defaultBlockState();

        for (int i = 0; i <= len; i++) {
            int p = startP + i;
            int curY = deckY[i];
            boolean ascendFwd = i < len && deckY[i + 1] > curY;
            boolean ascendBwd = i > 0 && deckY[i - 1] > curY;

            for (int w = -1; w <= 1; w++) {
                BlockPos deckPos = makeAxisPos(alongZ, p, curY, chosenCross + w);
                level.setBlock(deckPos, (w == 0) ? plank : log, 3);
                boolean allowStairs = !hasRail || w != 1;
                if (allowStairs && ascendFwd && !ascendBwd) {
                    level.setBlock(deckPos.above(), stairFwd, 3);
                    for (int dy = 2; dy <= 5; dy++) {
                        level.setBlock(deckPos.above(dy), air, 3);
                    }
                } else if (allowStairs && ascendBwd && !ascendFwd) {
                    level.setBlock(deckPos.above(), stairBwd, 3);
                    for (int dy = 2; dy <= 5; dy++) {
                        level.setBlock(deckPos.above(dy), air, 3);
                    }
                } else {
                    for (int dy = 1; dy <= 5; dy++) {
                        level.setBlock(deckPos.above(dy), air, 3);
                    }
                }
            }

            boolean isGateway = (i == 0 || i == len);
            boolean isLamp = !isGateway && (i % 6 == 0);
            for (int side : new int[]{-2, 2}) {
                BlockPos railBase = makeAxisPos(alongZ, p, curY, chosenCross + side);
                level.setBlock(railBase, isGateway ? darkLog : log, 3);
                if (isGateway) {
                    level.setBlock(railBase.above(1), darkLog, 3);
                    level.setBlock(railBase.above(2), darkLog, 3);
                    level.setBlock(railBase.above(3), lantern, 3);
                    level.setBlock(railBase.above(4), air, 3);
                } else {
                    level.setBlock(railBase.above(1), fence, 3);
                    if (isLamp) {
                        level.setBlock(railBase.above(2), fence, 3);
                        level.setBlock(railBase.above(3), lantern, 3);
                        level.setBlock(railBase.above(4), air, 3);
                    } else {
                        level.setBlock(railBase.above(2), air, 3);
                        level.setBlock(railBase.above(3), air, 3);
                    }
                }
            }

            if (i <= 4 || i >= len - 4 || isLamp) {
                for (int w : new int[]{-2, 0, 2}) {
                    BlockPos colPos = makeAxisPos(alongZ, p, curY, chosenCross + w);
                    int bottom = dropSupportPiling(level, colPos.getX(), curY, colPos.getZ(), darkLog, 40);
                    minY = Math.min(minY, bottom);
                }
            }

            minY = Math.min(minY, curY);
            maxY = Math.max(maxY, curY + 5);
        }

        // Bounds: [boundsMinX, boundsMaxX, boundsMinY, boundsMaxY, boundsMinZ, boundsMaxZ]
        int initMinX = alongZ ? (chosenCross - 3) : startP;
        int initMaxX = alongZ ? (chosenCross + 3) : endP;
        int initMinZ = alongZ ? startP : (chosenCross - 3);
        int initMaxZ = alongZ ? endP : (chosenCross + 3);
        int[] bounds = new int[]{initMinX, initMaxX, minY, maxY, initMinZ, initMaxZ};

        buildGroundedApproach2D(level, startP, bridgeStartY, chosenCross, -1, 22, alongZ, bounds);
        buildGroundedApproach2D(level, endP, bridgeEndY, chosenCross, 1, 22, alongZ, bounds);

        if (showFromSign) {
            placeGatewaySignpost(level, makeAxisPos(alongZ, startP, bridgeStartY + 2, chosenCross - 2),
                    bwdDir, toIsl.title, fwdDir, bounds);
        }
        if (showToSign) {
            placeGatewaySignpost(level, makeAxisPos(alongZ, endP, bridgeEndY + 2, chosenCross - 2),
                    fwdDir, fromIsl.title, bwdDir, bounds);
        }

        BlockPos railStartPos = BlockPos.ZERO;
        BlockPos railEndPos = BlockPos.ZERO;
        if (hasRail) {
            BridgeRailwayHelper.RailPlan railPlan = BridgeRailwayHelper.planStraightRailway(alongZ, startP, chosenCross, deckY);
            BridgeRailwayHelper.buildRailway(level, railPlan, bounds);
            railStartPos = railPlan.startStationPos();
            railEndPos = railPlan.endStationPos();
        }
        extinguishFireAroundBridge(level, bounds);

        return new FrameboundSavedData.GalleryBridgeSpan(
                pb.fromIdx, pb.toIdx,
                (startP + endP) / 2,
                bounds[0] - 1, bounds[1] + 1,
                bounds[2] - 2, bounds[3] + 3,
                bounds[4] - 1, bounds[5] + 1,
                startP, endP,
                alongZ, chosenCross, chosenCross,
                hasRail,
                railStartPos.getX(), railStartPos.getY(), railStartPos.getZ(),
                railEndPos.getX(), railEndPos.getY(), railEndPos.getZ()
        );
    }

    private static FrameboundSavedData.GalleryBridgeSpan buildDoglegBridge2D(
            ServerLevel level,
            PlannedBridge pb,
            FrameboundSavedData.GalleryIslandNode fromIsl,
            FrameboundSavedData.MemorySlotData fromSlot,
            FrameboundSavedData.GalleryIslandNode toIsl,
            FrameboundSavedData.MemorySlotData toSlot,
            boolean showFromSign,
            boolean showToSign
    ) {
        boolean alongZ = pb.alongZ;
        int startCross = pb.startCross;
        int endCross = pb.endCross;
        ResolvedLanding resolvedFrom = findBestLandingWithNearbyCross(level, fromIsl, fromSlot, startCross, true, alongZ);
        if (resolvedFrom != null) {
            startCross = resolvedFrom.cross();
        }
        LandingAnchor fromAnchor = resolvedFrom != null ? resolvedFrom.anchor() : null;

        ResolvedLanding resolvedTo = findBestLandingWithNearbyCross(level, toIsl, toSlot, endCross, false, alongZ);
        if (resolvedTo != null) {
            endCross = resolvedTo.cross();
        }
        LandingAnchor toAnchor = resolvedTo != null ? resolvedTo.anchor() : null;

        int fromCenterP = alongZ ? fromIsl.centerZ : fromIsl.centerX;
        int toCenterP = alongZ ? toIsl.centerZ : toIsl.centerX;
        int fallbackFromEdge = findExactOuterEdgePrimary(
                fromIsl.centerX, fromIsl.centerZ, fromIsl.rotation, fromSlot, startCross, true, alongZ, 0.5);
        int fallbackToEdge = findExactOuterEdgePrimary(
                toIsl.centerX, toIsl.centerZ, toIsl.rotation, toSlot, endCross, false, alongZ, 0.5);
        int startP = fromAnchor != null ? fromAnchor.primary
                : (fallbackFromEdge != Integer.MIN_VALUE ? fallbackFromEdge - 2 : fromCenterP + 8);
        int startY = fromAnchor != null ? fromAnchor.y : fromIsl.centerY - 1;
        int endP = toAnchor != null ? toAnchor.primary
                : (fallbackToEdge != Integer.MIN_VALUE ? fallbackToEdge + 2 : toCenterP - 8);
        int endY = toAnchor != null ? toAnchor.y : toIsl.centerY - 1;
        if (endP <= startP + 6) {
            startP = fromCenterP + 8;
            endP = toCenterP - 8;
        }
        int midP = (startP + endP) / 2;

        int l1 = Math.max(1, midP - startP);
        int l2 = Math.abs(endCross - startCross);
        int l3 = Math.max(1, endP - midP);
        int totalSteps = l1 + l2 + l3;
        boolean hasRail = totalSteps >= BridgeRailwayHelper.MIN_RAIL_BRIDGE_LEN && l1 >= 5 && l3 >= 5 && l2 >= 3;
        int maxClimb = Math.min(totalSteps, 24);
        int bridgeStartY = startY;
        int bridgeEndY = Mth.clamp(endY, startY - maxClimb, startY + maxClimb);
        int[] deckY = hasRail
                ? BridgeRailwayHelper.computeDoglegRailDeckY(bridgeStartY, bridgeEndY, l1, l2, l3)
                : computeBridgeYProfile(bridgeStartY, bridgeEndY, totalSteps);
        bridgeEndY = deckY[totalSteps];

        int crossDir = endCross >= startCross ? 1 : -1;
        Direction fwdDir = alongZ ? Direction.SOUTH : Direction.EAST;
        Direction bwdDir = fwdDir.getOpposite();
        Direction crossFwdDir = alongZ
                ? (crossDir > 0 ? Direction.EAST : Direction.WEST)
                : (crossDir > 0 ? Direction.SOUTH : Direction.NORTH);
        Direction crossBwdDir = crossFwdDir.getOpposite();

        BlockState plank = Blocks.OAK_PLANKS.defaultBlockState();
        BlockState log = Blocks.STRIPPED_OAK_LOG.defaultBlockState();
        BlockState darkLog = Blocks.STRIPPED_DARK_OAK_LOG.defaultBlockState();
        BlockState fence = Blocks.OAK_FENCE.defaultBlockState();
        BlockState lantern = Blocks.LANTERN.defaultBlockState();
        BlockState air = Blocks.AIR.defaultBlockState();

        int minY = Math.min(startY, endY);
        int maxY = Math.max(startY, endY) + 5;

        // Corner plazas first so legs & stairs sit cleanly at entry/exit of each turn
        int corner1Y = deckY[l1];
        int corner2Y = deckY[l1 + l2];
        buildCornerPlaza(level, alongZ, midP, corner1Y, startCross, plank, darkLog, air);
        if (l2 > 0) {
            buildCornerPlaza(level, alongZ, midP, corner2Y, endCross, plank, darkLog, air);
        }

        // Leg 1: startP -> midP at startCross
        for (int i = 0; i <= l1; i++) {
            int p = startP + i;
            int curY = deckY[i];
            boolean ascendFwd = (i + 1 <= totalSteps) && deckY[i + 1] > curY && i < l1;
            boolean ascendBwd = i > 0 && deckY[i - 1] > curY;
            boolean isGateway = (i == 0);
            boolean isLamp = !isGateway && i < l1 - 1 && (i % 6 == 0);
            boolean insidePlaza = (p >= midP - 2);
            buildBridgeSliceAlongAxis(level, alongZ, p, curY, startCross,
                    fwdDir, bwdDir, ascendFwd, ascendBwd,
                    isGateway, isLamp, insidePlaza, hasRail,
                    plank, log, darkLog, fence, lantern, air);
            if (i <= 4 || isLamp || i == l1) {
                for (int w : new int[]{-2, 0, 2}) {
                    BlockPos colPos = makeAxisPos(alongZ, p, curY, startCross + w);
                    minY = Math.min(minY, dropSupportPiling(level, colPos.getX(), curY, colPos.getZ(), darkLog, 40));
                }
            }
            minY = Math.min(minY, curY);
            maxY = Math.max(maxY, curY + 5);
        }

        // Cross Leg: startCross -> endCross at midP (runs perpendicular!)
        for (int j = 0; j <= l2; j++) {
            int stepIdx = l1 + j;
            int curC = startCross + crossDir * j;
            int curY = deckY[stepIdx];
            boolean ascendFwd = (j < l2) && (stepIdx + 1 <= totalSteps) && deckY[stepIdx + 1] > curY && j > 1 && j < l2 - 2;
            boolean ascendBwd = (j > 2) && deckY[stepIdx - 1] > curY && j < l2 - 1;
            boolean isLamp = (j >= 3 && j <= l2 - 3 && (j % 6 == 0));
            boolean insidePlaza = (Math.abs(curC - startCross) <= 2 || Math.abs(curC - endCross) <= 2);
            buildBridgeSliceAlongAxis(level, !alongZ, curC, curY, midP,
                    crossFwdDir, crossBwdDir, ascendFwd, ascendBwd,
                    false, isLamp, insidePlaza, hasRail,
                    plank, log, darkLog, fence, lantern, air);
            if (isLamp) {
                for (int w : new int[]{-2, 0, 2}) {
                    BlockPos colPos = makeAxisPos(!alongZ, curC, curY, midP + w);
                    minY = Math.min(minY, dropSupportPiling(level, colPos.getX(), curY, colPos.getZ(), darkLog, 40));
                }
            }
            minY = Math.min(minY, curY);
            maxY = Math.max(maxY, curY + 5);
        }

        // Leg 3: midP -> endP at endCross
        for (int k = 0; k <= l3; k++) {
            int stepIdx = l1 + l2 + k;
            int p = midP + k;
            int curY = deckY[stepIdx];
            boolean ascendFwd = (k < l3) && (stepIdx + 1 <= totalSteps) && deckY[stepIdx + 1] > curY && k >= 2;
            boolean ascendBwd = (k > 2) && deckY[stepIdx - 1] > curY;
            boolean isGateway = (k == l3);
            boolean isLamp = !isGateway && k >= 3 && (k % 6 == 0);
            boolean insidePlaza = (p <= midP + 2);
            buildBridgeSliceAlongAxis(level, alongZ, p, curY, endCross,
                    fwdDir, bwdDir, ascendFwd, ascendBwd,
                    isGateway, isLamp, insidePlaza, hasRail,
                    plank, log, darkLog, fence, lantern, air);
            if (k >= l3 - 4 || isLamp || k == 0) {
                for (int w : new int[]{-2, 0, 2}) {
                    BlockPos colPos = makeAxisPos(alongZ, p, curY, endCross + w);
                    minY = Math.min(minY, dropSupportPiling(level, colPos.getX(), curY, colPos.getZ(), darkLog, 40));
                }
            }
            minY = Math.min(minY, curY);
            maxY = Math.max(maxY, curY + 5);
        }

        // Add exterior corner railings & lanterns on the plazas leaving the entry/exit arms open
        dressCornerPlazaEdges(level, alongZ, midP, corner1Y, startCross, false, crossDir, fence, darkLog, lantern);
        if (l2 > 0) {
            dressCornerPlazaEdges(level, alongZ, midP, corner2Y, endCross, true, -crossDir, fence, darkLog, lantern);
        }

        int minC = Math.min(startCross, endCross) - 3;
        int maxC = Math.max(startCross, endCross) + 3;
        int[] bounds = new int[]{
                alongZ ? minC : startP,
                alongZ ? maxC : endP,
                minY,
                maxY,
                alongZ ? startP : minC,
                alongZ ? endP : maxC
        };

        buildGroundedApproach2D(level, startP, bridgeStartY, startCross, -1, 22, alongZ, bounds);
        buildGroundedApproach2D(level, endP, bridgeEndY, endCross, 1, 22, alongZ, bounds);

        if (showFromSign) {
            placeGatewaySignpost(level, makeAxisPos(alongZ, startP, bridgeStartY + 2, startCross - 2),
                    bwdDir, toIsl.title, fwdDir, bounds);
        }
        if (showToSign) {
            placeGatewaySignpost(level, makeAxisPos(alongZ, endP, bridgeEndY + 2, endCross - 2),
                    fwdDir, fromIsl.title, bwdDir, bounds);
        }

        BlockPos railStartPos = BlockPos.ZERO;
        BlockPos railEndPos = BlockPos.ZERO;
        if (hasRail) {
            BridgeRailwayHelper.RailPlan railPlan = BridgeRailwayHelper.planDoglegRailway(
                    alongZ, startP, midP, startCross, endCross, l1, l2, l3, deckY);
            BridgeRailwayHelper.buildRailway(level, railPlan, bounds);
            railStartPos = railPlan.startStationPos();
            railEndPos = railPlan.endStationPos();
        }
        extinguishFireAroundBridge(level, bounds);

        return new FrameboundSavedData.GalleryBridgeSpan(
                pb.fromIdx, pb.toIdx,
                midP,
                bounds[0] - 1, bounds[1] + 1,
                bounds[2] - 2, bounds[3] + 3,
                bounds[4] - 1, bounds[5] + 1,
                startP, endP,
                alongZ, startCross, endCross,
                hasRail,
                railStartPos.getX(), railStartPos.getY(), railStartPos.getZ(),
                railEndPos.getX(), railEndPos.getY(), railEndPos.getZ()
        );
    }

    private static void extinguishFireAroundBridge(ServerLevel level, int[] bounds) {
        if (level == null || bounds == null || bounds.length < 6) {
            return;
        }
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        BlockState air = Blocks.AIR.defaultBlockState();
        for (int x = bounds[0] - 1; x <= bounds[1] + 1; x++) {
            for (int z = bounds[4] - 1; z <= bounds[5] + 1; z++) {
                for (int y = bounds[2]; y <= bounds[3] + 1; y++) {
                    cursor.set(x, y, z);
                    BlockState state = level.getBlockState(cursor);
                    if (state.is(Blocks.FIRE) || state.is(Blocks.SOUL_FIRE)) {
                        level.setBlock(cursor, air, 3);
                    }
                }
            }
        }
    }

    private static void buildBridgeSliceAlongAxis(
            ServerLevel level,
            boolean alongZ,
            int primary,
            int curY,
            int cross,
            Direction fwdDir,
            Direction bwdDir,
            boolean ascendFwd,
            boolean ascendBwd,
            boolean isGateway,
            boolean isLamp,
            boolean skipRails,
            boolean skipStairsOnPlusOne,
            BlockState plank,
            BlockState log,
            BlockState darkLog,
            BlockState fence,
            BlockState lantern,
            BlockState air
    ) {
        BlockState stairFwd = Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, fwdDir);
        BlockState stairBwd = Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, bwdDir);
        for (int w = -1; w <= 1; w++) {
            BlockPos deckPos = makeAxisPos(alongZ, primary, curY, cross + w);
            level.setBlock(deckPos, (w == 0) ? plank : log, 3);
            boolean allowStairs = !skipStairsOnPlusOne || w != 1;
            if (allowStairs && ascendFwd && !ascendBwd) {
                level.setBlock(deckPos.above(), stairFwd, 3);
                for (int dy = 2; dy <= 5; dy++) {
                    level.setBlock(deckPos.above(dy), air, 3);
                }
            } else if (allowStairs && ascendBwd && !ascendFwd) {
                level.setBlock(deckPos.above(), stairBwd, 3);
                for (int dy = 2; dy <= 5; dy++) {
                    level.setBlock(deckPos.above(dy), air, 3);
                }
            } else {
                for (int dy = 1; dy <= 5; dy++) {
                    level.setBlock(deckPos.above(dy), air, 3);
                }
            }
        }
        if (skipRails) {
            return;
        }
        for (int side : new int[]{-2, 2}) {
            BlockPos railBase = makeAxisPos(alongZ, primary, curY, cross + side);
            level.setBlock(railBase, isGateway ? darkLog : log, 3);
            if (isGateway) {
                level.setBlock(railBase.above(1), darkLog, 3);
                level.setBlock(railBase.above(2), darkLog, 3);
                level.setBlock(railBase.above(3), lantern, 3);
                level.setBlock(railBase.above(4), air, 3);
            } else {
                level.setBlock(railBase.above(1), fence, 3);
                if (isLamp) {
                    level.setBlock(railBase.above(2), fence, 3);
                    level.setBlock(railBase.above(3), lantern, 3);
                    level.setBlock(railBase.above(4), air, 3);
                } else {
                    level.setBlock(railBase.above(2), air, 3);
                    level.setBlock(railBase.above(3), air, 3);
                }
            }
        }
    }

    private static void buildCornerPlaza(
            ServerLevel level,
            boolean alongZ,
            int midP,
            int curY,
            int crossCenter,
            BlockState plank,
            BlockState darkLog,
            BlockState air
    ) {
        for (int dp = -2; dp <= 2; dp++) {
            for (int dc = -2; dc <= 2; dc++) {
                boolean rim = (Math.abs(dp) == 2 || Math.abs(dc) == 2);
                BlockPos pos = makeAxisPos(alongZ, midP + dp, curY, crossCenter + dc);
                level.setBlock(pos, rim ? darkLog : plank, 3);
                for (int dy = 1; dy <= 5; dy++) {
                    level.setBlock(pos.above(dy), air, 3);
                }
            }
        }
    }

    private static void dressCornerPlazaEdges(
            ServerLevel level,
            boolean alongZ,
            int midP,
            int curY,
            int crossCenter,
            boolean openTowardFwdP,
            int openCrossDir,
            BlockState fence,
            BlockState darkLog,
            BlockState lantern
    ) {
        for (int dp = -2; dp <= 2; dp++) {
            for (int dc = -2; dc <= 2; dc++) {
                boolean onEdgeP = Math.abs(dp) == 2;
                boolean onEdgeC = Math.abs(dc) == 2;
                if (!onEdgeP && !onEdgeC) {
                    continue;
                }
                if (onEdgeP && Math.abs(dc) <= 1) {
                    if ((openTowardFwdP && dp == 2) || (!openTowardFwdP && dp == -2)) {
                        continue;
                    }
                }
                if (onEdgeC && Math.abs(dp) <= 1) {
                    if ((openCrossDir > 0 && dc == 2) || (openCrossDir < 0 && dc == -2)) {
                        continue;
                    }
                }
                BlockPos pos = makeAxisPos(alongZ, midP + dp, curY, crossCenter + dc);
                boolean cornerPost = (onEdgeP && onEdgeC);
                if (cornerPost) {
                    level.setBlock(pos.above(1), darkLog, 3);
                    level.setBlock(pos.above(2), fence, 3);
                    level.setBlock(pos.above(3), lantern, 3);
                } else {
                    level.setBlock(pos.above(1), fence, 3);
                }
            }
        }
    }

    private static void placeGatewaySignpost(
            ServerLevel level,
            BlockPos pillarEyePos,
            Direction signFacing,
            String targetTitle,
            Direction bridgeDir,
            int[] bounds
    ) {
        BlockPos signPos = pillarEyePos.relative(signFacing);
        if (!level.getBlockState(pillarEyePos).isSolid()) {
            return;
        }
        BlockState signState = Blocks.OAK_WALL_SIGN.defaultBlockState().setValue(WallSignBlock.FACING, signFacing);
        level.setBlock(signPos, signState, 3);
        bounds[0] = Math.min(bounds[0], signPos.getX());
        bounds[1] = Math.max(bounds[1], signPos.getX());
        bounds[2] = Math.min(bounds[2], signPos.getY() - 1);
        bounds[3] = Math.max(bounds[3], signPos.getY() + 1);
        bounds[4] = Math.min(bounds[4], signPos.getZ());
        bounds[5] = Math.max(bounds[5], signPos.getZ());

        BlockEntity be = level.getBlockEntity(signPos);
        if (be instanceof SignBlockEntity sign) {
            String[] lines = splitSignTitle(targetTitle);
            String dirKey = switch (bridgeDir) {
                case EAST -> "sign.framebound.dir_east";
                case WEST -> "sign.framebound.dir_west";
                case NORTH -> "sign.framebound.dir_north";
                default -> "sign.framebound.dir_south";
            };
            SignText text = sign.getFrontText()
                    .setHasGlowingText(true)
                    .setColor(DyeColor.WHITE)
                    .setMessage(0, Component.translatable("sign.framebound.branch_header"))
                    .setMessage(1, Component.literal(lines[0]))
                    .setMessage(2, Component.literal(lines[1]))
                    .setMessage(3, Component.translatable(dirKey));
            sign.setText(text, true);
            sign.setWaxed(true);
            sign.setChanged();
            level.sendBlockUpdated(signPos, signState, signState, 3);
        }
    }

    private static BlockPos makeAxisPos(boolean alongZ, int primary, int y, int cross) {
        return alongZ ? new BlockPos(cross, y, primary) : new BlockPos(primary, y, cross);
    }

    public static int findExactOuterEdgePrimary(
            int islandCenterX,
            int islandCenterZ,
            Rotation rotation,
            FrameboundSavedData.MemorySlotData slot,
            int crossCoord,
            boolean positivePrimary,
            boolean alongZ,
            double minSigned
    ) {
        int maxSearch = Math.max(slot.maxRange, slot.coreRadius) + 24;
        int centerP = alongZ ? islandCenterZ : islandCenterX;
        if (positivePrimary) {
            for (int dp = maxSearch; dp >= -maxSearch; dp--) {
                int candP = centerP + dp;
                if (isInsideSlotMargin(islandCenterX, islandCenterZ, rotation, slot, candP, crossCoord, alongZ, minSigned)) {
                    return candP;
                }
            }
        } else {
            for (int dp = -maxSearch; dp <= maxSearch; dp++) {
                int candP = centerP + dp;
                if (isInsideSlotMargin(islandCenterX, islandCenterZ, rotation, slot, candP, crossCoord, alongZ, minSigned)) {
                    return candP;
                }
            }
        }
        return Integer.MIN_VALUE;
    }

    private static boolean isInsideSlotMargin(
            int islandCenterX,
            int islandCenterZ,
            Rotation rotation,
            FrameboundSavedData.MemorySlotData slot,
            int primary,
            int cross,
            boolean alongZ,
            double minSigned
    ) {
        int dx = alongZ ? (cross - islandCenterX) : (primary - islandCenterX);
        int dz = alongZ ? (primary - islandCenterZ) : (cross - islandCenterZ);
        int[] srcDelta = unrotateOffset(dx, dz, rotation);
        double signed = MemorySnapshotBuilder.signedDistanceInside(
                srcDelta[0], srcDelta[1], slot.yaw, slot.pitch,
                slot.maxRange, slot.coreRadius, slot.horizontalAngle
        );
        return signed >= minSigned;
    }

    private static boolean isInsideIslandMargin(
            FrameboundSavedData.GalleryIslandNode isl,
            FrameboundSavedData.MemorySlotData slot,
            int primary,
            int cross,
            boolean alongZ,
            double minSigned
    ) {
        return isInsideSlotMargin(isl.centerX, isl.centerZ, isl.rotation, slot, primary, cross, alongZ, minSigned);
    }

    private record ResolvedLanding(int cross, LandingAnchor anchor) {
    }

    private static ResolvedLanding findBestLandingWithNearbyCross(
            ServerLevel level,
            FrameboundSavedData.GalleryIslandNode isl,
            FrameboundSavedData.MemorySlotData slot,
            int baseCross,
            boolean scanPositivePrimary,
            boolean alongZ
    ) {
        int minPreferredY = Math.max(level.getMinBuildHeight() + 16, isl.centerY - 18);
        LandingAnchor centerWater = null;
        int centerCross = baseCross;

        for (int offset : new int[]{0, -2, 2, -4, 4, -6, 6, -8, 8}) {
            int cross = baseCross + offset;
            LandingAnchor hit = findGroundedLanding2D(level, isl, slot, cross, scanPositivePrimary, alongZ);
            if (hit == null) {
                continue;
            }
            if (hit.drySolid && hit.y >= minPreferredY) {
                if (centerWater != null && hit.y < centerWater.y - 4) {
                    return new ResolvedLanding(centerCross, centerWater);
                }
                return new ResolvedLanding(cross, hit);
            }
            if (!hit.drySolid && centerWater == null && hit.y >= minPreferredY) {
                centerWater = hit;
                centerCross = cross;
            }
        }
        if (centerWater != null) {
            return new ResolvedLanding(centerCross, centerWater);
        }
        for (int offset : new int[]{0, -2, 2, -4, 4, -6, 6, -8, 8}) {
            int cross = baseCross + offset;
            LandingAnchor hit = findGroundedLanding2D(level, isl, slot, cross, scanPositivePrimary, alongZ);
            if (hit != null) {
                return new ResolvedLanding(cross, hit);
            }
        }
        return null;
    }

    private static LandingAnchor findGroundedLanding2D(
            ServerLevel level,
            FrameboundSavedData.GalleryIslandNode isl,
            FrameboundSavedData.MemorySlotData slot,
            int crossCoord,
            boolean scanPositivePrimary,
            boolean alongZ
    ) {
        int dir = scanPositivePrimary ? 1 : -1;
        int outerEdgeP = findExactOuterEdgePrimary(
                isl.centerX, isl.centerZ, isl.rotation, slot, crossCoord, scanPositivePrimary, alongZ, 0.5
        );
        if (outerEdgeP == Integer.MIN_VALUE) {
            return null;
        }
        int oppEdgeP = findExactOuterEdgePrimary(
                isl.centerX, isl.centerZ, isl.rotation, slot, crossCoord, !scanPositivePrimary, alongZ, 0.5
        );

        int minAllowedY = Math.max(level.getMinBuildHeight() + 16, isl.centerY - 24);
        LandingAnchor firstDry = null;
        LandingAnchor firstWater = null;

        // Pass 1: stay strictly on the outer boundary (1..10 blocks inward from outer rim)
        for (int inward = 1; inward <= 10; inward++) {
            int wp = outerEdgeP - dir * inward;
            if (oppEdgeP != Integer.MIN_VALUE) {
                if ((scanPositivePrimary && wp <= oppEdgeP + 3) || (!scanPositivePrimary && wp >= oppEdgeP - 3)) {
                    break;
                }
            }
            if (!isInsideIslandMargin(isl, slot, wp, crossCoord, alongZ, 1.0)) {
                continue;
            }
            SurfaceHit hit = probeWalkwaySurface2D(level, wp, crossCoord, isl.centerY, alongZ);
            if (hit == null || hit.y < minAllowedY) {
                continue;
            }
            if (hit.drySolid) {
                if (firstWater != null && hit.y < firstWater.y - 4) {
                    continue;
                }
                firstDry = new LandingAnchor(wp, hit.y, true, inward);
                break;
            } else if (firstWater == null) {
                firstWater = new LandingAnchor(wp, hit.y + 1, false, inward);
            }
        }

        if (firstDry != null) {
            return firstDry;
        }
        if (firstWater != null) {
            return firstWater;
        }

        // Pass 2: deeper fallback (11..24 blocks inward) if outer cliff/water lip was barren
        for (int inward = 11; inward <= 24; inward++) {
            int wp = outerEdgeP - dir * inward;
            if (oppEdgeP != Integer.MIN_VALUE) {
                if ((scanPositivePrimary && wp <= oppEdgeP + 3) || (!scanPositivePrimary && wp >= oppEdgeP - 3)) {
                    break;
                }
            }
            if (!isInsideIslandMargin(isl, slot, wp, crossCoord, alongZ, 1.0)) {
                continue;
            }
            SurfaceHit hit = probeWalkwaySurface2D(level, wp, crossCoord, isl.centerY, alongZ);
            if (hit == null || hit.y < minAllowedY) {
                continue;
            }
            if (hit.drySolid) {
                if (firstWater != null && hit.y < firstWater.y - 4) {
                    continue;
                }
                return new LandingAnchor(wp, hit.y, true, inward);
            } else if (firstWater == null) {
                firstWater = new LandingAnchor(wp, hit.y + 1, false, inward);
            }
        }

        if (firstWater != null) {
            return firstWater;
        }
        return new LandingAnchor(outerEdgeP - dir * 2, isl.centerY - 1, false, 2);
    }

    private static SurfaceHit probeWalkwaySurface2D(
            ServerLevel level,
            int primary,
            int crossCenter,
            int hintY,
            boolean alongZ
    ) {
        List<SurfaceHit> hits = new ArrayList<>(3);
        SurfaceHit centerHit = null;
        for (int w = -1; w <= 1; w++) {
            int wx = alongZ ? (crossCenter + w) : primary;
            int wz = alongZ ? primary : (crossCenter + w);
            SurfaceHit hit = probeColumnSurface(level, wx, wz, hintY);
            if (hit != null) {
                hits.add(hit);
                if (w == 0) {
                    centerHit = hit;
                }
            }
        }
        if (hits.isEmpty()) {
            return null;
        }
        if (hits.size() == 1) {
            return hits.get(0);
        }
        hits.sort(Comparator.comparingInt(h -> h.y));
        SurfaceHit median = hits.get(hits.size() / 2);
        int dryCount = 0;
        for (SurfaceHit h : hits) {
            if (h.drySolid) {
                dryCount++;
            }
        }
        boolean dry = dryCount >= 2 || (centerHit != null && centerHit.drySolid && Math.abs(centerHit.y - median.y) <= 1);
        return new SurfaceHit(median.y, dry);
    }

    private static SurfaceHit probeColumnSurface(ServerLevel level, int x, int z, int hintY) {
        int absMin = level.getMinBuildHeight() + 2;
        int absMax = level.getMaxBuildHeight() - 4;
        LevelChunk chunk = level.getChunk(x >> 4, z >> 4);
        int worldTop = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15);
        if (worldTop <= absMin) {
            return null;
        }

        int startY = Math.min(absMax, Math.max(worldTop, hintY + 8));
        int minScanY = Math.max(absMin, hintY - 32);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        SurfaceHit topHit = null;
        boolean topIsBedrock = false;

        // First-hit sky-down scan: stops immediately at the true terrain/water surface and never pierces into underground caves
        for (int y = startY; y >= minScanY; y--) {
            pos.set(x, y, z);
            BlockState state = chunk.getBlockState(pos);
            if (state.isAir() || isSurfaceSkipBlock(state)) {
                continue;
            }
            if (!state.getFluidState().isEmpty()) {
                topHit = new SurfaceHit(y, false);
                break;
            }
            if (!state.getCollisionShape(level, pos).isEmpty()) {
                topHit = new SurfaceHit(y, true);
                topIsBedrock = state.is(Blocks.BEDROCK);
                break;
            }
        }

        // Only if the sky-hit terrain sits high overhead (e.g. a deep cave or Nether snapshot with a thick ceiling),
        // search a tight headroom-checked window near hintY for the cave floor.
        if (topHit != null && topHit.y > hintY + 12 && (topIsBedrock || topHit.y > hintY + 24)) {
            SurfaceHit caveFloor = scanLocalCaveFloor(
                    level, chunk, x, z,
                    Math.max(absMin, hintY - 24),
                    Math.min(absMax, hintY + 18),
                    hintY
            );
            if (caveFloor != null) {
                return caveFloor;
            }
            if (topIsBedrock) {
                return null;
            }
        }
        return topHit;
    }

    private static SurfaceHit scanLocalCaveFloor(
            ServerLevel level,
            LevelChunk chunk,
            int x,
            int z,
            int minY,
            int maxY,
            int hintY
    ) {
        SurfaceHit best = null;
        double bestScore = Double.MAX_VALUE;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int y = maxY; y >= minY; y--) {
            pos.set(x, y, z);
            BlockState state = chunk.getBlockState(pos);
            if (state.isAir() || isSurfaceSkipBlock(state)) {
                continue;
            }
            boolean isFluid = !state.getFluidState().isEmpty();
            boolean isSolid = !isFluid && !state.getCollisionShape(level, pos).isEmpty();
            if (!isFluid && !isSolid) {
                continue;
            }

            pos.set(x, y + 1, z);
            BlockState above1 = chunk.getBlockState(pos);
            pos.set(x, y + 2, z);
            BlockState above2 = chunk.getBlockState(pos);
            if (!isClearForHeadroom(above1) || !isClearForHeadroom(above2)) {
                continue;
            }

            double score = Math.abs(y - hintY) + (isFluid ? 6.0 : 0.0);
            if (score < bestScore) {
                bestScore = score;
                best = new SurfaceHit(y, isSolid);
            }
        }
        return best;
    }

    private static boolean isFoliageOrDecor(BlockState state) {
        return state.isAir()
                || state.getBlock() instanceof StainedGlassBlock
                || state.getBlock() instanceof LanternBlock
                || state.getBlock() instanceof EndRodBlock
                || state.is(BlockTags.LEAVES)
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
                || state.is(Blocks.SUGAR_CANE)
                || state.is(Blocks.KELP)
                || state.is(Blocks.KELP_PLANT)
                || state.is(Blocks.SEAGRASS)
                || state.is(Blocks.TALL_SEAGRASS);
    }

    private static boolean isSurfaceSkipBlock(BlockState state) {
        return isFoliageOrDecor(state) || state.is(BlockTags.LOGS);
    }

    private static boolean isClearForHeadroom(BlockState state) {
        return state.getFluidState().isEmpty() && isFoliageOrDecor(state);
    }

    private static void buildGroundedApproach2D(
            ServerLevel level,
            int gatewayP,
            int gatewayY,
            int crossCoord,
            int dirP,
            int maxSteps,
            boolean alongZ,
            int[] bounds
    ) {
        Direction stepForwardDir = alongZ
                ? (dirP > 0 ? Direction.SOUTH : Direction.NORTH)
                : (dirP > 0 ? Direction.EAST : Direction.WEST);
        Direction backTowardBridgeDir = stepForwardDir.getOpposite();
        BlockState plank = Blocks.OAK_PLANKS.defaultBlockState();
        BlockState log = Blocks.STRIPPED_OAK_LOG.defaultBlockState();
        BlockState darkLog = Blocks.STRIPPED_DARK_OAK_LOG.defaultBlockState();
        BlockState fence = Blocks.OAK_FENCE.defaultBlockState();
        BlockState stairForward = Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, stepForwardDir);
        BlockState stairBack = Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, backTowardBridgeDir);
        BlockState slabBottom = Blocks.OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM);
        BlockState air = Blocks.AIR.defaultBlockState();

        int minRampY = Math.max(level.getMinBuildHeight() + 16, gatewayY - 12);
        int rampY = gatewayY;
        for (int step = 1; step <= maxSteps; step++) {
            int p = gatewayP + dirP * step;
            updateHorizontalBounds(bounds, alongZ, p, crossCoord - 2);
            updateHorizontalBounds(bounds, alongZ, p, crossCoord + 2);

            SurfaceHit hit = probeWalkwaySurface2D(level, p, crossCoord, rampY, alongZ);
            if (hit == null) {
                if (step > 1) {
                    for (int w = -1; w <= 1; w++) {
                        level.setBlock(makeAxisPos(alongZ, p - dirP, rampY + 1, crossCoord + w), fence, 3);
                    }
                }
                break;
            }

            if (!hit.drySolid) {
                int pierY = hit.y + 1;
                if (Math.abs(pierY - rampY) <= 1) {
                    for (int w = -1; w <= 1; w++) {
                        BlockPos pierPos = makeAxisPos(alongZ, p, pierY, crossCoord + w);
                        level.setBlock(pierPos, (w == 0) ? plank : log, 3);
                        for (int dy = 1; dy <= 4; dy++) {
                            level.setBlock(pierPos.above(dy), air, 3);
                        }
                    }
                    for (int side : new int[]{-2, 2}) {
                        BlockPos sideBase = makeAxisPos(alongZ, p, pierY, crossCoord + side);
                        level.setBlock(sideBase, log, 3);
                        level.setBlock(sideBase.above(), fence, 3);
                    }
                    for (int w : new int[]{-2, 0, 2}) {
                        BlockPos colPos = makeAxisPos(alongZ, p, pierY, crossCoord + w);
                        int bottom = dropSupportPiling(level, colPos.getX(), pierY, colPos.getZ(), darkLog, 20);
                        bounds[2] = Math.min(bounds[2], bottom);
                    }
                    int lipP = p + dirP;
                    updateHorizontalBounds(bounds, alongZ, lipP, crossCoord - 1);
                    updateHorizontalBounds(bounds, alongZ, lipP, crossCoord + 1);
                    for (int w = -1; w <= 1; w++) {
                        BlockPos lipPos = makeAxisPos(alongZ, lipP, pierY, crossCoord + w);
                        if (level.getBlockState(lipPos).isAir()) {
                            level.setBlock(lipPos, slabBottom, 3);
                        }
                        for (int dy = 1; dy <= 4; dy++) {
                            level.setBlock(lipPos.above(dy), air, 3);
                        }
                    }
                    bounds[2] = Math.min(bounds[2], pierY);
                    bounds[3] = Math.max(bounds[3], pierY + 4);
                    break;
                }
            }

            int targetY = hit.drySolid ? hit.y : hit.y + 1;

            if (hit.drySolid && Math.abs(targetY - rampY) <= 1) {
                for (int w = -1; w <= 1; w++) {
                    BlockPos groundPos = makeAxisPos(alongZ, p, targetY, crossCoord + w);
                    if (level.getBlockState(groundPos).isAir()) {
                        level.setBlock(groundPos, (w == 0) ? plank : log, 3);
                    }
                    if (targetY == rampY - 1) {
                        level.setBlock(groundPos.above(), slabBottom, 3);
                        for (int dy = 2; dy <= 4; dy++) {
                            level.setBlock(groundPos.above(dy), air, 3);
                        }
                    } else {
                        for (int dy = 1; dy <= 4; dy++) {
                            level.setBlock(groundPos.above(dy), air, 3);
                        }
                    }
                }
                for (int extra = 1; extra <= 2; extra++) {
                    int cp = p + dirP * extra;
                    updateHorizontalBounds(bounds, alongZ, cp, crossCoord);
                    for (int w = -1; w <= 1; w++) {
                        for (int dy = 1; dy <= 4; dy++) {
                            BlockPos clearPos = makeAxisPos(alongZ, cp, targetY + dy, crossCoord + w);
                            if (!level.getBlockState(clearPos).isAir()) {
                                level.setBlock(clearPos, air, 3);
                            }
                        }
                    }
                }
                bounds[2] = Math.min(bounds[2], targetY);
                bounds[3] = Math.max(bounds[3], targetY + 4);
                break;
            }

            if (targetY < rampY) {
                if (rampY <= minRampY) {
                    if (step > 1) {
                        for (int w = -1; w <= 1; w++) {
                            level.setBlock(makeAxisPos(alongZ, p - dirP, rampY + 1, crossCoord + w), fence, 3);
                        }
                    }
                    break;
                }
                rampY = rampY - 1;
                for (int w = -1; w <= 1; w++) {
                    BlockPos deckPos = makeAxisPos(alongZ, p, rampY, crossCoord + w);
                    level.setBlock(deckPos, (w == 0) ? plank : log, 3);
                    level.setBlock(deckPos.above(), stairBack, 3);
                    for (int dy = 2; dy <= 5; dy++) {
                        level.setBlock(deckPos.above(dy), air, 3);
                    }
                }
                for (int side : new int[]{-2, 2}) {
                    BlockPos sideBase = makeAxisPos(alongZ, p, rampY, crossCoord + side);
                    level.setBlock(sideBase, log, 3);
                    level.setBlock(sideBase.above(), fence, 3);
                    level.setBlock(sideBase.above(2), air, 3);
                }
                for (int w : new int[]{-2, 0, 2}) {
                    BlockPos colPos = makeAxisPos(alongZ, p, rampY, crossCoord + w);
                    int bottom = dropSupportPiling(level, colPos.getX(), rampY, colPos.getZ(), darkLog, 36);
                    bounds[2] = Math.min(bounds[2], bottom);
                }
                bounds[2] = Math.min(bounds[2], rampY);
                bounds[3] = Math.max(bounds[3], rampY + 5);
            } else if (targetY > rampY) {
                int nextY = rampY + 1;
                for (int w = -1; w <= 1; w++) {
                    BlockPos supportPos = makeAxisPos(alongZ, p, rampY, crossCoord + w);
                    if (level.getBlockState(supportPos).isAir()) {
                        level.setBlock(supportPos, (w == 0) ? plank : log, 3);
                    }
                    BlockPos stairPos = makeAxisPos(alongZ, p, nextY, crossCoord + w);
                    level.setBlock(stairPos, stairForward, 3);
                    for (int dy = 1; dy <= 4; dy++) {
                        level.setBlock(stairPos.above(dy), air, 3);
                    }
                }
                for (int side : new int[]{-2, 2}) {
                    BlockPos sideBase = makeAxisPos(alongZ, p, nextY, crossCoord + side);
                    if (level.getBlockState(sideBase).isAir()) {
                        level.setBlock(sideBase, log, 3);
                        level.setBlock(sideBase.above(), fence, 3);
                    }
                }
                rampY = nextY;
                bounds[2] = Math.min(bounds[2], rampY - 1);
                bounds[3] = Math.max(bounds[3], rampY + 4);
            } else {
                for (int w = -1; w <= 1; w++) {
                    BlockPos deckPos = makeAxisPos(alongZ, p, rampY, crossCoord + w);
                    level.setBlock(deckPos, (w == 0) ? plank : log, 3);
                    for (int dy = 1; dy <= 4; dy++) {
                        level.setBlock(deckPos.above(dy), air, 3);
                    }
                }
                for (int side : new int[]{-2, 2}) {
                    BlockPos sideBase = makeAxisPos(alongZ, p, rampY, crossCoord + side);
                    level.setBlock(sideBase, log, 3);
                    level.setBlock(sideBase.above(), fence, 3);
                }
                bounds[2] = Math.min(bounds[2], rampY);
                bounds[3] = Math.max(bounds[3], rampY + 4);
            }
        }
    }

    private static void updateHorizontalBounds(int[] bounds, boolean alongZ, int primary, int cross) {
        int x = alongZ ? cross : primary;
        int z = alongZ ? primary : cross;
        bounds[0] = Math.min(bounds[0], x);
        bounds[1] = Math.max(bounds[1], x);
        bounds[4] = Math.min(bounds[4], z);
        bounds[5] = Math.max(bounds[5], z);
    }

    private static int dropSupportPiling(
            ServerLevel level,
            int x,
            int deckY,
            int z,
            BlockState logState,
            int maxDepth
    ) {
        int hitY = Integer.MIN_VALUE;
        for (int d = 1; d <= maxDepth; d++) {
            BlockPos p = new BlockPos(x, deckY - d, z);
            BlockState s = level.getBlockState(p);
            if (!s.isAir() && !isFoliageOrDecor(s) && s.getFluidState().isEmpty() && !s.getCollisionShape(level, p).isEmpty()) {
                hitY = deckY - d;
                break;
            }
        }
        if (hitY == Integer.MIN_VALUE) {
            return deckY;
        }
        for (int y = deckY - 1; y > hitY; y--) {
            BlockPos p = new BlockPos(x, y, z);
            BlockState s = level.getBlockState(p);
            if (s.isAir() || !s.getFluidState().isEmpty() || isFoliageOrDecor(s)) {
                level.setBlock(p, logState, 3);
            }
        }
        return hitY;
    }

    public static void copyIslandChunk(
            MinecraftServer server,
            ServerLevel memoryLevel,
            HolderLookup.Provider registries,
            FrameboundSavedData.MemorySlotData srcSlot,
            FrameboundSavedData.GalleryIslandNode island,
            int dstChunkX,
            int dstChunkZ
    ) {
        copyIslandChunk(server, memoryLevel, registries, srcSlot, island, dstChunkX, dstChunkZ, List.of());
    }

    @SuppressWarnings("unchecked")
    public static void copyIslandChunk(
            MinecraftServer server,
            ServerLevel memoryLevel,
            HolderLookup.Provider registries,
            FrameboundSavedData.MemorySlotData srcSlot,
            FrameboundSavedData.GalleryIslandNode island,
            int dstChunkX,
            int dstChunkZ,
            List<FrameboundSavedData.GalleryBridgeSpan> protectBridges
    ) {
        LevelChunk dstChunk = memoryLevel.getChunk(dstChunkX, dstChunkZ);
        ThreadedLevelLightEngine lightEngine = memoryLevel.getChunkSource().getLightEngine();

        Map<Long, LevelChunk> srcChunkCache = new HashMap<>();
        List<int[]> deferredBlockEntities = new ArrayList<>();
        MemoryEdgeDecorator.EdgePalette shellPalette = null;

        int minMemY = memoryLevel.getMinBuildHeight();
        int maxMemY = memoryLevel.getMaxBuildHeight() - 1;
        int rimPad = srcSlot.edgeStyle.hasPhysicalRim() ? MemorySnapshotBuilder.RIM_WIDTH + 1 : 2;
        int yDelta = island.centerY - srcSlot.centerY;

        int dstBaseX = dstChunkX << 4;
        int dstBaseZ = dstChunkZ << 4;

        for (int lx = 0; lx < 16; lx++) {
            int wx = dstBaseX + lx;
            int rx = wx - island.centerX;
            for (int lz = 0; lz < 16; lz++) {
                int wz = dstBaseZ + lz;
                int rz = wz - island.centerZ;
                boolean colNearBridge = isColumnProtectedByBridges(wx, wz, protectBridges, 1);

                int[] sDelta = unrotateOffset(rx, rz, island.rotation);
                double signed = MemorySnapshotBuilder.signedDistanceInside(
                        sDelta[0], sDelta[1], srcSlot.yaw, srcSlot.pitch,
                        srcSlot.maxRange, srcSlot.coreRadius, srcSlot.horizontalAngle
                );
                if (signed < -rimPad) {
                    continue;
                }

                int srcX = srcSlot.centerX + sDelta[0];
                int srcZ = srcSlot.centerZ + sDelta[1];
                int scx = srcX >> 4;
                int scz = srcZ >> 4;
                LevelChunk srcChunk = srcChunkCache.computeIfAbsent(ChunkPos.asLong(scx, scz),
                        k -> memoryLevel.getChunk(scx, scz));
                int sxLocal = srcX & 15;
                int szLocal = srcZ & 15;

                int minSecIdx = 0;
                int maxSecIdx = srcChunk.getSections().length - 1;
                if (yDelta == 0) {
                    for (int secIdx = minSecIdx; secIdx <= maxSecIdx && secIdx < dstChunk.getSections().length; secIdx++) {
                        LevelChunkSection srcSec = srcChunk.getSection(secIdx);
                        LevelChunkSection dstSec = dstChunk.getSection(secIdx);
                        if (srcSec.hasOnlyAir()) {
                            if (dstSec.getBiomes() instanceof PalettedContainer<?> raw) {
                                PalettedContainer<Holder<Biome>> container = (PalettedContainer<Holder<Biome>>) raw;
                                for (int qy = 0; qy < 4; qy++) {
                                    Holder<Biome> biome = srcSec.getNoiseBiome(sxLocal >> 2, qy, szLocal >> 2);
                                    container.set(lx >> 2, qy, lz >> 2, biome);
                                }
                            }
                            continue;
                        }
                        boolean wasEmpty = dstSec.hasOnlyAir();
                        boolean copiedAny = false;
                        int secBaseY = dstChunk.getSectionYFromSectionIndex(secIdx) << 4;

                        for (int ly = 0; ly < 16; ly++) {
                            int targetY = secBaseY + ly;
                            if (colNearBridge && isBlockProtectedByBridges(wx, targetY, wz, protectBridges, 1)) {
                                continue;
                            }
                            BlockState state = srcSec.getBlockState(sxLocal, ly, szLocal);
                            if (state.isAir()) {
                                continue;
                            }
                            BlockState rotated = safeRotate(state, island.rotation);
                            dstSec.setBlockState(lx, ly, lz, rotated, false);
                            copiedAny = true;
                            if (rotated.hasBlockEntity()) {
                                deferredBlockEntities.add(new int[]{srcX, targetY, srcZ, wx, targetY, wz});
                            }
                        }

                        if (copiedAny && wasEmpty && !dstSec.hasOnlyAir()) {
                            lightEngine.updateSectionStatus(
                                    SectionPos.of(dstChunk.getPos(), dstChunk.getSectionYFromSectionIndex(secIdx)),
                                    false
                            );
                        }
                        if (dstSec.getBiomes() instanceof PalettedContainer<?> raw) {
                            PalettedContainer<Holder<Biome>> container = (PalettedContainer<Holder<Biome>>) raw;
                            for (int qy = 0; qy < 4; qy++) {
                                Holder<Biome> biome = srcSec.getNoiseBiome(sxLocal >> 2, qy, szLocal >> 2);
                                container.set(lx >> 2, qy, lz >> 2, biome);
                            }
                        }
                    }
                } else {
                    int scanMinY = (srcSlot.minY < srcSlot.maxY) ? Math.max(minMemY, srcSlot.minY - 4) : minMemY;
                    int scanMaxY = (srcSlot.minY < srcSlot.maxY) ? Math.min(maxMemY, srcSlot.maxY + 8) : maxMemY;
                    for (int sy = scanMinY; sy <= scanMaxY; sy++) {
                        int ty = sy + yDelta;
                        if (ty < minMemY || ty > maxMemY) {
                            continue;
                        }
                        if (colNearBridge && isBlockProtectedByBridges(wx, ty, wz, protectBridges, 1)) {
                            continue;
                        }
                        int srcSecIdx = srcChunk.getSectionIndex(sy);
                        if (srcSecIdx < 0 || srcSecIdx >= srcChunk.getSections().length) {
                            continue;
                        }
                        BlockState state = srcChunk.getSection(srcSecIdx).getBlockState(sxLocal, sy & 15, szLocal);
                        if (state.isAir()) {
                            continue;
                        }
                        int dstSecIdx = dstChunk.getSectionIndex(ty);
                        if (dstSecIdx < 0 || dstSecIdx >= dstChunk.getSections().length) {
                            continue;
                        }
                        LevelChunkSection dstSec = dstChunk.getSection(dstSecIdx);
                        boolean wasEmpty = dstSec.hasOnlyAir();
                        BlockState rotated = safeRotate(state, island.rotation);
                        dstSec.setBlockState(lx, ty & 15, lz, rotated, false);
                        if (wasEmpty && !dstSec.hasOnlyAir()) {
                            lightEngine.updateSectionStatus(
                                    SectionPos.of(dstChunk.getPos(), dstChunk.getSectionYFromSectionIndex(dstSecIdx)),
                                    false
                            );
                        }
                        if (dstSec.getBiomes() instanceof PalettedContainer<?> raw) {
                            PalettedContainer<Holder<Biome>> container = (PalettedContainer<Holder<Biome>>) raw;
                            Holder<Biome> biome = srcChunk.getSection(srcSecIdx)
                                    .getNoiseBiome(sxLocal >> 2, (sy & 15) >> 2, szLocal >> 2);
                            container.set(lx >> 2, (ty & 15) >> 2, lz >> 2, biome);
                        }
                        if (rotated.hasBlockEntity()) {
                            deferredBlockEntities.add(new int[]{srcX, sy, srcZ, wx, ty, wz});
                        }
                    }
                }

                if (signed < 0.0 && signed >= -2.5) {
                    byte mask = MemorySnapshotBuilder.computeInteriorNeighborMask(
                            sDelta[0], sDelta[1], srcSlot.yaw, srcSlot.pitch,
                            srcSlot.maxRange, srcSlot.coreRadius, srcSlot.horizontalAngle, signed
                    );
                    if (mask != 0) {
                        int minBottom = Integer.MAX_VALUE;
                        int maxSolid = Integer.MIN_VALUE;
                        int maxWater = Integer.MIN_VALUE;
                        int m = mask & 0xF;
                        for (int i = 0; i < MemorySnapshotBuilder.CARDINAL_OFFSETS.length; i++) {
                            if ((m & (1 << i)) == 0) {
                                continue;
                            }
                            int nbSrcX = srcX + MemorySnapshotBuilder.CARDINAL_OFFSETS[i][0];
                            int nbSrcZ = srcZ + MemorySnapshotBuilder.CARDINAL_OFFSETS[i][1];
                            int nscx = nbSrcX >> 4;
                            int nscz = nbSrcZ >> 4;
                            LevelChunk nbChunk = srcChunkCache.computeIfAbsent(
                                    ChunkPos.asLong(nscx, nscz), k -> memoryLevel.getChunk(nscx, nscz));
                            int[] span = MemorySnapshotBuilder.findColumnVerticalSpan(
                                    nbChunk, nbSrcX & 15, nbSrcZ & 15, minMemY, maxMemY);
                            if (span != null) {
                                minBottom = Math.min(minBottom, span[0]);
                                maxSolid = Math.max(maxSolid, span[1]);
                                maxWater = Math.max(maxWater, span[2]);
                            }
                        }
                        if (minBottom != Integer.MAX_VALUE) {
                            if (shellPalette == null) {
                                shellPalette = MemoryEdgeDecorator.EdgePalette.forPhoto(
                                        srcSlot.biomeId, srcSlot.fixedDayTime, srcSlot.rainLevel);
                            }
                            int shellBottomY = Math.max(minMemY, Math.min(maxMemY, minBottom + yDelta));
                            int solidTopY = Math.max(minMemY, Math.min(maxMemY, maxSolid + yDelta));
                            int waterTopY = Math.max(minMemY, Math.min(maxMemY, maxWater + yDelta));
                            IntPredicate skipY = colNearBridge
                                    ? y -> isBlockProtectedByBridges(wx, y, wz, protectBridges, 1)
                                    : null;
                            MemoryEdgeDecorator.fillUndergroundShellColumn(
                                    dstChunk,
                                    memoryLevel,
                                    wx,
                                    wz,
                                    lx,
                                    lz,
                                    shellBottomY,
                                    solidTopY,
                                    waterTopY,
                                    srcSlot.edgeStyle,
                                    shellPalette,
                                    null,
                                    skipY,
                                    srcSlot.biomeId
                            );
                        }
                    }
                }
            }
        }

        BlockPos.MutableBlockPos srcPos = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos dstPos = new BlockPos.MutableBlockPos();
        for (int[] beCoords : deferredBlockEntities) {
            SceneProps.restoreShell(dstChunk, new BlockPos(beCoords[3], beCoords[4], beCoords[5]));
            srcPos.set(beCoords[0], beCoords[1], beCoords[2]);
            BlockEntity srcBe = memoryLevel.getBlockEntity(srcPos);
            if (isSafeDecorativeBlockEntity(srcBe)) {
                dstPos.set(beCoords[3], beCoords[4], beCoords[5]);
                BlockState state = dstChunk.getBlockState(dstPos);
                memoryLevel.setBlock(dstPos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                BlockEntity dstBe = memoryLevel.getBlockEntity(dstPos);
                if (dstBe != null) {
                    CompoundTag beTag = srcBe.saveWithoutMetadata(registries);
                    dstBe.loadWithComponents(beTag, registries);
                    dstBe.setChanged();
                }
            }
        }

        ChunkLightingHelper.relightChunk(server, memoryLevel, dstChunk, true, false);
    }

    public static void clearChunk(MinecraftServer server, ServerLevel memoryLevel, int chunkX, int chunkZ) {
        LevelChunk chunk = memoryLevel.getChunk(chunkX, chunkZ);
        ThreadedLevelLightEngine lightEngine = memoryLevel.getChunkSource().getLightEngine();
        for (BlockPos bePos : new ArrayList<>(chunk.getBlockEntitiesPos())) {
            memoryLevel.removeBlockEntity(bePos);
        }
        LevelChunkSection[] sections = chunk.getSections();
        BlockState air = Blocks.AIR.defaultBlockState();
        boolean modified = false;
        for (int secIdx = 0; secIdx < sections.length; secIdx++) {
            LevelChunkSection sec = sections[secIdx];
            if (sec.hasOnlyAir()) {
                continue;
            }
            for (int y = 0; y < 16; y++) {
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        if (!sec.getBlockState(x, y, z).isAir()) {
                            sec.setBlockState(x, y, z, air, false);
                            modified = true;
                        }
                    }
                }
            }
            lightEngine.updateSectionStatus(
                    SectionPos.of(chunk.getPos(), chunk.getSectionYFromSectionIndex(secIdx)),
                    true
            );
        }
        if (modified) {
            lightEngine.setLightEnabled(chunk.getPos(), false);
            lightEngine.tryScheduleUpdate();
            chunk.setUnsaved(true);
            List<ServerPlayer> watchers = memoryLevel.getChunkSource().chunkMap.getPlayers(chunk.getPos(), false);
            if (!watchers.isEmpty()) {
                ClientboundLevelChunkWithLightPacket packet = new ClientboundLevelChunkWithLightPacket(chunk, lightEngine, null, null);
                for (ServerPlayer watcher : watchers) {
                    watcher.connection.send(packet);
                }
            }
        }
    }

    public static void dismantleCluster(
            MinecraftServer server,
            FrameboundSavedData.GalleryClusterRecord cluster,
            UUID removedWallFrameId
    ) {
        if (server == null || cluster == null) {
            return;
        }
        MemorySnapshotCopyQueue.cancelClusterTasks(cluster.clusterIndex);
        PaintingViewpointManager.clearCluster(cluster.clusterIndex);
        FrameboundSavedData savedData = FrameboundSavedData.get(server);
        savedData.removeCluster(cluster.clusterIndex);

        ServerLevel memoryLevel = server.getLevel(FrameboundMod.MEMORY_WORLD_KEY);
        if (memoryLevel != null) {
            PaintingCreatureManager.clearClusterCreatures(memoryLevel, cluster);
            BridgeMinecartManager.clearClusterCarts(memoryLevel, cluster);
            for (ServerPlayer sp : List.copyOf(memoryLevel.players())) {
                Optional<FrameboundSavedData.ActiveClusterState> acOpt = savedData.getActiveCluster(sp.getUUID());
                if (acOpt.isEmpty() || acOpt.get().clusterIndex() != cluster.clusterIndex) {
                    continue;
                }
                int islandIdx = acOpt.get().islandIndex();
                FrameboundSavedData.GalleryIslandNode island = (islandIdx >= 0 && islandIdx < cluster.islands.size())
                        ? cluster.islands.get(islandIdx) : null;
                savedData.setActiveCluster(sp.getUUID(), null);

                if (island == null || (removedWallFrameId != null && removedWallFrameId.equals(island.wallFrameId))) {
                    PhotoTravelService.returnToOrigin(
                            sp,
                            Component.translatable("message.framebound.bridge_neighbor_gone").withStyle(ChatFormatting.YELLOW)
                    );
                } else {
                    Optional<FrameboundSavedData.MemorySlotData> standaloneOpt = savedData.getMemorySlot(island.canonicalSlotIndex);
                    if (standaloneOpt.isPresent()) {
                        FrameboundSavedData.MemorySlotData standalone = standaloneOpt.get();
                        sp.fallDistance = 0.0f;
                        sp.teleportTo(memoryLevel, standalone.centerX + 0.5, standalone.centerY, standalone.centerZ + 0.5,
                                Set.of(), standalone.yaw, standalone.pitch);
                        savedData.setActiveMemorySlot(sp.getUUID(), standalone.slotIndex);
                        net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(
                                sp,
                                PhotoTravelService.buildAtmospherePayload(standalone, standalone.title, false, "", "")
                        );
                        sp.displayClientMessage(
                                Component.translatable("message.framebound.bridge_neighbor_gone").withStyle(ChatFormatting.YELLOW),
                                true
                        );
                    } else {
                        PhotoTravelService.returnToOrigin(
                                sp,
                                Component.translatable("message.framebound.bridge_neighbor_gone").withStyle(ChatFormatting.YELLOW)
                        );
                    }
                }
            }
        }

        // Clear only chunks that were actually copied (or full bounding box for legacy records without tracking)
        Set<ChunkPos> chunksToClear = new HashSet<>();
        if (cluster.copiedUnknown) {
            for (FrameboundSavedData.GalleryIslandNode island : cluster.islands) {
                for (int cx = island.minChunkX; cx <= island.maxChunkX; cx++) {
                    for (int cz = island.minChunkZ; cz <= island.maxChunkZ; cz++) {
                        chunksToClear.add(new ChunkPos(cx, cz));
                    }
                }
            }
            for (FrameboundSavedData.GalleryBridgeSpan bridge : cluster.bridges) {
                for (int cx = (bridge.minX >> 4); cx <= (bridge.maxX >> 4); cx++) {
                    for (int cz = (bridge.minZ >> 4); cz <= (bridge.maxZ >> 4); cz++) {
                        chunksToClear.add(new ChunkPos(cx, cz));
                    }
                }
            }
        } else {
            for (long key : cluster.copiedChunks) {
                chunksToClear.add(new ChunkPos(ChunkPos.getX(key), ChunkPos.getZ(key)));
            }
        }
        if (!chunksToClear.isEmpty()) {
            MemorySnapshotCopyQueue.enqueueClear(
                    new MemorySnapshotCopyQueue.ClearChunksTask(cluster.clusterIndex, List.copyOf(chunksToClear)));
        }
    }

    public static void onWallFrameChanged(
            MinecraftServer server,
            PhotoFrameEntity changedFrame,
            PhotoMetadata removedPhoto
    ) {
        if (server == null || changedFrame == null || changedFrame.isBridgePortal()) {
            return;
        }
        FrameboundSavedData savedData = FrameboundSavedData.get(server);
        Set<Integer> affectedClusterIds = new HashSet<>();
        savedData.findClusterByWallFrame(changedFrame.getUUID())
                .ifPresent(c -> affectedClusterIds.add(c.clusterIndex));

        List<PhotoFrameEntity> touching = GalleryLinkService.findAllTouchingNeighbors(changedFrame);
        for (PhotoFrameEntity nb : touching) {
            savedData.findClusterByWallFrame(nb.getUUID()).ifPresent(c -> affectedClusterIds.add(c.clusterIndex));
        }

        for (int clusterId : affectedClusterIds) {
            savedData.getCluster(clusterId).ifPresent(c -> dismantleCluster(server, c, null));
        }
    }

    public static void onWallFrameRemoved(
            MinecraftServer server,
            PhotoFrameEntity removedFrame,
            PhotoMetadata oldPhoto
    ) {
        if (server == null || removedFrame == null || removedFrame.isBridgePortal()) {
            return;
        }
        FrameboundSavedData savedData = FrameboundSavedData.get(server);
        Set<Integer> affectedClusterIds = new HashSet<>();
        savedData.findClusterByWallFrame(removedFrame.getUUID())
                .ifPresent(c -> affectedClusterIds.add(c.clusterIndex));

        List<PhotoFrameEntity> touching = GalleryLinkService.findAllTouchingNeighbors(removedFrame);
        for (PhotoFrameEntity nb : touching) {
            savedData.findClusterByWallFrame(nb.getUUID()).ifPresent(c -> affectedClusterIds.add(c.clusterIndex));
        }

        for (int clusterId : affectedClusterIds) {
            savedData.getCluster(clusterId).ifPresent(c -> dismantleCluster(server, c, removedFrame.getUUID()));
        }
    }

    public static void onCanonicalSlotCopyFinished(MinecraftServer server, int slotIndex) {
        FrameboundSavedData savedData = FrameboundSavedData.get(server);
        List<FrameboundSavedData.GalleryClusterRecord> affected = savedData.findClustersByCanonicalSlot(slotIndex);
        if (affected.isEmpty()) {
            return;
        }
        for (FrameboundSavedData.GalleryClusterRecord cluster : affected) {
            for (int islandIndex = 0; islandIndex < cluster.islands.size(); islandIndex++) {
                FrameboundSavedData.GalleryIslandNode island = cluster.islands.get(islandIndex);
                if (island.canonicalSlotIndex != slotIndex) {
                    continue;
                }
                for (int cx = island.minChunkX; cx <= island.maxChunkX; cx++) {
                    for (int cz = island.minChunkZ; cz <= island.maxChunkZ; cz++) {
                        cluster.pendingChunks.put(ChunkPos.asLong(cx, cz), islandIndex);
                    }
                }
            }
        }
        savedData.setDirty();
    }

    public static void mirrorBlockEditToCanonical(
            ServerLevel memoryLevel,
            FrameboundSavedData data,
            FrameboundSavedData.GalleryIslandNode island,
            BlockPos archipelagoPos,
            BlockState newState,
            boolean placedByPlayer
    ) {
        Optional<FrameboundSavedData.MemorySlotData> slotOpt = data.getMemorySlot(island.canonicalSlotIndex);
        if (slotOpt.isEmpty()) {
            return;
        }
        FrameboundSavedData.MemorySlotData slot = slotOpt.get();
        int rx = archipelagoPos.getX() - island.centerX;
        int rz = archipelagoPos.getZ() - island.centerZ;
        int[] srcDelta = unrotateOffset(rx, rz, island.rotation);
        int yDelta = island.centerY - slot.centerY;
        BlockPos canonicalPos = new BlockPos(
                slot.centerX + srcDelta[0],
                archipelagoPos.getY() - yDelta,
                slot.centerZ + srcDelta[1]
        );
        BlockState unrotated = safeRotate(newState, inverseRotation(island.rotation));
        memoryLevel.setBlock(canonicalPos, unrotated, 3);
        if (placedByPlayer) {
            slot.playerPlacedBlocks.add(canonicalPos.asLong());
        } else {
            slot.playerPlacedBlocks.remove(canonicalPos.asLong());
        }
        data.setDirty();
    }

    private static BlockState safeRotate(BlockState state, Rotation rot) {
        if (rot == Rotation.NONE) {
            return state;
        }
        try {
            return state.rotate(rot);
        } catch (Exception ignored) {
            return state;
        }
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
