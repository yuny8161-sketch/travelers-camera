package com.framebound.world;

import com.framebound.FrameboundMod;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.entity.vehicle.minecart.Minecart;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Maintains scenic minecarts at both terminals of rail-equipped gallery bridges,
 * supports W-key station departure for riders, and reclaims abandoned mid-bridge carts.
 */
public final class BridgeMinecartManager {
    public static final String BRIDGE_CART_TAG = "framebound_bridge_cart";
    private static final int REPLENISH_INTERVAL_TICKS = 40;
    private static final long ABANDON_TIMEOUT_TICKS = 200L;
    private static final double STATION_PROXIMITY_SQ = 12.25; // 3.5 blocks
    private static final double LAUNCH_PROXIMITY_SQ = 2.25; // 1.5 blocks
    private static final double LAUNCH_SPEED = 0.85;

    private static final Map<UUID, Long> ABANDONED_SINCE_TICK = new HashMap<>();

    private BridgeMinecartManager() {
    }

    public static void clearRuntimeCache() {
        ABANDONED_SINCE_TICK.clear();
    }

    public static void tick(MinecraftServer server) {
        if (server == null) {
            return;
        }
        ServerLevel memoryLevel = server.getLevel(FrameboundMod.MEMORY_WORLD_KEY);
        if (memoryLevel == null || memoryLevel.players().isEmpty()) {
            return;
        }
        FrameboundSavedData savedData = FrameboundSavedData.get(server);
        long tick = server.getTickCount();

        Set<Integer> activeClusterIds = new HashSet<>();
        for (ServerPlayer player : memoryLevel.players()) {
            Optional<FrameboundSavedData.ActiveClusterState> acOpt = savedData.getActiveCluster(player.getUUID());
            if (acOpt.isEmpty()) {
                continue;
            }
            int clusterIdx = acOpt.get().clusterIndex();
            activeClusterIds.add(clusterIdx);
            if (player.getVehicle() instanceof AbstractMinecart cart
                    && cart.entityTags().contains(BRIDGE_CART_TAG)
                    && player.zza > 0.1f
                    && cart.getDeltaMovement().horizontalDistanceSqr() < 0.0025) {
                savedData.getCluster(clusterIdx).ifPresent(cluster ->
                        tryLaunchFromStation(memoryLevel, cluster, cart));
            }
        }

        if (tick % REPLENISH_INTERVAL_TICKS != 0 || activeClusterIds.isEmpty()) {
            return;
        }

        for (int clusterIdx : activeClusterIds) {
            Optional<FrameboundSavedData.GalleryClusterRecord> clOpt = savedData.getCluster(clusterIdx);
            if (clOpt.isEmpty()) {
                continue;
            }
            for (FrameboundSavedData.GalleryBridgeSpan b : clOpt.get().bridges) {
                if (!b.hasRailway) {
                    continue;
                }
                maintainBridgeCarts(memoryLevel, b, tick);
            }
        }
    }

    private static void tryLaunchFromStation(
            ServerLevel level,
            FrameboundSavedData.GalleryClusterRecord cluster,
            AbstractMinecart cart
    ) {
        for (FrameboundSavedData.GalleryBridgeSpan b : cluster.bridges) {
            if (!b.hasRailway) {
                continue;
            }
            double distStart = cart.position().distanceToSqr(
                    b.railStartX + 0.5, b.railStartY + 0.25, b.railStartZ + 0.5);
            if (distStart <= LAUNCH_PROXIMITY_SQ) {
                cart.setDeltaMovement(b.alongZ ? 0.0 : LAUNCH_SPEED, 0.0, b.alongZ ? LAUNCH_SPEED : 0.0);
                cart.syncVelocity = true;
                level.playSound(null, cart.getX(), cart.getY(), cart.getZ(),
                        SoundEvents.WOODEN_BUTTON_CLICK_ON, SoundSource.BLOCKS, 0.7f, 1.15f);
                return;
            }
            double distEnd = cart.position().distanceToSqr(
                    b.railEndX + 0.5, b.railEndY + 0.25, b.railEndZ + 0.5);
            if (distEnd <= LAUNCH_PROXIMITY_SQ) {
                cart.setDeltaMovement(b.alongZ ? 0.0 : -LAUNCH_SPEED, 0.0, b.alongZ ? -LAUNCH_SPEED : 0.0);
                cart.syncVelocity = true;
                level.playSound(null, cart.getX(), cart.getY(), cart.getZ(),
                        SoundEvents.WOODEN_BUTTON_CLICK_ON, SoundSource.BLOCKS, 0.7f, 1.15f);
                return;
            }
        }
    }

