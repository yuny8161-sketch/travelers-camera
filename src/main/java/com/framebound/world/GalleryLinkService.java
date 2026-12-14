package com.framebound.world;

import com.framebound.PhotoKind;
import com.framebound.PhotoMetadata;
import com.framebound.entity.PhotoFrameEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;

/**
 * Detects adjacent wall-mounted photo frames on a 2D wall plane (left/right/above/below,
 * including large frames touching multiple small frames) and maps player movement across them.
 */
public final class GalleryLinkService {
    private GalleryLinkService() {
    }

    public enum WallEdgeSide {
        RIGHT(1, 0),
        LEFT(-1, 0),
        UP(0, -1),
        DOWN(0, 1);

        private final int stepX;
        private final int stepZ;

        WallEdgeSide(int stepX, int stepZ) {
            this.stepX = stepX;
            this.stepZ = stepZ;
        }

        public int stepX() {
            return stepX;
        }

        public int stepZ() {
            return stepZ;
        }

        public boolean isVerticalOnWall() {
            return this == UP || this == DOWN;
        }

        public WallEdgeSide opposite() {
            return switch (this) {
                case RIGHT -> LEFT;
                case LEFT -> RIGHT;
                case UP -> DOWN;
                case DOWN -> UP;
            };
        }
    }

    public record WallRect(double uMin, double uMax, double vMin, double vMax) {
        public double uCenter() {
            return (uMin + uMax) * 0.5;
        }

        public double vCenter() {
            return (vMin + vMax) * 0.5;
        }

        public double width() {
            return uMax - uMin;
        }

        public double height() {
            return vMax - vMin;
        }
    }

    public record WallContact(WallEdgeSide side, double overlapLength, double contactCenterRatio) {
    }

    public record WallGraphEdge(int fromIndex, int toIndex, boolean alongZ, double contactRatioFrom, double contactRatioTo) {
    }

    public record WallGraph(List<PhotoFrameEntity> frames, List<WallRect> rects, List<WallGraphEdge> edges) {
    }

    public record CrossTarget(double x, double z, float yaw) {
    }

    public static WallRect computeWallRect(Direction facing, AABB box) {
        Direction rightDir = facing.getCounterClockWise();
        int rx = rightDir.getStepX();
        int rz = rightDir.getStepZ();
        double uMin;
        double uMax;
        if (rx != 0) {
            double a = box.minX * rx;
            double b = box.maxX * rx;
            uMin = Math.min(a, b);
            uMax = Math.max(a, b);
        } else {
            double a = box.minZ * rz;
            double b = box.maxZ * rz;
            uMin = Math.min(a, b);
            uMax = Math.max(a, b);
        }
        return new WallRect(uMin, uMax, box.minY, box.maxY);
    }

