package com.framebound.world;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.PoweredRailBlock;
import net.minecraft.world.level.block.RailBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.RailShape;

import java.util.ArrayList;
import java.util.List;

/**
 * Plans and builds scenic single-track minecart railways along the outer edge (w = +1)
 * of long Framebound gallery bridges, with redstone levers tucked invisibly underneath
 * the bridge deck so the top walkway stays clean and rustic.
 */
public final class BridgeRailwayHelper {
    public static final int MIN_RAIL_BRIDGE_LEN = 16;

    private BridgeRailwayHelper() {
    }

    public enum RailKind {
        STATION_BRAKE,
        NORMAL,
        POWERED_BOOSTER
    }

    public record RailNode(
            int x,
            int deckY,
            int z,
            RailShape shape,
            RailKind kind,
            boolean hiddenLeverBelow
    ) {
    }

    public record RailPlan(
            BlockPos startBumper,
            Direction startLaunchDir,
            BlockPos endBumper,
            Direction endLaunchDir,
            List<RailNode> nodes
    ) {
        public BlockPos startStationPos() {
            RailNode first = nodes.get(0);
            return new BlockPos(first.x(), first.deckY() + 1, first.z());
        }

        public BlockPos endStationPos() {
            RailNode last = nodes.get(nodes.size() - 1);
            return new BlockPos(last.x(), last.deckY() + 1, last.z());
        }
    }

    public static int[] computeStraightRailDeckY(int startY, int endY, int len) {
        if (len < 10) {
            return GalleryClusterManager.computeBridgeYProfile(startY, endY, len);
        }
        int innerLen = len - 4;
        int maxClimb = Math.min(innerLen, 24);
        int clampedEndY = Mth.clamp(endY, startY - maxClimb, startY + maxClimb);
        int[] inner = GalleryClusterManager.computeBridgeYProfile(startY, clampedEndY, innerLen);
        int[] deckY = new int[len + 1];
        deckY[0] = startY;
        deckY[1] = startY;
        for (int k = 0; k <= innerLen; k++) {
            deckY[2 + k] = inner[k];
        }
        deckY[len - 1] = clampedEndY;
        deckY[len] = clampedEndY;
        return deckY;
    }

    public static int[] computeDoglegRailDeckY(int startY, int endY, int l1, int l2, int l3) {
        int totalSteps = l1 + l2 + l3;
        int[] deckY = new int[totalSteps + 1];

        int span1 = Math.max(0, l1 - 4);
        int span2 = Math.max(0, l2 - 4);
        int span3 = Math.max(0, l3 - 4);
        int totalBudget = span1 + span2 + span3;

        int maxClimb = Math.min(24, totalBudget);
        int clampedEndY = Mth.clamp(endY, startY - maxClimb, startY + maxClimb);
        int dy = clampedEndY - startY;

        int dy1;
        int dy2;
        int dy3;
        if (dy == 0) {
            int lift = Math.min(2, Math.min(span1 / 3, span3 / 3));
            dy1 = lift;
            dy2 = 0;
            dy3 = -lift;
        } else if (totalBudget <= 0) {
            dy1 = 0;
            dy2 = 0;
            dy3 = 0;
            clampedEndY = startY;
        } else {
            int sign = dy > 0 ? 1 : -1;
            int absDy = Math.abs(dy);
            int a1 = Math.min(span1, (absDy * span1 + totalBudget / 2) / totalBudget);
            int a2 = Math.min(span2, (absDy * span2 + totalBudget / 2) / totalBudget);
            int a3 = Math.min(span3, (absDy * span3 + totalBudget / 2) / totalBudget);
            while (a1 + a2 + a3 < absDy) {
                if (a1 < span1) {
                    a1++;
                } else if (a3 < span3) {
                    a3++;
                } else if (a2 < span2) {
                    a2++;
                } else {
                    break;
                }
            }
            while (a1 + a2 + a3 > absDy) {
                if (a2 > 0) {
                    a2--;
                } else if (a1 > 0) {
                    a1--;
                } else if (a3 > 0) {
                    a3--;
                } else {
                    break;
                }
            }
            dy1 = sign * a1;
            dy2 = sign * a2;
            dy3 = sign * a3;
        }

        int corner1Y = startY + dy1;
        int corner2Y = corner1Y + dy2;
        int finalY = corner2Y + dy3;

        // Flat zones: start [0..2], corner1 [l1-2..l1+2], corner2 [l1+l2-2..l1+l2+2], end [totalSteps-2..totalSteps]
        for (int i = 0; i <= Math.min(2, totalSteps); i++) {
            deckY[i] = startY;
        }
        fillLinearSegment(deckY, 2, l1 - 2, startY, corner1Y);
        for (int i = Math.max(0, l1 - 2); i <= Math.min(totalSteps, l1 + 2); i++) {
            deckY[i] = corner1Y;
        }
        fillLinearSegment(deckY, l1 + 2, l1 + l2 - 2, corner1Y, corner2Y);
        for (int i = Math.max(0, l1 + l2 - 2); i <= Math.min(totalSteps, l1 + l2 + 2); i++) {
            deckY[i] = corner2Y;
        }
        fillLinearSegment(deckY, l1 + l2 + 2, totalSteps - 2, corner2Y, finalY);
        for (int i = Math.max(0, totalSteps - 2); i <= totalSteps; i++) {
            deckY[i] = finalY;
        }
        return deckY;
    }

