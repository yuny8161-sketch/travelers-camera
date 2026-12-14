package com.framebound.world;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;

import java.util.Optional;

public final class SafeTeleportHelper {
    private SafeTeleportHelper() {
    }

    public static Optional<Vec3> findSafeSpot(ServerLevel level, double x, double y, double z) {
        return findSafeSpot(level, x, y, z, false);
    }

    public static Optional<Vec3> findSafeSpot(ServerLevel level, double x, double y, double z, boolean allowAir) {
        BlockPos origin = BlockPos.containing(x, y, z);
        if (allowAir) {
            if (isAirSafePos(level, origin)) {
                return Optional.of(new Vec3(x, y, z));
            }
            for (int radius = 1; radius <= 4; radius++) {
                for (int dy = 0; dy <= 4; dy++) {
                    for (int offsetY : (dy == 0 ? new int[]{0} : new int[]{dy, -dy})) {
                        for (int dx = -radius; dx <= radius; dx++) {
                            for (int dz = -radius; dz <= radius; dz++) {
                                if (Math.max(Math.abs(dx), Math.abs(dz)) != radius) {
                                    continue;
                                }
                                BlockPos candidate = origin.offset(dx, offsetY, dz);
                                if (isAirSafePos(level, candidate)) {
                                    return Optional.of(new Vec3(
                                            candidate.getX() + 0.5,
                                            candidate.getY(),
                                            candidate.getZ() + 0.5
                                    ));
                                }
                            }
                        }
                    }
                }
            }
            return Optional.empty();
        }

        if (isSafeStandingPos(level, origin)) {
            return Optional.of(new Vec3(x, y, z));
        }

        for (int radius = 1; radius <= 4; radius++) {
            for (int dy = 0; dy <= 4; dy++) {
                for (int offsetY : (dy == 0 ? new int[]{0} : new int[]{dy, -dy})) {
                    for (int dx = -radius; dx <= radius; dx++) {
                        for (int dz = -radius; dz <= radius; dz++) {
                            if (Math.max(Math.abs(dx), Math.abs(dz)) != radius) {
                                continue;
                            }
                            BlockPos candidate = origin.offset(dx, offsetY, dz);
                            if (isSafeStandingPos(level, candidate)) {
                                return Optional.of(new Vec3(
                                        candidate.getX() + 0.5,
                                        candidate.getY(),
                                        candidate.getZ() + 0.5
                                ));
                            }
                        }
                    }
                }
            }
        }

        // Scan straight downward first for ground or water below mid-air shots
        int startY = Math.min(origin.getY(), level.getMaxBuildHeight() - 2);
        int minY = level.getMinBuildHeight() + 2;
        for (int scanY = startY; scanY >= minY; scanY--) {
            BlockPos candidate = new BlockPos(origin.getX(), scanY, origin.getZ());
            if (isSafeStandingPos(level, candidate)) {
                return Optional.of(new Vec3(
                        candidate.getX() + 0.5,
                        candidate.getY(),
                        candidate.getZ() + 0.5
                ));
            }
        }

        // If directly below was hazardous (e.g., lava pool), scan narrow rings downward
        for (int r = 1; r <= 3; r++) {
            for (int scanY = startY; scanY >= minY; scanY--) {
                for (int dx = -r; dx <= r; dx++) {
                    for (int dz = -r; dz <= r; dz++) {
                        if (Math.max(Math.abs(dx), Math.abs(dz)) != r) {
                            continue;
                        }
                        BlockPos candidate = new BlockPos(origin.getX() + dx, scanY, origin.getZ() + dz);
                        if (isSafeStandingPos(level, candidate)) {
                            return Optional.of(new Vec3(
                                    candidate.getX() + 0.5,
                                    candidate.getY(),
                                    candidate.getZ() + 0.5
                            ));
                        }
                    }
                }
            }
        }

        return Optional.empty();
    }

    public static boolean isAirSafePos(ServerLevel level, BlockPos feet) {
        if (feet.getY() <= level.getMinBuildHeight() + 1 || feet.getY() >= level.getMaxBuildHeight() + 64) {
            return false;
        }
        return isPassableAndSafe(level, feet) && isPassableAndSafe(level, feet.above());
    }

    public static boolean hasSolidOrWaterFloor(ServerLevel level, BlockPos feet) {
        BlockPos floor = feet.below();
        BlockState floorState = level.getBlockState(floor);
        FluidState floorFluid = level.getFluidState(floor);
        return !floorState.getCollisionShape(level, floor).isEmpty()
                || floorFluid.is(FluidTags.WATER)
                || level.getFluidState(feet).is(FluidTags.WATER);
    }

    public static boolean isSafeStandingPos(ServerLevel level, BlockPos feet) {
        if (feet.getY() <= level.getMinBuildHeight() + 1 || feet.getY() >= level.getMaxBuildHeight() - 2) {
            return false;
        }
        BlockPos head = feet.above();
        BlockPos floor = feet.below();

        if (!isPassableAndSafe(level, feet) || !isPassableAndSafe(level, head)) {
            return false;
        }

        BlockState floorState = level.getBlockState(floor);
        FluidState floorFluid = level.getFluidState(floor);
        if (floorState.is(Blocks.LAVA) || floorState.is(Blocks.MAGMA_BLOCK) || floorState.is(Blocks.FIRE)
                || floorState.is(Blocks.SOUL_FIRE) || floorState.is(Blocks.CAMPFIRE) || floorState.is(Blocks.SOUL_CAMPFIRE)
                || floorState.is(Blocks.CACTUS) || floorState.is(Blocks.SWEET_BERRY_BUSH) || floorState.is(Blocks.WITHER_ROSE)
                || floorFluid.is(FluidTags.LAVA)) {
            return false;
        }

        return !floorState.getCollisionShape(level, floor).isEmpty()
                || floorFluid.is(FluidTags.WATER)
                || level.getFluidState(feet).is(FluidTags.WATER);
    }

    private static boolean isPassableAndSafe(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        FluidState fluid = level.getFluidState(pos);
        if (fluid.is(FluidTags.LAVA) || state.is(Blocks.FIRE) || state.is(Blocks.SOUL_FIRE)
                || state.is(Blocks.CACTUS) || state.is(Blocks.SWEET_BERRY_BUSH) || state.is(Blocks.WITHER_ROSE)) {
            return false;
        }
        return state.getCollisionShape(level, pos).isEmpty();
    }
}