    public static WallContact matchWallContact(Direction facing, AABB selfBox, AABB otherBox) {
        if (facing == null || facing.getAxis() == Direction.Axis.Y || selfBox == null || otherBox == null) {
            return null;
        }
        Vec3 selfCenter = selfBox.getCenter();
        Vec3 otherCenter = otherBox.getCenter();
        double planeDelta = (otherCenter.x - selfCenter.x) * facing.getStepX()
                + (otherCenter.z - selfCenter.z) * facing.getStepZ();
        if (Math.abs(planeDelta) > 0.25) {
            return null;
        }

        WallRect selfRect = computeWallRect(facing, selfBox);
        WallRect otherRect = computeWallRect(facing, otherBox);

        double vOverlap = Math.min(selfRect.vMax, otherRect.vMax) - Math.max(selfRect.vMin, otherRect.vMin);
        if (vOverlap > 0.25) {
            double vMid = (Math.max(selfRect.vMin, otherRect.vMin) + Math.min(selfRect.vMax, otherRect.vMax)) * 0.5;
            double ratio = Mth.clamp((vMid - selfRect.vMin) / Math.max(0.01, selfRect.height()), 0.0, 1.0);
            double rightGap = otherRect.uMin - selfRect.uMax;
            if (rightGap >= -0.15 && rightGap <= 0.35) {
                return new WallContact(WallEdgeSide.RIGHT, vOverlap, ratio);
            }
            double leftGap = selfRect.uMin - otherRect.uMax;
            if (leftGap >= -0.15 && leftGap <= 0.35) {
                return new WallContact(WallEdgeSide.LEFT, vOverlap, ratio);
            }
        }

        double uOverlap = Math.min(selfRect.uMax, otherRect.uMax) - Math.max(selfRect.uMin, otherRect.uMin);
        if (uOverlap > 0.25) {
            double uMid = (Math.max(selfRect.uMin, otherRect.uMin) + Math.min(selfRect.uMax, otherRect.uMax)) * 0.5;
            double ratio = Mth.clamp((uMid - selfRect.uMin) / Math.max(0.01, selfRect.width()), 0.0, 1.0);
            double upGap = otherRect.vMin - selfRect.vMax;
            if (upGap >= -0.15 && upGap <= 0.35) {
                return new WallContact(WallEdgeSide.UP, uOverlap, ratio);
            }
            double downGap = selfRect.vMin - otherRect.vMax;
            if (downGap >= -0.15 && downGap <= 0.35) {
                return new WallContact(WallEdgeSide.DOWN, uOverlap, ratio);
            }
        }

        return null;
    }

    /**
     * Checks whether {@code otherBox} is mounted immediately horizontally adjacent to {@code selfBox}
     * on the same wall plane facing {@code facing}.
     *
     * @return +1 if {@code otherBox} is directly to the viewer's RIGHT ({@code facing.getCounterClockWise()}),
     *         -1 if {@code otherBox} is directly to the viewer's LEFT, or 0 otherwise.
     */
    public static int matchNeighborDirection(Direction facing, AABB selfBox, AABB otherBox) {
        WallContact contact = matchWallContact(facing, selfBox, otherBox);
        if (contact == null) {
            return 0;
        }
        return switch (contact.side) {
            case RIGHT -> 1;
            case LEFT -> -1;
            default -> 0;
        };
    }

    public static PhotoFrameEntity findFrameByUuid(
            MinecraftServer server,
            ResourceLocation dimId,
            UUID frameId,
            double hintX,
            double hintY,
            double hintZ
    ) {
        if (server == null || dimId == null || frameId == null) {
            return null;
        }
        ResourceKey<Level> key = ResourceKey.create(Registries.DIMENSION, dimId);
        ServerLevel level = server.getLevel(key);
        if (level == null) {
            return null;
        }
        Entity entity = level.getEntity(frameId);
        if (entity instanceof PhotoFrameEntity frame) {
            return frame;
        }
        // Force-load the wall chunk if needed so returning/crossing stays reliable
        BlockPos hintPos = BlockPos.containing(hintX, hintY, hintZ);
        level.getChunk(hintPos);
        entity = level.getEntity(frameId);
        return entity instanceof PhotoFrameEntity frame ? frame : null;
    }

    public static PhotoFrameEntity findNeighborFrame(PhotoFrameEntity current, boolean goRight) {
        if (current == null || current.level().isClientSide) {
            return null;
        }
        Direction facing = current.getDirection();
        AABB selfBox = current.getBoundingBox();
        int targetSign = goRight ? 1 : -1;

        List<PhotoFrameEntity> candidates = current.level().getEntitiesOfClass(
                PhotoFrameEntity.class,
                selfBox.inflate(6.5, 5.5, 6.5),
                other -> other != current
                        && !other.isBridgePortal()
                        && other.getDirection() == facing
                        && other.getPhotoMetadata() != null
        );
        for (PhotoFrameEntity candidate : candidates) {
            if (matchNeighborDirection(facing, selfBox, candidate.getBoundingBox()) == targetSign) {
                return candidate;
            }
        }
        return null;
    }