    private static void fillLinearSegment(int[] deckY, int fromIdx, int toIdx, int fromY, int toY) {
        if (toIdx <= fromIdx) {
            return;
        }
        int span = toIdx - fromIdx;
        int prev = fromY;
        deckY[fromIdx] = fromY;
        for (int s = 1; s < span; s++) {
            double t = s / (double) span;
            int desired = (int) Math.round(fromY + (toY - fromY) * t);
            int remaining = span - s;
            int lo = Math.max(prev - 1, toY - remaining);
            int hi = Math.min(prev + 1, toY + remaining);
            int val = Mth.clamp(desired, Math.min(lo, hi), Math.max(lo, hi));
            deckY[fromIdx + s] = val;
            prev = val;
        }
        deckY[toIdx] = toY;
    }

    public static RailPlan planStraightRailway(boolean alongZ, int startP, int cross, int[] deckY) {
        int len = deckY.length - 1;
        int railCross = cross + 1;
        BlockPos startBumper = makeAxisPos(alongZ, startP, deckY[0] + 1, railCross);
        Direction startLaunchDir = alongZ ? Direction.SOUTH : Direction.EAST;
        BlockPos endBumper = makeAxisPos(alongZ, startP + len, deckY[len] + 1, railCross);
        Direction endLaunchDir = startLaunchDir.getOpposite();

        List<int[]> rawPoints = new ArrayList<>(Math.max(0, len - 1));
        for (int i = 1; i <= len - 1; i++) {
            BlockPos pos = makeAxisPos(alongZ, startP + i, deckY[i], railCross);
            rawPoints.add(new int[]{pos.getX(), pos.getY(), pos.getZ()});
        }
        return new RailPlan(startBumper, startLaunchDir, endBumper, endLaunchDir, classifyNodes(rawPoints));
    }

    public static RailPlan planDoglegRailway(
            boolean alongZ,
            int startP,
            int midP,
            int startCross,
            int endCross,
            int l1,
            int l2,
            int l3,
            int[] deckY
    ) {
        int totalSteps = l1 + l2 + l3;
        int endP = midP + l3;
        int crossDir = endCross >= startCross ? 1 : -1;

        int startRailCross = startCross + 1;
        int endRailCross = endCross + 1;
        BlockPos startBumper = makeAxisPos(alongZ, startP, deckY[0] + 1, startRailCross);
        Direction startLaunchDir = alongZ ? Direction.SOUTH : Direction.EAST;
        BlockPos endBumper = makeAxisPos(alongZ, endP, deckY[totalSteps] + 1, endRailCross);
        Direction endLaunchDir = startLaunchDir.getOpposite();

        List<int[]> rawPoints = new ArrayList<>(totalSteps + 2);

        // Leg 1: startP + 1 .. midP + 1 along startCross + 1
        int corner1Y = deckY[l1];
        for (int i = 1; i <= l1 + 1; i++) {
            int p = startP + i;
            int y = (i <= l1) ? deckY[i] : corner1Y;
            BlockPos pos = makeAxisPos(alongZ, p, y, startRailCross);
            rawPoints.add(new int[]{pos.getX(), pos.getY(), pos.getZ()});
        }

        // Cross leg: startCross + 1 + crossDir * j (j = 1 .. l2) along midP + 1
        int corner2Y = deckY[l1 + l2];
        for (int j = 1; j <= l2; j++) {
            int curC = startRailCross + crossDir * j;
            int y;
            if ((curC - startCross) * crossDir <= 2) {
                y = corner1Y;
            } else if ((endCross - curC) * crossDir <= 2) {
                y = corner2Y;
            } else {
                int jSlice = Mth.clamp(Math.abs(curC - startCross), 0, l2);
                y = deckY[l1 + jSlice];
            }
            BlockPos pos = makeAxisPos(alongZ, midP + 1, y, curC);
            rawPoints.add(new int[]{pos.getX(), pos.getY(), pos.getZ()});
        }

        // Leg 3: midP + 2 .. endP - 1 along endCross + 1
        for (int k = 2; k <= l3 - 1; k++) {
            int p = midP + k;
            int y = deckY[l1 + l2 + k];
            BlockPos pos = makeAxisPos(alongZ, p, y, endRailCross);
            rawPoints.add(new int[]{pos.getX(), pos.getY(), pos.getZ()});
        }

        return new RailPlan(startBumper, startLaunchDir, endBumper, endLaunchDir, classifyNodes(rawPoints));
    }

