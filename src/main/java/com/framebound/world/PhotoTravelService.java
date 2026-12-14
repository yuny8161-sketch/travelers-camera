package com.framebound.world;

import com.framebound.FrameboundMod;
import com.framebound.PhotoKind;
import com.framebound.PhotoMetadata;
import com.framebound.entity.PhotoFrameEntity;
import com.framebound.network.MemoryAtmospherePayload;
import com.framebound.network.ModPayloads;
import com.framebound.network.ReturnStatusPayload;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public final class PhotoTravelService {
    private PhotoTravelService() {
    }

    public static void enterPhoto(ServerPlayer player, PhotoMetadata photo) {
        FrameboundSavedData savedData = FrameboundSavedData.get(player.level().getServer());
        savedData.setActiveFrame(player.getUUID(), null);
        savedData.setActiveCluster(player.getUUID(), null);
        enterPhotoInternal(player, photo, "", "");
    }

    public static void enterPhotoFromFrame(ServerPlayer player, PhotoMetadata photo, PhotoFrameEntity frame, boolean walk) {
        var oldLevel = player.level();
        Vec3 before = player.position();
        enterPhotoFromFrame(player, photo, frame);
        if (!walk || (player.level()==oldLevel && before.equals(player.position()))) return;
        ServerLevel level = player.level();
        Vec3 direction = Vec3.directionFromRotation(0, player.getYRot());
        // Check the swept footprint, including the braking distance beyond the first step.
        var path = player.getBoundingBox().expandTowards(direction.scale(1.25));
        if (!level.noCollision(player,path) || !level.getWorldBorder().isWithinBounds(path)) return;
        for (var pos : net.minecraft.core.BlockPos.betweenClosed(
                net.minecraft.core.BlockPos.containing(path.minX,path.minY-.05,path.minZ),
                net.minecraft.core.BlockPos.containing(path.maxX,path.maxY,path.maxZ))) {
            if (!level.hasChunkAt(pos) || !level.getFluidState(pos).isEmpty()) return;
            var state = level.getBlockState(pos);
            if (pos.getY()<path.minY-.051 && !state.isFaceSturdy(level,pos,net.minecraft.core.Direction.UP)) return;
            if (state.is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK)
                    || state.is(net.minecraft.tags.BlockTags.FIRE) || state.is(net.minecraft.tags.BlockTags.CAMPFIRES)
                    || state.is(net.minecraft.world.level.block.Blocks.CACTUS)) return;
        }
        player.setDeltaMovement(direction.scale(.18));
        player.syncVelocity = true;
    }

    public static void enterPhotoFromFrame(ServerPlayer player, PhotoMetadata photo, PhotoFrameEntity frame) {
        MinecraftServer server = player.level().getServer();
        FrameboundSavedData savedData = FrameboundSavedData.get(server);
        Vec3 framePos = frame.position();
        if (frame.level() instanceof ServerLevel frameLevel) {
            broadcastVisualEffect(frameLevel, framePos.x, framePos.y, framePos.z, 48.0,
                    new ModPayloads.VisualEffectPayload(
                            ModPayloads.VisualEffectKind.FRAME_RIPPLE,
                            framePos.x, framePos.y, framePos.z,
                            frame.getYRot(), 0.0f,
                            frame.getFrameSize().widthBlocks(),
                            frame.getFrameSize().heightBlocks(),
                            frame.getId(),
                            0xFFD97D
                    ));
        }
        savedData.setActiveFrame(player.getUUID(), new FrameboundSavedData.ActiveFrameContext(
                frame.level().dimension().identifier(),
                frame.getUUID(),
                framePos.x,
                framePos.y,
                framePos.z
        ));

        if (photo.kind().isMemorySlice()) {
            Optional<FrameboundSavedData.GalleryClusterRecord> clusterOpt =
                    GalleryClusterManager.ensureClusterForWallFrame(server, frame);
            if (clusterOpt.isPresent()) {
                FrameboundSavedData.GalleryClusterRecord cluster = clusterOpt.get();
                int islandIdx = cluster.findIslandIndexByWallFrame(frame.getUUID());
                ServerLevel memoryLevel = server.getLevel(FrameboundMod.MEMORY_WORLD_KEY);
                if (islandIdx >= 0 && memoryLevel != null) {
                    FrameboundSavedData.GalleryIslandNode island = cluster.islands.get(islandIdx);
                    Optional<FrameboundSavedData.MemorySlotData> slotOpt = savedData.getMemorySlot(island.canonicalSlotIndex);
                    if (slotOpt.isPresent()) {
                        FrameboundSavedData.MemorySlotData slot = slotOpt.get();
                        if (!MemorySnapshotBackup.hasBackup(server, slot.slotIndex)
                                && !MemorySnapshotCopyQueue.isSlotPending(slot.slotIndex)) {
                            MemorySnapshotBackup.saveSlotBackup(server, memoryLevel, slot);
                        }
                        if (!slot.lightRepaired && !MemorySnapshotCopyQueue.isSlotPending(slot.slotIndex)) {
                            slot.lightRepaired = true;
                            savedData.setDirty();
                            ChunkLightingHelper.queueRegionRepair(
                                    slot.minX >> 4, slot.maxX >> 4,
                                    slot.minZ >> 4, slot.maxZ >> 4
                            );
                        }
                        recordOrigin(player, savedData);

                        Vec3 target = new Vec3(island.centerX + 0.5, island.centerY, island.centerZ + 0.5);
                        teleportPlayer(player, memoryLevel, target, island.alignedYaw, photo.pitch());
                        savedData.setActiveMemorySlot(player.getUUID(), slot.slotIndex);
                        savedData.setActiveCluster(player.getUUID(),
                                new FrameboundSavedData.ActiveClusterState(cluster.clusterIndex, islandIdx));

                        String summary = savedData.getReturnAnchor(player.getUUID())
                                .map(FrameboundSavedData.ReturnAnchor::summary).orElse("");
                        ServerPlayNetworking.send(player, buildClusterAtmospherePayload(
                                savedData, cluster, islandIdx, slot, photo.title(), true));
                        ServerPlayNetworking.send(player, new ReturnStatusPayload(true, summary));

                        memoryLevel.playSound(null, target.x, target.y, target.z,
                                SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.0f, 1.15f);
                        ServerPlayNetworking.send(player, new ModPayloads.VisualEffectPayload(
                                ModPayloads.VisualEffectKind.ENTER_PAINTING,
                                target.x, target.y, target.z,
                                island.alignedYaw, photo.pitch(),
                                1.0f, 0.0f, -1,
                                photo.kind() == PhotoKind.LIVING ? 0x72F0AD : 0xF5D27A
                        ));
                        PaintingViewpointManager.syncForPlayer(player);
                        PaintingCreatureManager.syncForPlayer(player);
                        return;
                    }
                }
            }
        }

        savedData.setActiveCluster(player.getUUID(), null);
        PhotoFrameEntity leftNeighbor = GalleryLinkService.findNeighborFrame(frame, false);
        PhotoFrameEntity rightNeighbor = GalleryLinkService.findNeighborFrame(frame, true);
        String leftTitle = leftNeighbor != null && leftNeighbor.getPhotoMetadata() != null
                ? leftNeighbor.getPhotoMetadata().title() : "";
        String rightTitle = rightNeighbor != null && rightNeighbor.getPhotoMetadata() != null
                ? rightNeighbor.getPhotoMetadata().title() : "";
        enterPhotoInternal(player, photo, leftTitle, rightTitle);
    }

    private static void enterPhotoInternal(
            ServerPlayer player,
            PhotoMetadata photo,
            String leftNeighborTitle,
            String rightNeighborTitle
    ) {
        MinecraftServer server = player.level().getServer();
        FrameboundSavedData savedData = FrameboundSavedData.get(server);

        if (photo.kind().isMemorySlice()) {
            Optional<FrameboundSavedData.MemorySlotData> slotOpt = savedData.getMemorySlot(photo.memorySlot());
            ServerLevel memoryLevel = server.getLevel(FrameboundMod.MEMORY_WORLD_KEY);
            if (slotOpt.isEmpty() || memoryLevel == null) {
                player.sendOverlayMessage(Component.translatable("message.framebound.memory_missing").withStyle(ChatFormatting.RED));
                return;
            }
            FrameboundSavedData.MemorySlotData slot = slotOpt.get();

            // Lazy backup for legacy paintings created before backups existed
            if (!MemorySnapshotBackup.hasBackup(server, slot.slotIndex)
                    && !MemorySnapshotCopyQueue.isSlotPending(slot.slotIndex)) {
                MemorySnapshotBackup.saveSlotBackup(server, memoryLevel, slot);
            }
            // One-time repair for legacy unlit chunks saved before two-stage light engine init
            if (!slot.lightRepaired && !MemorySnapshotCopyQueue.isSlotPending(slot.slotIndex)) {
                slot.lightRepaired = true;
                savedData.setDirty();
                ChunkLightingHelper.queueRegionRepair(
                        slot.minX >> 4, slot.maxX >> 4,
                        slot.minZ >> 4, slot.maxZ >> 4
                );
            }

            recordOrigin(player, savedData);

            Vec3 target = new Vec3(slot.centerX + 0.5, slot.centerY, slot.centerZ + 0.5);
            teleportPlayer(player, memoryLevel, target, photo.yaw(), photo.pitch());
            savedData.setActiveMemorySlot(player.getUUID(), slot.slotIndex);

            String summary = savedData.getReturnAnchor(player.getUUID()).map(FrameboundSavedData.ReturnAnchor::summary).orElse("");
            ServerPlayNetworking.send(player, buildAtmospherePayload(slot, photo.title(), true, leftNeighborTitle, rightNeighborTitle));
            ServerPlayNetworking.send(player, new ReturnStatusPayload(true, summary));

            memoryLevel.playSound(null, target.x, target.y, target.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.0f, 1.15f);
            ServerPlayNetworking.send(player, new ModPayloads.VisualEffectPayload(
                    ModPayloads.VisualEffectKind.ENTER_PAINTING,
                    target.x, target.y, target.z,
                    photo.yaw(), photo.pitch(),
                    1.0f, 0.0f, -1,
                    photo.kind() == PhotoKind.LIVING ? 0x72F0AD : 0xF5D27A
            ));
            PaintingViewpointManager.syncForPlayer(player);
            PaintingCreatureManager.syncForPlayer(player);
        } else {
            ResourceKey<Level> targetKey = ResourceKey.create(Registries.DIMENSION, photo.sourceDimension());
            ServerLevel targetLevel = server.getLevel(targetKey);
            if (targetLevel == null) {
                player.sendOverlayMessage(Component.translatable("message.framebound.dimension_missing").withStyle(ChatFormatting.RED));
                return;
            }

            boolean allowAir = player.isCreative() || player.isSpectator();
            Optional<Vec3> safePos = SafeTeleportHelper.findSafeSpot(targetLevel, photo.x(), photo.y(), photo.z(), allowAir);
            if (safePos.isEmpty()) {
                player.sendOverlayMessage(Component.translatable("message.framebound.warp_blocked").withStyle(ChatFormatting.RED));
                return;
            }

            recordOrigin(player, savedData);

            Vec3 target = safePos.get();
            teleportPlayer(player, targetLevel, target, photo.yaw(), photo.pitch());
            if (player.isCreative() && !SafeTeleportHelper.hasSolidOrWaterFloor(targetLevel, BlockPos.containing(target))) {
                player.getAbilities().flying = true;
                player.onUpdateAbilities();
            }
            savedData.setActiveMemorySlot(player.getUUID(), null);

            String summary = savedData.getReturnAnchor(player.getUUID()).map(FrameboundSavedData.ReturnAnchor::summary).orElse("");
            ServerPlayNetworking.send(player, MemoryAtmospherePayload.inactiveWithBanner(photo.title()));
            ServerPlayNetworking.send(player, new ReturnStatusPayload(true, summary));

            targetLevel.playSound(null, target.x, target.y, target.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.8f, 1.2f);
            ServerPlayNetworking.send(player, new ModPayloads.VisualEffectPayload(
                    ModPayloads.VisualEffectKind.ENTER_PAINTING,
                    target.x, target.y, target.z,
                    photo.yaw(), photo.pitch(),
                    1.0f, 0.0f, -1, 0x7EDBFF
            ));
        }
    }

    public static void crossToNeighborFrame(
            ServerPlayer player,
            FrameboundSavedData.MemorySlotData fromSlot,
            PhotoFrameEntity neighbor,
            boolean exitedRight
    ) {
        PhotoMetadata neighborPhoto = neighbor.getPhotoMetadata();
        if (neighborPhoto == null) {
            return;
        }
        if (neighborPhoto.kind() != PhotoKind.MEMORY && neighborPhoto.kind() != PhotoKind.LIVING) {
            enterPhotoFromFrame(player, neighborPhoto, neighbor);
            return;
        }

        MinecraftServer server = player.level().getServer();
        FrameboundSavedData savedData = FrameboundSavedData.get(server);
        Optional<FrameboundSavedData.MemorySlotData> toSlotOpt = savedData.getMemorySlot(neighborPhoto.memorySlot());
        ServerLevel memoryLevel = server.getLevel(FrameboundMod.MEMORY_WORLD_KEY);
        if (toSlotOpt.isEmpty() || memoryLevel == null) {
            return;
        }
        FrameboundSavedData.MemorySlotData toSlot = toSlotOpt.get();
        if (!MemorySnapshotBackup.hasBackup(server, toSlot.slotIndex)
                && !MemorySnapshotCopyQueue.isSlotPending(toSlot.slotIndex)) {
            MemorySnapshotBackup.saveSlotBackup(server, memoryLevel, toSlot);
        }

        GalleryLinkService.CrossTarget cross = GalleryLinkService.computeCrossEntryTarget(
                fromSlot, toSlot, player.getX(), player.getZ(), player.getYRot(), exitedRight
        );
        boolean allowAir = player.isCreative() || player.isSpectator();
        Vec3 target = SafeTeleportHelper.findSafeSpot(memoryLevel, cross.x(), toSlot.centerY, cross.z(), allowAir)
                .orElse(new Vec3(toSlot.centerX + 0.5, toSlot.centerY, toSlot.centerZ + 0.5));

        teleportPlayer(player, memoryLevel, target, cross.yaw(), player.getXRot());
        if (player.isCreative() && !SafeTeleportHelper.hasSolidOrWaterFloor(memoryLevel, BlockPos.containing(target))) {
            player.getAbilities().flying = true;
            player.onUpdateAbilities();
        }

        Vec3 framePos = neighbor.position();
        savedData.setActiveFrame(player.getUUID(), new FrameboundSavedData.ActiveFrameContext(
                neighbor.level().dimension().identifier(),
                neighbor.getUUID(),
                framePos.x,
                framePos.y,
                framePos.z
        ));
        savedData.setActiveMemorySlot(player.getUUID(), toSlot.slotIndex);
        savedData.setActiveCluster(player.getUUID(), null);

        PhotoFrameEntity leftNeighbor = GalleryLinkService.findNeighborFrame(neighbor, false);
        PhotoFrameEntity rightNeighbor = GalleryLinkService.findNeighborFrame(neighbor, true);
        String leftTitle = leftNeighbor != null && leftNeighbor.getPhotoMetadata() != null
                ? leftNeighbor.getPhotoMetadata().title() : "";
        String rightTitle = rightNeighbor != null && rightNeighbor.getPhotoMetadata() != null
                ? rightNeighbor.getPhotoMetadata().title() : "";

        String banner = Component.translatable("message.framebound.crossed_neighbor", neighborPhoto.title()).getString();
        ServerPlayNetworking.send(player, buildAtmospherePayload(toSlot, banner, true, leftTitle, rightTitle));

        memoryLevel.playSound(null, target.x, target.y, target.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.9f, 1.3f);
        ServerPlayNetworking.send(player, new ModPayloads.VisualEffectPayload(
                ModPayloads.VisualEffectKind.ENTER_PAINTING,
                target.x, target.y, target.z,
                cross.yaw(), player.getXRot(),
                0.55f, 0.0f, -1, 0xF5D27A
        ));
        PaintingViewpointManager.syncForPlayer(player);
        PaintingCreatureManager.syncForPlayer(player);
    }

    public static void returnToOrigin(ServerPlayer player, Component feedback) {
        MinecraftServer server = player.level().getServer();
        FrameboundSavedData savedData = FrameboundSavedData.get(server);
        boolean inMemoryWorld = player.level().dimension().equals(FrameboundMod.MEMORY_WORLD_KEY);
        Optional<FrameboundSavedData.ReturnAnchor> anchorOpt = savedData.getReturnAnchor(player.getUUID());
        FrameboundSavedData.ReturnAnchor validAnchor = (anchorOpt.isPresent()
                && isValidReturnDimension(anchorOpt.get().dimension()))
                ? anchorOpt.get()
                : null;
        if (validAnchor == null && !inMemoryWorld) {
            player.sendOverlayMessage(Component.translatable("message.framebound.no_return_anchor").withStyle(ChatFormatting.YELLOW));
            return;
        }

        ServerLevel targetLevel = null;
        float destYaw = player.getYRot();
        float destPitch = player.getXRot();
        if (validAnchor != null) {
            ResourceKey<Level> dimKey = ResourceKey.create(Registries.DIMENSION, validAnchor.dimension());
            ServerLevel anchoredLevel = server.getLevel(dimKey);
            if (anchoredLevel != null && !anchoredLevel.dimension().equals(FrameboundMod.MEMORY_WORLD_KEY)) {
                targetLevel = anchoredLevel;
            }
            destYaw = validAnchor.yaw();
            destPitch = validAnchor.pitch();
        }

        boolean allowAir = player.isCreative() || player.isSpectator();
        // Frame and island context describe what is being viewed, not where the trip began.
        Vec3 dest = validAnchor != null && targetLevel != null
                ? SafeTeleportHelper.findSafeSpot(targetLevel, validAnchor.x(), validAnchor.y(), validAnchor.z(), allowAir)
                        .orElse(null)
                : null;

        Optional<FrameboundSavedData.ActiveClusterState> acOpt = savedData.getActiveCluster(player.getUUID());
        PhotoFrameEntity returnRippleFrame = null;
        if (dest == null && acOpt.isPresent()) {
            FrameboundSavedData.ActiveClusterState ac = acOpt.get();
            Optional<FrameboundSavedData.GalleryClusterRecord> clOpt = savedData.getCluster(ac.clusterIndex());
            if (clOpt.isPresent()
                    && isValidReturnDimension(clOpt.get().wallDimension)
                    && ac.islandIndex() >= 0
                    && ac.islandIndex() < clOpt.get().islands.size()) {
                FrameboundSavedData.GalleryClusterRecord cl = clOpt.get();
                FrameboundSavedData.GalleryIslandNode island = cl.islands.get(ac.islandIndex());
                ServerLevel wallLevel = server.getLevel(ResourceKey.create(Registries.DIMENSION, cl.wallDimension));
                if (wallLevel != null && !wallLevel.dimension().equals(FrameboundMod.MEMORY_WORLD_KEY)) {
                    double rx = island.wallX + island.wallFacing.getStepX() * 1.35;
                    double rz = island.wallZ + island.wallFacing.getStepZ() * 1.35;
                    double ry = Math.floor(island.wallY - 0.5);
                    Optional<Vec3> safe = SafeTeleportHelper.findSafeSpot(wallLevel, rx, ry, rz, allowAir);
                    if (safe.isPresent()) {
                        targetLevel = wallLevel;
                        dest = safe.get();
                        destYaw = island.wallFacing.toYRot();
                        destPitch = 0.0f;
                        returnRippleFrame = GalleryLinkService.findFrameByUuid(
                                server, cl.wallDimension, island.wallFrameId, island.wallX, island.wallY, island.wallZ);
                    }
                }
            }
        }

        Optional<FrameboundSavedData.ActiveFrameContext> frameCtxOpt = savedData.getActiveFrame(player.getUUID());
        if (dest == null && frameCtxOpt.isPresent()) {
            FrameboundSavedData.ActiveFrameContext ctx = frameCtxOpt.get();
            if (isValidReturnDimension(ctx.wallDimension())) {
                PhotoFrameEntity frame = GalleryLinkService.findFrameByUuid(
                        server, ctx.wallDimension(), ctx.frameEntityId(), ctx.frameX(), ctx.frameY(), ctx.frameZ());
                if (frame != null && frame.level() instanceof ServerLevel frameLevel
                        && !frameLevel.dimension().equals(FrameboundMod.MEMORY_WORLD_KEY)) {
                    Vec3 frameCenter = frame.getBoundingBox().getCenter();
                    double rx = frameCenter.x + frame.getDirection().getStepX() * 1.35;
                    double rz = frameCenter.z + frame.getDirection().getStepZ() * 1.35;
                    double ry = Math.floor(frame.getBoundingBox().minY);
                    Optional<Vec3> frameSafe = SafeTeleportHelper.findSafeSpot(frameLevel, rx, ry, rz, allowAir);
                    if (frameSafe.isPresent()) {
                        targetLevel = frameLevel;
                        dest = frameSafe.get();
                        destYaw = frame.getDirection().toYRot();
                        destPitch = 0.0f;
                        returnRippleFrame = frame;
                    }
                }
            }
        }

        if (dest != null && returnRippleFrame == null && frameCtxOpt.isPresent()) {
            var ctx = frameCtxOpt.get();
            if (ctx.wallDimension().equals(targetLevel.dimension().identifier())
                    && dest.distanceToSqr(ctx.frameX(), ctx.frameY(), ctx.frameZ()) < 64) {
                returnRippleFrame = GalleryLinkService.findFrameByUuid(server, ctx.wallDimension(),
                        ctx.frameEntityId(), ctx.frameX(), ctx.frameY(), ctx.frameZ());
            }
        }
        if (dest == null || targetLevel == null || targetLevel.dimension().equals(FrameboundMod.MEMORY_WORLD_KEY)) {
            FallbackSpawn fallback = resolveNonMemoryFallback(server, player, allowAir);
            targetLevel = fallback.level();
            dest = fallback.pos();
            destYaw = fallback.yaw();
            destPitch = fallback.pitch();
        }

        teleportPlayer(player, targetLevel, dest, destYaw, destPitch);
        if (player.isCreative() && !SafeTeleportHelper.hasSolidOrWaterFloor(targetLevel, BlockPos.containing(dest))) {
            player.getAbilities().flying = true;
            player.onUpdateAbilities();
        }
        savedData.clearReturnAnchor(player.getUUID());
        savedData.setActiveMemorySlot(player.getUUID(), null);
        savedData.setActiveFrame(player.getUUID(), null);
        savedData.setActiveCluster(player.getUUID(), null);

        ServerPlayNetworking.send(player, MemoryAtmospherePayload.inactiveNoBanner());
        ServerPlayNetworking.send(player, new ReturnStatusPayload(false, ""));

        targetLevel.playSound(null, dest.x, dest.y, dest.z, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.9f, 1.0f);

        ServerPlayNetworking.send(player, new ModPayloads.VisualEffectPayload(
                ModPayloads.VisualEffectKind.RETURN_ORIGIN,
                dest.x, dest.y, dest.z,
                destYaw, destPitch,
                1.0f, 0.0f, -1, 0xF2C96E
        ));
        if (returnRippleFrame != null && returnRippleFrame.level() == targetLevel) {
            Vec3 fp = returnRippleFrame.position();
            broadcastVisualEffect(targetLevel, fp.x, fp.y, fp.z, 48.0,
                    new ModPayloads.VisualEffectPayload(
                            ModPayloads.VisualEffectKind.FRAME_RIPPLE,
                            fp.x, fp.y, fp.z,
                            returnRippleFrame.getYRot(), 0.0f,
                            returnRippleFrame.getFrameSize().widthBlocks(),
                            returnRippleFrame.getFrameSize().heightBlocks(),
                            returnRippleFrame.getId(),
                            0xF2C96E
                    ));
        }

        if (feedback != null) {
            player.sendOverlayMessage(feedback);
        }
    }

    public static void broadcastVisualEffect(
            ServerLevel level,
            double x,
            double y,
            double z,
            double radius,
            ModPayloads.VisualEffectPayload payload
    ) {
        if (level == null || payload == null) {
            return;
        }
        double radiusSq = radius * radius;
        for (ServerPlayer viewer : level.players()) {
            if (viewer.distanceToSqr(x, y, z) <= radiusSq) {
                ServerPlayNetworking.send(viewer, payload);
            }
        }
    }

    public static void syncPlayerStateOnJoin(ServerPlayer player) {
        FrameboundSavedData savedData = FrameboundSavedData.get(player.level().getServer());
        boolean inMemoryWorld = player.level().dimension().equals(FrameboundMod.MEMORY_WORLD_KEY);
        Optional<FrameboundSavedData.ReturnAnchor> anchor = savedData.getReturnAnchor(player.getUUID());
        boolean hasReturn = (anchor.isPresent() && isValidReturnDimension(anchor.get().dimension())) || inMemoryWorld;
        String originSummary = (anchor.isPresent() && isValidReturnDimension(anchor.get().dimension()))
                ? anchor.get().summary() : "";
        ServerPlayNetworking.send(player, new ReturnStatusPayload(hasReturn, originSummary));

        if (player.level().dimension().equals(FrameboundMod.MEMORY_WORLD_KEY)) {
            Optional<FrameboundSavedData.ClusterIslandHit> clusterHit = savedData.findClusterIslandAt(
                    player.blockPosition().getX(), player.blockPosition().getZ());
            if (clusterHit.isPresent()) {
                FrameboundSavedData.ClusterIslandHit hit = clusterHit.get();
                Optional<FrameboundSavedData.MemorySlotData> slotOpt = savedData.getMemorySlot(hit.island().canonicalSlotIndex);
                if (slotOpt.isPresent()) {
                    FrameboundSavedData.MemorySlotData slot = slotOpt.get();
                    savedData.setActiveMemorySlot(player.getUUID(), slot.slotIndex);
                    savedData.setActiveCluster(player.getUUID(),
                            new FrameboundSavedData.ActiveClusterState(hit.cluster().clusterIndex, hit.islandIndex()));
                    ServerPlayNetworking.send(player, buildClusterAtmospherePayload(
                            savedData, hit.cluster(), hit.islandIndex(), slot, slot.title, false));
                    net.minecraft.world.level.ChunkPos pChunk = player.chunkPosition();
                    ChunkLightingHelper.queueRegionRepair(
                            pChunk.x() - 6, pChunk.x() + 6, pChunk.z() - 6, pChunk.z() + 6);
                    PaintingViewpointManager.syncForPlayer(player);
                    PaintingCreatureManager.syncForPlayer(player);
                    return;
                }
            }

            Optional<FrameboundSavedData.MemorySlotData> slotOpt = savedData.getActiveMemorySlot(player.getUUID())
                    .flatMap(savedData::getMemorySlot)
                    .or(() -> savedData.findSlotContaining(player.blockPosition().getX(), player.blockPosition().getZ()));

            if (slotOpt.isPresent()) {
                FrameboundSavedData.MemorySlotData slot = slotOpt.get();
                savedData.setActiveMemorySlot(player.getUUID(), slot.slotIndex);
                if (!slot.lightRepaired && !MemorySnapshotCopyQueue.isSlotPending(slot.slotIndex)) {
                    slot.lightRepaired = true;
                    savedData.setDirty();
                    ChunkLightingHelper.queueRegionRepair(
                            slot.minX >> 4, slot.maxX >> 4,
                            slot.minZ >> 4, slot.maxZ >> 4
                    );
                }
                ServerPlayNetworking.send(player, buildAtmospherePayload(player.level().getServer(), player, slot, slot.title, false));
                PaintingViewpointManager.syncForPlayer(player);
                PaintingCreatureManager.syncForPlayer(player);
                return;
            }
        }
        ServerPlayNetworking.send(player, MemoryAtmospherePayload.inactiveNoBanner());
    }

    public static MemoryAtmospherePayload buildAtmospherePayload(
            MinecraftServer server,
            ServerPlayer player,
            FrameboundSavedData.MemorySlotData slot,
            String title,
            boolean showBanner
    ) {
        String leftTitle = "";
        String rightTitle = "";
        if (server != null && player != null) {
            FrameboundSavedData data = FrameboundSavedData.get(server);
            Optional<FrameboundSavedData.ActiveFrameContext> ctxOpt = data.getActiveFrame(player.getUUID());
            if (ctxOpt.isPresent()) {
                FrameboundSavedData.ActiveFrameContext ctx = ctxOpt.get();
                PhotoFrameEntity frame = GalleryLinkService.findFrameByUuid(
                        server, ctx.wallDimension(), ctx.frameEntityId(), ctx.frameX(), ctx.frameY(), ctx.frameZ());
                if (frame != null) {
                    PhotoFrameEntity left = GalleryLinkService.findNeighborFrame(frame, false);
                    PhotoFrameEntity right = GalleryLinkService.findNeighborFrame(frame, true);
                    if (left != null && left.getPhotoMetadata() != null) {
                        leftTitle = left.getPhotoMetadata().title();
                    }
                    if (right != null && right.getPhotoMetadata() != null) {
                        rightTitle = right.getPhotoMetadata().title();
                    }
                }
            }
        }
        return buildAtmospherePayload(slot, title, showBanner, leftTitle, rightTitle);
    }

    public static MemoryAtmospherePayload buildAtmospherePayload(
            FrameboundSavedData.MemorySlotData slot,
            String title,
            boolean showBanner
    ) {
        return buildAtmospherePayload(slot, title, showBanner, "", "");
    }

    public static MemoryAtmospherePayload buildAtmospherePayload(
            FrameboundSavedData.MemorySlotData slot,
            String title,
            boolean showBanner,
            String leftNeighborTitle,
            String rightNeighborTitle
    ) {
        return buildAtmospherePayload(
                slot, slot.centerX, slot.centerZ, slot.yaw,
                title, showBanner, leftNeighborTitle, rightNeighborTitle
        );
    }

    public static MemoryAtmospherePayload buildAtmospherePayload(
            FrameboundSavedData.MemorySlotData slot,
            int centerX,
            int centerZ,
            float yaw,
            String title,
            boolean showBanner,
            String leftNeighborTitle,
            String rightNeighborTitle
    ) {
        return buildAtmospherePayload(
                slot, centerX, centerZ, yaw, title, showBanner,
                leftNeighborTitle, rightNeighborTitle, "", "", List.of()
        );
    }

    public static MemoryAtmospherePayload buildAtmospherePayload(
            FrameboundSavedData.MemorySlotData slot,
            int centerX,
            int centerZ,
            float yaw,
            String title,
            boolean showBanner,
            String leftNeighborTitle,
            String rightNeighborTitle,
            String upNeighborTitle,
            String downNeighborTitle,
            List<MemoryAtmospherePayload.BridgeTransitionInfo> adjacentBridges
    ) {
        int rad = Math.max(slot.maxRange, slot.coreRadius) + 8;
        return new MemoryAtmospherePayload(
                true,
                slot.slotIndex,
                centerX,
                centerZ,
                centerX - rad,
                centerX + rad,
                centerZ - rad,
                centerZ + rad,
                yaw,
                slot.pitch,
                slot.zoom,
                slot.fovDegrees,
                slot.maxRange,
                slot.coreRadius,
                slot.horizontalAngle,
                slot.cloudRim,
                slot.biomeId,
                slot.fixedDayTime,
                slot.rainLevel,
                slot.thunderLevel,
                title,
                showBanner,
                slot.locked,
                slot.weatherMode,
                slot.filter,
                slot.applyFilterInWorld,
                slot.photoId,
                leftNeighborTitle != null ? leftNeighborTitle : "",
                rightNeighborTitle != null ? rightNeighborTitle : "",
                upNeighborTitle != null ? upNeighborTitle : "",
                downNeighborTitle != null ? downNeighborTitle : "",
                adjacentBridges != null ? List.copyOf(adjacentBridges) : List.of()
        );
    }

    public static MemoryAtmospherePayload buildClusterAtmospherePayload(
            FrameboundSavedData savedData,
            FrameboundSavedData.GalleryClusterRecord cluster,
            int islandIdx,
            FrameboundSavedData.MemorySlotData slot,
            String title,
            boolean showBanner
    ) {
        FrameboundSavedData.GalleryIslandNode island = cluster.islands.get(islandIdx);
        List<String> leftTitles = new ArrayList<>();
        List<String> rightTitles = new ArrayList<>();
        List<String> upTitles = new ArrayList<>();
        List<String> downTitles = new ArrayList<>();
        List<MemoryAtmospherePayload.BridgeTransitionInfo> adjacentBridges = new ArrayList<>();

        for (FrameboundSavedData.GalleryBridgeSpan b : cluster.bridges) {
            if (b.leftIndex < 0 || b.leftIndex >= cluster.islands.size()
                    || b.rightIndex < 0 || b.rightIndex >= cluster.islands.size()) {
                continue;
            }
            if (b.leftIndex == islandIdx) {
                FrameboundSavedData.GalleryIslandNode other = cluster.islands.get(b.rightIndex);
                FrameboundSavedData.MemorySlotData otherSlot = savedData.getMemorySlot(other.canonicalSlotIndex).orElse(slot);
                adjacentBridges.add(toBridgeTransitionInfo(b, slot, otherSlot));
                if (b.alongZ) {
                    downTitles.add(other.title);
                } else {
                    rightTitles.add(other.title);
                }
            } else if (b.rightIndex == islandIdx) {
                FrameboundSavedData.GalleryIslandNode other = cluster.islands.get(b.leftIndex);
                FrameboundSavedData.MemorySlotData otherSlot = savedData.getMemorySlot(other.canonicalSlotIndex).orElse(slot);
                adjacentBridges.add(toBridgeTransitionInfo(b, otherSlot, slot));
                if (b.alongZ) {
                    upTitles.add(other.title);
                } else {
                    leftTitles.add(other.title);
                }
            }
        }

        return buildAtmospherePayload(
                slot,
                island.centerX,
                island.centerZ,
                island.alignedYaw,
                title,
                showBanner,
                String.join(" / ", leftTitles),
                String.join(" / ", rightTitles),
                String.join(" / ", upTitles),
                String.join(" / ", downTitles),
                adjacentBridges
        );
    }

    private static MemoryAtmospherePayload.BridgeTransitionInfo toBridgeTransitionInfo(
            FrameboundSavedData.GalleryBridgeSpan b,
            FrameboundSavedData.MemorySlotData leftSlot,
            FrameboundSavedData.MemorySlotData rightSlot
    ) {
        return new MemoryAtmospherePayload.BridgeTransitionInfo(
                true,
                b.alongZ,
                b.gatewayStartX,
                b.gatewayEndX,
                b.midX,
                b.startCross,
                b.endCross,
                b.minY,
                b.maxY,
                b.minZ,
                b.maxZ,
                leftSlot.fixedDayTime,
                rightSlot.fixedDayTime,
                leftSlot.rainLevel,
                rightSlot.rainLevel,
                leftSlot.thunderLevel,
                rightSlot.thunderLevel,
                leftSlot.weatherMode,
                rightSlot.weatherMode
        );
    }

    public static void broadcastSlotAtmosphere(MinecraftServer server, FrameboundSavedData.MemorySlotData slot) {
        ServerLevel memoryLevel = server.getLevel(FrameboundMod.MEMORY_WORLD_KEY);
        if (memoryLevel == null || slot == null) {
            return;
        }
        FrameboundSavedData savedData = FrameboundSavedData.get(server);
        for (ServerPlayer p : memoryLevel.players()) {
            Optional<FrameboundSavedData.ActiveClusterState> acOpt = savedData.getActiveCluster(p.getUUID());
            if (acOpt.isPresent()) {
                FrameboundSavedData.ActiveClusterState ac = acOpt.get();
                Optional<FrameboundSavedData.GalleryClusterRecord> clOpt = savedData.getCluster(ac.clusterIndex());
                if (clOpt.isPresent() && ac.islandIndex() >= 0 && ac.islandIndex() < clOpt.get().islands.size()) {
                    FrameboundSavedData.GalleryClusterRecord cl = clOpt.get();
                    boolean clusterUsesSlot = false;
                    for (FrameboundSavedData.GalleryIslandNode node : cl.islands) {
                        if (node.canonicalSlotIndex == slot.slotIndex) {
                            clusterUsesSlot = true;
                            break;
                        }
                    }
                    if (clusterUsesSlot) {
                        FrameboundSavedData.GalleryIslandNode activeIsland = cl.islands.get(ac.islandIndex());
                        Optional<FrameboundSavedData.MemorySlotData> activeSlotOpt =
                                savedData.getMemorySlot(activeIsland.canonicalSlotIndex);
                        if (activeSlotOpt.isPresent()) {
                            FrameboundSavedData.MemorySlotData activeSlot = activeSlotOpt.get();
                            ServerPlayNetworking.send(p, buildClusterAtmospherePayload(
                                    savedData, cl, ac.islandIndex(), activeSlot, activeSlot.title, false));
                        }
                    }
                    continue;
                }
            }
            int pSlot = savedData.getActiveMemorySlot(p.getUUID()).orElse(-1);
            if (pSlot != slot.slotIndex) {
                continue;
            }
            ServerPlayNetworking.send(p, buildAtmospherePayload(server, p, slot, slot.title, false));
        }
    }

    public static boolean isValidReturnDimension(Identifier dim) {
        return dim != null && !dim.equals(FrameboundMod.MEMORY_WORLD_KEY.identifier());
    }

    private record FallbackSpawn(ServerLevel level, Vec3 pos, float yaw, float pitch) {
    }

    private static FallbackSpawn resolveNonMemoryFallback(
            MinecraftServer server,
            ServerPlayer player,
            boolean allowAir
    ) {
        ServerLevel fallbackLevel = server.overworld();
        BlockPos spawnPos = fallbackLevel.getRespawnData().pos();
        float spawnYaw = fallbackLevel.getRespawnData().yaw();

        BlockPos respawnPos = player.getRespawnConfig()==null ? null : player.getRespawnConfig().respawnData().pos();
        ResourceKey<Level> respawnDim = player.getRespawnConfig()==null ? null : player.getRespawnConfig().respawnData().dimension();
        if (respawnPos != null && respawnDim != null && !respawnDim.equals(FrameboundMod.MEMORY_WORLD_KEY)) {
            ServerLevel respawnLevel = server.getLevel(respawnDim);
            if (respawnLevel != null) {
                fallbackLevel = respawnLevel;
                spawnPos = respawnPos;
                spawnYaw = player.getRespawnConfig().respawnData().yaw();
            }
        }

        Vec3 safe = SafeTeleportHelper.findSafeSpot(
                        fallbackLevel,
                        spawnPos.getX() + 0.5,
                        spawnPos.getY(),
                        spawnPos.getZ() + 0.5,
                        allowAir
                )
                .orElse(new Vec3(spawnPos.getX() + 0.5, spawnPos.getY() + 1.0, spawnPos.getZ() + 0.5));
        return new FallbackSpawn(fallbackLevel, safe, spawnYaw, 0.0f);
    }

    private static void recordOrigin(ServerPlayer player, FrameboundSavedData savedData) {
        String summary = String.format("%s (%d, %d, %d)",
                player.level().dimension().identifier().getPath(),
                player.blockPosition().getX(),
                player.blockPosition().getY(),
                player.blockPosition().getZ());
        savedData.recordDeparture(player.getUUID(), new FrameboundSavedData.ReturnAnchor(
                player.level().dimension().identifier(),
                player.getX(),
                player.getY(),
                player.getZ(),
                player.getYRot(),
                player.getXRot(),
                summary
        ));
    }

    private static void teleportPlayer(ServerPlayer player, ServerLevel targetLevel, Vec3 pos, float yaw, float pitch) {
        player.fallDistance = 0.0f;
        if (player.level() == targetLevel) {
            player.teleportTo(targetLevel, pos.x, pos.y, pos.z, Set.of(), yaw, pitch, true);
        } else {
            player.teleport(new TeleportTransition(
                    targetLevel,
                    pos,
                    Vec3.ZERO,
                    yaw,
                    pitch,
                    TeleportTransition.DO_NOTHING
            ));
        }
    }
}