    public static List<PhotoFrameEntity> findAllTouchingNeighbors(PhotoFrameEntity current) {
        if (current == null || current.level().isClientSide || current.isBridgePortal()) {
            return List.of();
        }
        Direction facing = current.getDirection();
        AABB selfBox = current.getBoundingBox();
        List<PhotoFrameEntity> candidates = current.level().getEntitiesOfClass(
                PhotoFrameEntity.class,
                selfBox.inflate(6.5, 5.5, 6.5),
                other -> other != current
                        && !other.isBridgePortal()
                        && other.getDirection() == facing
                        && other.getPhotoMetadata() != null
        );
        List<PhotoFrameEntity> result = new ArrayList<>();
        for (PhotoFrameEntity candidate : candidates) {
            if (matchWallContact(facing, selfBox, candidate.getBoundingBox()) != null) {
                result.add(candidate);
            }
        }
        return result;
    }

    private static boolean isMemoryFrame(PhotoFrameEntity frame) {
        if (frame == null || frame.isBridgePortal()) {
            return false;
        }
        PhotoMetadata meta = frame.getPhotoMetadata();
        return meta != null && meta.kind().isMemorySlice() && meta.memorySlot() >= 0;
    }

    /**
     * Collects the full connected component of MEMORY paintings touching {@code start}
     * on the same wall plane (supporting left/right, above/below, and large-with-multiple-small).
     */
    public static WallGraph collectMemoryWallGraph(PhotoFrameEntity start) {
        if (start == null || start.level().isClientSide || !isMemoryFrame(start)) {
            return new WallGraph(List.of(), List.of(), List.of());
        }
        Direction facing = start.getDirection();
        Queue<PhotoFrameEntity> queue = new ArrayDeque<>();
        Set<UUID> visited = new HashSet<>();
        List<PhotoFrameEntity> component = new ArrayList<>();

        queue.add(start);
        visited.add(start.getUUID());
        while (!queue.isEmpty() && component.size() < 16) {
            PhotoFrameEntity cur = queue.poll();
            component.add(cur);
            for (PhotoFrameEntity nb : findAllTouchingNeighbors(cur)) {
                if (component.size() + queue.size() >= 16) {
                    break;
                }
                if (isMemoryFrame(nb) && visited.add(nb.getUUID())) {
                    queue.add(nb);
                }
            }
        }

        component.sort(Comparator
                .comparingDouble((PhotoFrameEntity f) -> computeWallRect(facing, f.getBoundingBox()).uMin)
                .thenComparingDouble(f -> -computeWallRect(facing, f.getBoundingBox()).vMax)
                .thenComparing(PhotoFrameEntity::getUUID));

        List<WallRect> rects = new ArrayList<>(component.size());
        for (PhotoFrameEntity frame : component) {
            rects.add(computeWallRect(facing, frame.getBoundingBox()));
        }

        List<WallGraphEdge> edges = new ArrayList<>();
        for (int i = 0; i < component.size(); i++) {
            AABB boxI = component.get(i).getBoundingBox();
            for (int j = i + 1; j < component.size(); j++) {
                AABB boxJ = component.get(j).getBoundingBox();
                WallContact contact = matchWallContact(facing, boxI, boxJ);
                if (contact == null) {
                    continue;
                }
                WallContact reverse = matchWallContact(facing, boxJ, boxI);
                double revRatio = reverse != null ? reverse.contactCenterRatio : 0.5;
                switch (contact.side) {
                    case RIGHT -> edges.add(new WallGraphEdge(i, j, false, contact.contactCenterRatio, revRatio));
                    case LEFT -> edges.add(new WallGraphEdge(j, i, false, revRatio, contact.contactCenterRatio));
                    case DOWN -> edges.add(new WallGraphEdge(i, j, true, contact.contactCenterRatio, revRatio));
                    case UP -> edges.add(new WallGraphEdge(j, i, true, revRatio, contact.contactCenterRatio));
                }
            }
        }
        return new WallGraph(List.copyOf(component), List.copyOf(rects), List.copyOf(edges));
    }