    private static List<RailNode> classifyNodes(List<int[]> rawPoints) {
        int count = rawPoints.size();
        List<RailNode> nodes = new ArrayList<>(count);
        int poweredSinceLever = 999;

        for (int i = 0; i < count; i++) {
            int[] prev = (i > 0) ? rawPoints.get(i - 1) : null;
            int[] cur = rawPoints.get(i);
            int[] next = (i + 1 < count) ? rawPoints.get(i + 1) : null;
            RailShape shape = resolveRailShape(prev, cur, next);

            RailKind kind;
            if (i == 0 || i == count - 1) {
                kind = RailKind.STATION_BRAKE;
            } else if (i == 1 || i == count - 2 || isCurvedShape(shape)) {
                kind = RailKind.NORMAL;
            } else if (shape.isAscending() || i == 2 || i == count - 3 || (i % 6 == 0)) {
                kind = RailKind.POWERED_BOOSTER;
            } else {
                kind = RailKind.NORMAL;
            }

            boolean placeLever = false;
            if (kind == RailKind.POWERED_BOOSTER) {
                if (poweredSinceLever >= 5) {
                    placeLever = true;
                    poweredSinceLever = 0;
                } else {
                    poweredSinceLever++;
                }
            } else {
                poweredSinceLever = 999;
            }

            nodes.add(new RailNode(cur[0], cur[1], cur[2], shape, kind, placeLever));
        }
        return nodes;
    }

    public static RailShape resolveRailShape(int[] prev, int[] cur, int[] next) {
        if (next != null && next[1] > cur[1]) {
            return ascendingShapeToward(cur, next);
        }
        if (prev != null && prev[1] > cur[1]) {
            return ascendingShapeToward(cur, prev);
        }
        if (prev != null && next != null) {
            Direction d1 = horizontalDir(cur, prev);
            Direction d2 = horizontalDir(cur, next);
            if (d1 != null && d2 != null && d1.getAxis() != d2.getAxis()) {
                return curvedShape(d1, d2);
            }
        }
        int[] ref = next != null ? next : prev;
        if (ref != null && ref[0] != cur[0]) {
            return RailShape.EAST_WEST;
        }
        return RailShape.NORTH_SOUTH;
    }

    private static RailShape ascendingShapeToward(int[] cur, int[] higher) {
        int dx = higher[0] - cur[0];
        int dz = higher[2] - cur[2];
        if (dx > 0) {
            return RailShape.ASCENDING_EAST;
        }
        if (dx < 0) {
            return RailShape.ASCENDING_WEST;
        }
        if (dz > 0) {
            return RailShape.ASCENDING_SOUTH;
        }
        return RailShape.ASCENDING_NORTH;
    }

    private static Direction horizontalDir(int[] from, int[] to) {
        int dx = to[0] - from[0];
        int dz = to[2] - from[2];
        if (dx > 0 && dz == 0) {
            return Direction.EAST;
        }
        if (dx < 0 && dz == 0) {
            return Direction.WEST;
        }
        if (dz > 0 && dx == 0) {
            return Direction.SOUTH;
        }
        if (dz < 0 && dx == 0) {
            return Direction.NORTH;
        }
        return null;
    }

    private static RailShape curvedShape(Direction d1, Direction d2) {
        boolean north = d1 == Direction.NORTH || d2 == Direction.NORTH;
        boolean south = d1 == Direction.SOUTH || d2 == Direction.SOUTH;
        boolean east = d1 == Direction.EAST || d2 == Direction.EAST;
        boolean west = d1 == Direction.WEST || d2 == Direction.WEST;
        if (south && east) {
            return RailShape.SOUTH_EAST;
        }
        if (south && west) {
            return RailShape.SOUTH_WEST;
        }
        if (north && west) {
            return RailShape.NORTH_WEST;
        }
        return RailShape.NORTH_EAST;
    }

    private static boolean isCurvedShape(RailShape shape) {
        return shape == RailShape.SOUTH_EAST
                || shape == RailShape.SOUTH_WEST
                || shape == RailShape.NORTH_WEST
                || shape == RailShape.NORTH_EAST;
    }

