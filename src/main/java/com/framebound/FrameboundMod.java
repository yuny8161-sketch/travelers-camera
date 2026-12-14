package com.framebound;

import com.framebound.network.ModPayloads;
import com.framebound.network.ServerPacketHandlers;
import com.framebound.world.BridgeMinecartManager;
import com.framebound.world.ChunkLightingHelper;
import com.framebound.world.ClusterChunkStreamer;
import com.framebound.world.CreatureSnapshotHelper;
import com.framebound.world.FrameboundSavedData;
import com.framebound.world.FrameLivePlayerTracker;
import com.framebound.world.GalleryClusterManager;
import com.framebound.world.GalleryLinkService;
import com.framebound.world.MemorySnapshotBuilder;
import com.framebound.world.MemorySnapshotCopyQueue;
import com.framebound.world.PaintingCreatureManager;
import com.framebound.world.PaintingViewpointManager;
import com.framebound.world.PhotoTravelService;
import com.framebound.entity.PhotoFrameEntity;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BoneMealItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.FireChargeItem;
import net.minecraft.world.item.FlintAndSteelItem;
import net.minecraft.world.item.HangingEntityItem;
import net.minecraft.world.item.HoeItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ShearsItem;
import net.minecraft.world.item.ShovelItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public class FrameboundMod implements ModInitializer {
    public static final String MOD_ID = "framebound";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public static final ResourceLocation MEMORY_WORLD_ID = ResourceLocation.fromNamespaceAndPath(MOD_ID, "memory_world");
    public static final ResourceKey<Level> MEMORY_WORLD_KEY = ResourceKey.create(Registries.DIMENSION, MEMORY_WORLD_ID);
    public static final ResourceLocation OVERWORLD_ID = ResourceLocation.withDefaultNamespace("overworld");
    private static final Map<UUID, Long> LAST_GALLERY_CROSS_TICK = new HashMap<>();

    public static boolean shouldSuppressFireSpread(ResourceKey<Level> dimension) {
        return MEMORY_WORLD_KEY.equals(dimension);
    }

    @Override
    public void onInitialize() {
        ModDataComponents.register();
        ModBlocks.register();
        ModBlockEntities.register();
        ModEntities.register();
        ModItems.register();
        ModSounds.register();
        ModPayloads.register();
        ServerPacketHandlers.register();
        registerServerEvents();
        LOGGER.info("旅行者相机 (framebound) initialized.");
    }

    private void registerServerEvents() {
        // Sync atmosphere & return anchor state when a player joins
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) ->
                server.execute(() -> PhotoTravelService.syncPlayerStateOnJoin(handler.getPlayer()))
        );

        // Pure peaceful scenery: prevent any uncaptured/wild mob from spawning in memory_world
        ServerEntityEvents.ENTITY_LOAD.register((entity, world) -> {
            if (world.dimension().equals(MEMORY_WORLD_KEY)
                    && entity instanceof Mob mob
                    && !mob.getTags().contains(CreatureSnapshotHelper.SNAPSHOT_MOB_TAG)) {
                mob.discard();
            }
        });

        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            MemorySnapshotCopyQueue.clear();
            FrameLivePlayerTracker.clear();
            PaintingViewpointManager.clearAll();
            PaintingCreatureManager.clearRuntimeCache();
            BridgeMinecartManager.clearRuntimeCache();
            ChunkLightingHelper.clearRuntimeCache();
            GalleryClusterManager.LIGHT_IN_FLIGHT.set(0);
            LAST_GALLERY_CROSS_TICK.clear();
        });

        // Progressive snapshot copy + Memory world boundary exit / gallery cross check
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            MemorySnapshotCopyQueue.tick(server);
            ClusterChunkStreamer.tick(server);
            ChunkLightingHelper.tick(server);
            FrameLivePlayerTracker.tick(server);
            PaintingCreatureManager.tickMemoryCreatures(server);
            com.framebound.world.RedstoneRecovery.tick(server.getLevel(MEMORY_WORLD_KEY));
            BridgeMinecartManager.tick(server);

            ServerLevel memoryLevel = server.getLevel(MEMORY_WORLD_KEY);
            if (memoryLevel == null) {
                return;
            }
            FrameboundSavedData savedData = FrameboundSavedData.get(server);
            long tickCount = server.getTickCount();
            for (ServerPlayer player : ListCopyHelper.copyPlayers(memoryLevel)) {
                Optional<FrameboundSavedData.ActiveClusterState> acOpt = savedData.getActiveCluster(player.getUUID());
                if (acOpt.isPresent()) {
                    FrameboundSavedData.ActiveClusterState ac = acOpt.get();
                    Optional<FrameboundSavedData.GalleryClusterRecord> clOpt = savedData.getCluster(ac.clusterIndex());
                    if (clOpt.isPresent()) {
                        handleClusterPlayerTick(server, memoryLevel, savedData, player, clOpt.get(), ac);
                        continue;
                    }
                    savedData.setActiveCluster(player.getUUID(), null);
                }

                Optional<FrameboundSavedData.MemorySlotData> slotOpt = savedData.getActiveMemorySlot(player.getUUID())
                        .flatMap(savedData::getMemorySlot)
                        .or(() -> savedData.findSlotContaining(player.blockPosition().getX(), player.blockPosition().getZ()));

                if (slotOpt.isEmpty()) {
                    continue;
                }
                FrameboundSavedData.MemorySlotData slot = slotOpt.get();
                long lastCross = LAST_GALLERY_CROSS_TICK.getOrDefault(player.getUUID(), -100L);
                double dx = player.getX() - (slot.centerX + 0.5);
                double dz = player.getZ() - (slot.centerZ + 0.5);
                double signed = MemorySnapshotBuilder.signedDistanceInside(
                        dx,
                        dz,
                        slot.yaw,
                        slot.pitch,
                        slot.maxRange,
                        slot.coreRadius,
                        slot.horizontalAngle
                );
                double exitLimit = slot.cloudRim ? -8.0 : -3.0;
                if (signed < exitLimit || player.getY() < slot.minY - 8.0) {
                    boolean isVoidFall = player.getY() < slot.minY - 8.0;
                    Optional<FrameboundSavedData.ActiveFrameContext> ctxOpt = savedData.getActiveFrame(player.getUUID());
                    if (!isVoidFall && ctxOpt.isPresent() && tickCount - lastCross >= 30) {
                        double yawRad = Math.toRadians(slot.yaw);
                        double fwdX = -Math.sin(yawRad);
                        double fwdZ = Math.cos(yawRad);
                        double rightX = -Math.cos(yawRad);
                        double rightZ = -Math.sin(yawRad);
                        double sidePos = dx * rightX + dz * rightZ;
                        double forwardPos = dx * fwdX + dz * fwdZ;
                        if (Math.abs(sidePos) > 4.0 && Math.abs(sidePos) >= Math.abs(forwardPos) * 0.25) {
                            boolean goRight = sidePos > 0.0;
                            FrameboundSavedData.ActiveFrameContext ctx = ctxOpt.get();
                            PhotoFrameEntity currentFrame = GalleryLinkService.findFrameByUuid(
                                    server, ctx.wallDimension(), ctx.frameEntityId(), ctx.frameX(), ctx.frameY(), ctx.frameZ());
                            PhotoFrameEntity neighbor = GalleryLinkService.findNeighborFrame(currentFrame, goRight);
                            if (neighbor != null) {
                                LAST_GALLERY_CROSS_TICK.put(player.getUUID(), tickCount);
                                PhotoTravelService.crossToNeighborFrame(player, slot, neighbor, goRight);
                                continue;
                            }
                        }
                    }

                    PhotoTravelService.returnToOrigin(
                            player,
                            Component.translatable("message.framebound.left_paper_edge").withStyle(ChatFormatting.GOLD)
                    );
                }
            }
        });

        // View-only lock protection + prevent harvesting/duplicating snapshot terrain blocks
        PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, blockEntity) -> {
            if (!(world instanceof ServerLevel serverLevel) || !serverLevel.dimension().equals(MEMORY_WORLD_KEY)) {
                return true;
            }
            FrameboundSavedData data = FrameboundSavedData.get(serverLevel.getServer());
            if (data.findClusterContainingBridgePos(pos).isPresent()) {
                serverLevel.playSound(null, pos, SoundEvents.WOOD_HIT, SoundSource.BLOCKS, 0.5f, 1.3f);
                player.displayClientMessage(
                        Component.translatable("message.framebound.bridge_protected").withStyle(ChatFormatting.YELLOW),
                        true
                );
                return false;
            }

            Optional<FrameboundSavedData.ClusterIslandHit> clusterHit = data.findClusterIslandAt(pos.getX(), pos.getZ());
            Optional<FrameboundSavedData.MemorySlotData> slotOpt = clusterHit.isPresent()
                    ? data.getMemorySlot(clusterHit.get().island().canonicalSlotIndex)
                    : data.findSlotContaining(pos.getX(), pos.getZ());
            if (slotOpt.isPresent() && slotOpt.get().locked) {
                serverLevel.playSound(null, pos, SoundEvents.WOOD_HIT, SoundSource.BLOCKS, 0.5f, 1.3f);
                player.displayClientMessage(
                        Component.translatable("message.framebound.memory_locked").withStyle(ChatFormatting.YELLOW),
                        true
                );
                return false;
            }
            if (player.isCreative()) {
                if (clusterHit.isPresent()) {
                    GalleryClusterManager.mirrorBlockEditToCanonical(
                            serverLevel, data, clusterHit.get().island(), pos, Blocks.AIR.defaultBlockState(), false);
                }
                return true;
            }
            if (slotOpt.isEmpty()) {
                return true;
            }
            FrameboundSavedData.MemorySlotData slot = slotOpt.get();
            boolean placedByPlayer;
            if (clusterHit.isPresent()) {
                FrameboundSavedData.GalleryIslandNode island = clusterHit.get().island();
                int[] srcDelta = GalleryClusterManager.unrotateOffset(
                        pos.getX() - island.centerX, pos.getZ() - island.centerZ, island.rotation);
                BlockPos canonicalPos = new BlockPos(
                        slot.centerX + srcDelta[0],
                        pos.getY() - (island.centerY - slot.centerY),
                        slot.centerZ + srcDelta[1]
                );
                placedByPlayer = slot.playerPlacedBlocks.contains(canonicalPos.asLong());
                if (placedByPlayer) {
                    GalleryClusterManager.mirrorBlockEditToCanonical(
                            serverLevel, data, island, pos, Blocks.AIR.defaultBlockState(), false);
                    return true;
                }
            } else if (slot.playerPlacedBlocks.remove(pos.asLong())) {
                data.setDirty();
                return true;
            }

            serverLevel.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
            if (clusterHit.isPresent()) {
                GalleryClusterManager.mirrorBlockEditToCanonical(
                        serverLevel, data, clusterHit.get().island(), pos, Blocks.AIR.defaultBlockState(), false);
            }
            serverLevel.sendParticles(ParticleTypes.END_ROD, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                    6, 0.2, 0.2, 0.2, 0.01);
            player.displayClientMessage(
                    Component.translatable("message.framebound.memory_block_dissolved").withStyle(ChatFormatting.GOLD),
                    true
            );
            return false;
        });

        UseBlockCallback.EVENT.register((player, world, hand, hitResult) -> {
            if (!(world instanceof ServerLevel serverLevel) || !serverLevel.dimension().equals(MEMORY_WORLD_KEY)) {
                return InteractionResult.PASS;
            }
            ItemStack stack = player.getItemInHand(hand);
            if (!isWorldModifyingItem(stack.getItem())) {
                return InteractionResult.PASS;
            }
            BlockPos pos = hitResult.getBlockPos();
            if (isSlotLockedAt(serverLevel, pos, player)) {
                player.displayClientMessage(
                        Component.translatable("message.framebound.memory_locked").withStyle(ChatFormatting.YELLOW),
                        true
                );
                return InteractionResult.FAIL;
            }
            return InteractionResult.PASS;
        });

        AttackEntityCallback.EVENT.register((player, world, hand, entity, hitResult) -> {
            if (!(world instanceof ServerLevel serverLevel) || !serverLevel.dimension().equals(MEMORY_WORLD_KEY)) {
                return InteractionResult.PASS;
            }
            if (entity instanceof AbstractMinecart && entity.getTags().contains(BridgeMinecartManager.BRIDGE_CART_TAG)) {
                player.displayClientMessage(
                        Component.translatable("message.framebound.bridge_cart_protected").withStyle(ChatFormatting.YELLOW),
                        true
                );
                return InteractionResult.FAIL;
            }
            if (entity instanceof Mob mob && mob.getTags().contains(CreatureSnapshotHelper.SNAPSHOT_MOB_TAG)) {
                if (isSlotLockedAt(serverLevel, mob.blockPosition(), player)) {
                    player.displayClientMessage(
                            Component.translatable("message.framebound.memory_locked").withStyle(ChatFormatting.YELLOW),
                            true
                    );
                    return InteractionResult.FAIL;
                }
            }
            return InteractionResult.PASS;
        });

        UseItemCallback.EVENT.register((player, world, hand) -> {
            ItemStack stack = player.getItemInHand(hand);
            if (!(world instanceof ServerLevel serverLevel) || !serverLevel.dimension().equals(MEMORY_WORLD_KEY)) {
                return InteractionResultHolder.pass(stack);
            }
            if (!(stack.getItem() instanceof BucketItem)) {
                return InteractionResultHolder.pass(stack);
            }
            if (isSlotLockedAt(serverLevel, player.blockPosition(), player)) {
                player.displayClientMessage(
                        Component.translatable("message.framebound.memory_locked").withStyle(ChatFormatting.YELLOW),
                        true
                );
                return InteractionResultHolder.fail(stack);
            }
            return InteractionResultHolder.pass(stack);
        });
    }

    private static void handleClusterPlayerTick(
            net.minecraft.server.MinecraftServer server,
            ServerLevel memoryLevel,
            FrameboundSavedData savedData,
            ServerPlayer player,
            FrameboundSavedData.GalleryClusterRecord cluster,
            FrameboundSavedData.ActiveClusterState ac
    ) {
        boolean onAnyBridge = false;
        int chosenIndex = -1;
        for (FrameboundSavedData.GalleryBridgeSpan b : cluster.bridges) {
            if (b.containsPlayer(player.getX(), player.getY(), player.getZ())) {
                onAnyBridge = true;
                double primary = b.alongZ ? player.getZ() : player.getX();
                double cross = b.alongZ ? player.getX() : player.getZ();
                double u = com.framebound.world.BridgeAtmosphereMath.bridgeProgress2D(
                        primary, cross, b.gatewayStartX, b.gatewayEndX, b.midX, b.startCross, b.endCross);
                chosenIndex = (u >= 0.5) ? b.rightIndex : b.leftIndex;
                break;
            }
        }

        boolean inAnyIsland = false;
        double bestSigned = Double.NEGATIVE_INFINITY;
        int bestIslandIndex = -1;
        int curMinY = 0;

        for (int i = 0; i < cluster.islands.size(); i++) {
            FrameboundSavedData.GalleryIslandNode island = cluster.islands.get(i);
            Optional<FrameboundSavedData.MemorySlotData> slotOpt = savedData.getMemorySlot(island.canonicalSlotIndex);
            if (slotOpt.isEmpty()) {
                continue;
            }
            FrameboundSavedData.MemorySlotData slot = slotOpt.get();
            if (i == ac.islandIndex()) {
                curMinY = slot.minY + (island.centerY - slot.centerY);
            }
            double signed = MemorySnapshotBuilder.signedDistanceInside(
                    player.getX() - (island.centerX + 0.5),
                    player.getZ() - (island.centerZ + 0.5),
                    island.alignedYaw,
                    slot.pitch,
                    slot.maxRange,
                    slot.coreRadius,
                    slot.horizontalAngle
            );
            double exitLimit = slot.cloudRim ? -8.0 : -3.0;
            if (signed >= exitLimit) {
                inAnyIsland = true;
            }
            if (signed > bestSigned) {
                bestSigned = signed;
                bestIslandIndex = i;
            }
        }

        if (chosenIndex < 0 && inAnyIsland) {
            chosenIndex = bestIslandIndex;
        }

        if (chosenIndex >= 0 && chosenIndex != ac.islandIndex() && chosenIndex < cluster.islands.size()) {
            FrameboundSavedData.GalleryIslandNode nextIsland = cluster.islands.get(chosenIndex);
            Optional<FrameboundSavedData.MemorySlotData> nextSlotOpt = savedData.getMemorySlot(nextIsland.canonicalSlotIndex);
            if (nextSlotOpt.isPresent()) {
                FrameboundSavedData.MemorySlotData nextSlot = nextSlotOpt.get();
                savedData.setActiveCluster(player.getUUID(),
                        new FrameboundSavedData.ActiveClusterState(cluster.clusterIndex, chosenIndex));
                savedData.setActiveMemorySlot(player.getUUID(), nextSlot.slotIndex);
                String banner = Component.translatable("message.framebound.crossed_neighbor", nextIsland.title).getString();
                net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(player,
                        PhotoTravelService.buildClusterAtmospherePayload(
                                savedData, cluster, chosenIndex, nextSlot, banner, true));
                memoryLevel.playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.8f, 1.25f);
                PaintingViewpointManager.syncForPlayer(player);
                PaintingCreatureManager.syncForPlayer(player);
            }
        }

        if ((!inAnyIsland && !onAnyBridge) || player.getY() < curMinY - 12.0) {
            PhotoTravelService.returnToOrigin(
                    player,
                    Component.translatable("message.framebound.left_paper_edge").withStyle(ChatFormatting.GOLD)
            );
        }
    }

    private static boolean isSlotLockedAt(ServerLevel serverLevel, BlockPos pos, net.minecraft.world.entity.player.Player player) {
        FrameboundSavedData data = FrameboundSavedData.get(serverLevel.getServer());
        Optional<FrameboundSavedData.ClusterIslandHit> clusterHit = data.findClusterIslandAt(pos.getX(), pos.getZ());
        if (clusterHit.isPresent()) {
            return data.getMemorySlot(clusterHit.get().island().canonicalSlotIndex)
                    .map(slot -> slot.locked)
                    .orElse(false);
        }
        return data.findSlotContaining(pos.getX(), pos.getZ())
                .or(() -> data.getActiveMemorySlot(player.getUUID()).flatMap(data::getMemorySlot))
                .map(slot -> slot.locked)
                .orElse(false);
    }

    private static boolean isWorldModifyingItem(Item item) {
        return item instanceof BlockItem
                || item instanceof BucketItem
                || item instanceof FlintAndSteelItem
                || item instanceof FireChargeItem
                || item instanceof BoneMealItem
                || item instanceof ShovelItem
                || item instanceof HoeItem
                || item instanceof AxeItem
                || item instanceof ShearsItem
                || item instanceof HangingEntityItem;
    }

    private static final class ListCopyHelper {
        static java.util.List<ServerPlayer> copyPlayers(ServerLevel level) {
            return java.util.List.copyOf(level.players());
        }
    }
}