    /**
     * Collects the complete contiguous left-to-right row of mounted wall frames touching {@code start}.
     */
    public static List<PhotoFrameEntity> collectWallRow(PhotoFrameEntity start) {
        if (start == null || start.level().isClientSide || start.isBridgePortal() || start.getPhotoMetadata() == null) {
            return List.of();
        }
        Set<UUID> visited = new HashSet<>();
        PhotoFrameEntity leftmost = start;
        visited.add(start.getUUID());
        for (int i = 0; i < 16; i++) {
            PhotoFrameEntity left = findNeighborFrame(leftmost, false);
            if (left == null || !visited.add(left.getUUID())) {
                break;
            }
            leftmost = left;
        }

        List<PhotoFrameEntity> row = new ArrayList<>();
        visited.clear();
        PhotoFrameEntity cursor = leftmost;
        while (cursor != null && row.size() < 16 && visited.add(cursor.getUUID())) {
            row.add(cursor);
            cursor = findNeighborFrame(cursor, true);
        }
        return row;
    }

    public static CrossTarget computeCrossEntryTarget(
            FrameboundSavedData.MemorySlotData fromSlot,
            FrameboundSavedData.MemorySlotData toSlot,
            double playerX,
            double playerZ,
            float playerYaw,
            boolean exitedRight
    ) {
        double fromYawRad = Math.toRadians(fromSlot.yaw);
        double fromFwdX = -Math.sin(fromYawRad);
        double fromFwdZ = Math.cos(fromYawRad);
        double dxFrom = playerX - (fromSlot.centerX + 0.5);
        double dzFrom = playerZ - (fromSlot.centerZ + 0.5);
        double fromFwd = dxFrom * fromFwdX + dzFrom * fromFwdZ;
        double fwdRatio = Mth.clamp(fromFwd / Math.max(12.0, fromSlot.maxRange), -0.08, 0.70);

        double toYawRad = Math.toRadians(toSlot.yaw);
        double toFwdX = -Math.sin(toYawRad);
        double toFwdZ = Math.cos(toYawRad);
        double toRightX = -Math.cos(toYawRad);
        double toRightZ = -Math.sin(toYawRad);

        // Exiting the RIGHT edge enters the neighbor's LEFT side (and vice versa)
        double enterSideSign = exitedRight ? -1.0 : 1.0;
        double targetFwd = fwdRatio * toSlot.maxRange;

        int maxSearch = Math.max(toSlot.maxRange, toSlot.coreRadius) + 8;
        double foundSide = Double.NaN;
        for (int step = maxSearch; step >= 0; step--) {
            double side = enterSideSign * step;
            double testDx = targetFwd * toFwdX + side * toRightX;
            double testDz = targetFwd * toFwdZ + side * toRightZ;
            double signed = MemorySnapshotBuilder.signedDistanceInside(
                    testDx, testDz, toSlot.yaw, toSlot.pitch,
                    toSlot.maxRange, toSlot.coreRadius, toSlot.horizontalAngle
            );
            if (signed >= 6.0) {
                foundSide = side;
                break;
            }
        }

        double resultX;
        double resultZ;
        if (Double.isFinite(foundSide)) {
            resultX = toSlot.centerX + 0.5 + targetFwd * toFwdX + foundSide * toRightX;
            resultZ = toSlot.centerZ + 0.5 + targetFwd * toFwdZ + foundSide * toRightZ;
        } else {
            resultX = toSlot.centerX + 0.5;
            resultZ = toSlot.centerZ + 0.5;
        }

        float newYaw = Mth.wrapDegrees(playerYaw - fromSlot.yaw + toSlot.yaw);
        return new CrossTarget(resultX, resultZ, newYaw);
    }
}