    public static void buildRailway(ServerLevel level, RailPlan plan, int[] bounds) {
        if (level == null || plan == null || plan.nodes().size() < 3) {
            return;
        }
        BlockState darkLog = Blocks.STRIPPED_DARK_OAK_LOG.defaultBlockState();
        BlockState deckLog = Blocks.STRIPPED_OAK_LOG.defaultBlockState();
        BlockState air = Blocks.AIR.defaultBlockState();

        placeBumperStop(level, plan.startBumper(), plan.startLaunchDir(), darkLog, deckLog, air, bounds);
        placeBumperStop(level, plan.endBumper(), plan.endLaunchDir(), darkLog, deckLog, air, bounds);

        int placementFlags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
        for (RailNode node : plan.nodes()) {
            BlockPos deckPos = new BlockPos(node.x(), node.deckY(), node.z());
            if (level.getBlockState(deckPos).isAir()) {
                level.setBlock(deckPos, deckLog, 3);
            }
            BlockPos railPos = deckPos.above();
            for (int dy = 2; dy <= 4; dy++) {
                if (!level.getBlockState(deckPos.above(dy)).isAir()) {
                    level.setBlock(deckPos.above(dy), air, 3);
                }
            }
            if (node.hiddenLeverBelow()) {
                Direction leverFacing = (node.shape() == RailShape.EAST_WEST
                        || node.shape() == RailShape.ASCENDING_EAST
                        || node.shape() == RailShape.ASCENDING_WEST)
                        ? Direction.EAST : Direction.SOUTH;
                BlockState leverState = Blocks.LEVER.defaultBlockState()
                        .setValue(LeverBlock.FACE, AttachFace.CEILING)
                        .setValue(LeverBlock.FACING, leverFacing)
                        .setValue(LeverBlock.POWERED, true);
                level.setBlock(deckPos.below(), leverState, placementFlags);
                if (bounds != null) {
                    bounds[2] = Math.min(bounds[2], node.deckY() - 1);
                }
            }
            BlockState railState = switch (node.kind()) {
                case STATION_BRAKE -> Blocks.POWERED_RAIL.defaultBlockState()
                        .setValue(PoweredRailBlock.SHAPE, node.shape())
                        .setValue(PoweredRailBlock.POWERED, false);
                case POWERED_BOOSTER -> Blocks.POWERED_RAIL.defaultBlockState()
                        .setValue(PoweredRailBlock.SHAPE, node.shape())
                        .setValue(PoweredRailBlock.POWERED, true);
                case NORMAL -> Blocks.RAIL.defaultBlockState()
                        .setValue(RailBlock.SHAPE, node.shape());
            };
            level.setBlock(railPos, railState, placementFlags);
            if (bounds != null) {
                bounds[0] = Math.min(bounds[0], node.x());
                bounds[1] = Math.max(bounds[1], node.x());
                bounds[3] = Math.max(bounds[3], node.deckY() + 4);
                bounds[4] = Math.min(bounds[4], node.z());
                bounds[5] = Math.max(bounds[5], node.z());
            }
        }
    }

    private static void placeBumperStop(
            ServerLevel level,
            BlockPos bumperPos,
            Direction launchDir,
            BlockState darkLog,
            BlockState deckLog,
            BlockState air,
            int[] bounds
    ) {
        BlockPos support = bumperPos.below();
        if (level.getBlockState(support).isAir()) {
            level.setBlock(support, deckLog, 3);
        }
        level.setBlock(bumperPos, darkLog, 3);
        BlockState button = Blocks.OAK_BUTTON.defaultBlockState()
                .setValue(ButtonBlock.FACE, AttachFace.FLOOR)
                .setValue(ButtonBlock.FACING, launchDir);
        level.setBlock(bumperPos.above(), button, 3);
        level.setBlock(bumperPos.above(2), air, 3);
        level.setBlock(bumperPos.above(3), air, 3);
        if (bounds != null) {
            bounds[0] = Math.min(bounds[0], bumperPos.getX());
            bounds[1] = Math.max(bounds[1], bumperPos.getX());
            bounds[2] = Math.min(bounds[2], support.getY());
            bounds[3] = Math.max(bounds[3], bumperPos.getY() + 3);
            bounds[4] = Math.min(bounds[4], bumperPos.getZ());
            bounds[5] = Math.max(bounds[5], bumperPos.getZ());
        }
    }

    private static BlockPos makeAxisPos(boolean alongZ, int primary, int y, int cross) {
        return alongZ ? new BlockPos(cross, y, primary) : new BlockPos(primary, y, cross);
    }
}