    private static void maintainBridgeCarts(
            ServerLevel level,
            FrameboundSavedData.GalleryBridgeSpan b,
            long tick
    ) {
        AABB bridgeBox = new AABB(
                b.minX - 2, b.minY - 2, b.minZ - 2,
                b.maxX + 3, b.maxY + 3, b.maxZ + 3
        );
        List<AbstractMinecart> carts = level.getEntitiesOfClass(
                AbstractMinecart.class,
                bridgeBox,
                c -> c.isAlive() && c.entityTags().contains(BRIDGE_CART_TAG)
        );

        boolean hasStartCart = false;
        boolean hasEndCart = false;
        int liveCount = carts.size();

        for (AbstractMinecart cart : carts) {
            boolean nearStart = cart.position().distanceToSqr(
                    b.railStartX + 0.5, b.railStartY + 0.25, b.railStartZ + 0.5) <= STATION_PROXIMITY_SQ;
            boolean nearEnd = cart.position().distanceToSqr(
                    b.railEndX + 0.5, b.railEndY + 0.25, b.railEndZ + 0.5) <= STATION_PROXIMITY_SQ;
            if (nearStart) {
                hasStartCart = true;
            }
            if (nearEnd) {
                hasEndCart = true;
            }
            boolean activeOrDocked = cart.isVehicle()
                    || cart.getDeltaMovement().horizontalDistanceSqr() >= 0.0004
                    || nearStart
                    || nearEnd;
            if (activeOrDocked) {
                ABANDONED_SINCE_TICK.remove(cart.getUUID());
            } else {
                long firstSeen = ABANDONED_SINCE_TICK.computeIfAbsent(cart.getUUID(), id -> tick);
                if (tick - firstSeen >= ABANDON_TIMEOUT_TICKS) {
                    cart.discard();
                    ABANDONED_SINCE_TICK.remove(cart.getUUID());
                    liveCount--;
                }
            }
        }

        if (!hasStartCart && liveCount < 2) {
            if (spawnStationCart(level, b.railStartX, b.railStartY, b.railStartZ)) {
                liveCount++;
            }
        }
        if (!hasEndCart && liveCount < 2) {
            spawnStationCart(level, b.railEndX, b.railEndY, b.railEndZ);
        }
    }

    private static boolean spawnStationCart(ServerLevel level, int x, int y, int z) {
        if (!level.areEntitiesLoaded(ChunkPos.pack(x >> 4, z >> 4))) {
            return false;
        }
        BlockPos railPos = new BlockPos(x, y, z);
        if (!level.getBlockState(railPos).is(BlockTags.RAILS)) {
            return false;
        }
        Minecart cart = new Minecart(net.minecraft.world.entity.EntityTypes.MINECART, level);
        cart.setPos(x+0.5,y+0.0625,z+0.5);
        cart.addTag(BRIDGE_CART_TAG);
        cart.setPermanentlyInvulnerable(true);
        return level.addFreshEntity(cart);
    }

    public static void clearClusterCarts(
            ServerLevel memoryLevel,
            FrameboundSavedData.GalleryClusterRecord cluster
    ) {
        if (memoryLevel == null || cluster == null) {
            return;
        }
        for (FrameboundSavedData.GalleryBridgeSpan b : cluster.bridges) {
            AABB box = new AABB(
                    b.minX - 4, b.minY - 4, b.minZ - 4,
                    b.maxX + 5, b.maxY + 5, b.maxZ + 5
            );
            List<AbstractMinecart> carts = memoryLevel.getEntitiesOfClass(
                    AbstractMinecart.class,
                    box,
                    c -> c.entityTags().contains(BRIDGE_CART_TAG)
            );
            for (AbstractMinecart cart : carts) {
                ABANDONED_SINCE_TICK.remove(cart.getUUID());
                cart.discard();
            }
        }
    }
}
