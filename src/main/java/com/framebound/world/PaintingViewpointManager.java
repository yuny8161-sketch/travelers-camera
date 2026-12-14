package com.framebound.world;

import com.framebound.FrameboundMod;
import com.framebound.ModEntities;
import com.framebound.entity.PaintingViewpointEntity;
import com.framebound.network.ModPayloads;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Rotation;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Manages transient in-painting PaintingViewpointEntity instances, canonical-to-cluster transforms,
 * origin window relocation, extra camera placement, and multi-camera director scoring.
 */
public final class PaintingViewpointManager {
    private static final double MAX_TRACK_DISTANCE = 96.0;
    private static final Map<String, PaintingViewpointEntity> MANAGED_ENTITIES = new HashMap<>();

    private PaintingViewpointManager() {
    }

    public record WorldViewpointPose(
            UUID viewpointId,
            double eyeX,
            double eyeY,
            double eyeZ,
            float yaw,
            double visualX,
            double visualY,
            double visualZ,
            String label,
            boolean origin
    ) {
    }

    public record CandidateScore(int index, boolean lineOfSight, double distance) {
    }

    public static String buildContextKey(int slotIndex, int clusterIndex, int islandIndex) {
        return clusterIndex >= 0 ? ("c" + clusterIndex + "_" + islandIndex) : ("s" + slotIndex);
    }

    public static WorldViewpointPose toWorldPose(
            FrameboundSavedData.MemorySlotData slot,
            FrameboundSavedData.GalleryIslandNode islandOrNull,
            FrameboundSavedData.MemoryViewpoint vp
    ) {
        double baseX;
        double baseY;
        double baseZ;
        double rx;
        double rz;
        float worldYaw;

        if (islandOrNull == null) {
            baseX = slot.centerX + 0.5;
            baseY = slot.centerY;
            baseZ = slot.centerZ + 0.5;
            rx = vp.relX;
            rz = vp.relZ;
            worldYaw = Mth.wrapDegrees(slot.yaw + vp.relYaw);
        } else {
            double[] rot = GalleryClusterManager.rotateOffset(vp.relX, vp.relZ, islandOrNull.rotation);
            baseX = islandOrNull.centerX + 0.5;
            baseY = islandOrNull.centerY;
            baseZ = islandOrNull.centerZ + 0.5;
            rx = rot[0];
            rz = rot[1];
            worldYaw = Mth.wrapDegrees(islandOrNull.alignedYaw + vp.relYaw);
        }

        double eyeX = baseX + rx;
        double eyeY = baseY + vp.relY + 1.62;
        double eyeZ = baseZ + rz;

        double visualX = eyeX;
        double visualY = eyeY - 0.10;
        double visualZ = eyeZ;
        if (vp.origin) {
            double yawRad = Math.toRadians(worldYaw);
            double fwdX = -Math.sin(yawRad);
            double fwdZ = Math.cos(yawRad);
            visualX = eyeX - fwdX * 0.85;
            visualY = eyeY - 0.12;
            visualZ = eyeZ - fwdZ * 0.85;
        }
        return new WorldViewpointPose(
                vp.viewpointId,
                eyeX,
                eyeY,
                eyeZ,
                worldYaw,
                visualX,
                visualY,
                visualZ,
                vp.label,
                vp.origin
        );
    }

    public static FrameboundSavedData.MemoryViewpoint fromWorldPose(
            UUID viewpointId,
            FrameboundSavedData.MemorySlotData slot,
            FrameboundSavedData.GalleryIslandNode islandOrNull,
            double feetX,
            double feetY,
            double feetZ,
            float worldYaw,
            String label,
            boolean origin
    ) {
        double baseX;
        double baseY;
        double baseZ;
        float baseYaw;
        Rotation rot;
        if (islandOrNull == null) {
            baseX = slot.centerX + 0.5;
            baseY = slot.centerY;
            baseZ = slot.centerZ + 0.5;
            baseYaw = slot.yaw;
            rot = Rotation.NONE;
        } else {
            baseX = islandOrNull.centerX + 0.5;
            baseY = islandOrNull.centerY;
            baseZ = islandOrNull.centerZ + 0.5;
            baseYaw = islandOrNull.alignedYaw;
            rot = islandOrNull.rotation;
        }

        double[] canonical = GalleryClusterManager.unrotateOffset(feetX - baseX, feetZ - baseZ, rot);
        double relY = feetY - baseY;
        float relYaw = Mth.wrapDegrees(worldYaw - baseYaw);
        return new FrameboundSavedData.MemoryViewpoint(
                viewpointId,
                canonical[0],
                relY,
                canonical[1],
                relYaw,
                label,
                origin
        );
    }

    public static List<WorldViewpointPose> getWorldViewpoints(
            FrameboundSavedData.MemorySlotData slot,
            FrameboundSavedData.GalleryIslandNode islandOrNull
    ) {
        if (slot == null) {
            return List.of();
        }
        slot.ensureOriginViewpoint();
        List<WorldViewpointPose> out = new ArrayList<>(slot.viewpoints.size());
        for (FrameboundSavedData.MemoryViewpoint vp : slot.viewpoints) {
            out.add(toWorldPose(slot, islandOrNull, vp));
        }
        return out;
    }

    /**
     * Picks the best camera viewpoint for a player inside a painting, strongly preferring
     * clear line-of-sight and applying hysteresis so cameras don't flicker on boundaries.
     */
    public static int selectBestViewpointIndex(List<CandidateScore> candidates, int previousIndex) {
        if (candidates == null || candidates.isEmpty()) {
            return -1;
        }
        int bestIdx = -1;
        double bestScore = Double.NEGATIVE_INFINITY;
        for (CandidateScore c : candidates) {
            if (c.distance() > MAX_TRACK_DISTANCE) {
                continue;
            }
            double score = c.lineOfSight() ? 1000.0 : 0.0;
            double d = c.distance();
            if (d < 1.2) {
                score -= 12.0;
            } else if (d < 3.0) {
                score -= (3.0 - d) * 2.0;
            } else if (d > 18.0) {
                score -= (d - 18.0);
            } else {
                score -= Math.abs(d - 8.0) * 0.15;
            }
            if (c.index() == previousIndex) {
                score += 4.0;
            }
            if (score > bestScore) {
                bestScore = score;
                bestIdx = c.index();
            }
        }
        return bestIdx >= 0 ? bestIdx : candidates.get(0).index();
    }

    public static void syncForPlayer(ServerPlayer player) {
        if (player == null || !player.serverLevel().dimension().equals(FrameboundMod.MEMORY_WORLD_KEY)) {
            return;
        }
        MinecraftServer server = player.server;
        ServerLevel memoryLevel = server.getLevel(FrameboundMod.MEMORY_WORLD_KEY);
        if (memoryLevel == null) {
            return;
        }
        FrameboundSavedData savedData = FrameboundSavedData.get(server);
        Optional<FrameboundSavedData.ActiveClusterState> acOpt = savedData.getActiveCluster(player.getUUID());
        if (acOpt.isPresent()) {
            FrameboundSavedData.ActiveClusterState ac = acOpt.get();
            Optional<FrameboundSavedData.GalleryClusterRecord> clOpt = savedData.getCluster(ac.clusterIndex());
            if (clOpt.isPresent() && ac.islandIndex() >= 0 && ac.islandIndex() < clOpt.get().islands.size()) {
                FrameboundSavedData.GalleryClusterRecord cluster = clOpt.get();
                FrameboundSavedData.GalleryIslandNode island = cluster.islands.get(ac.islandIndex());
                savedData.getMemorySlot(island.canonicalSlotIndex).ifPresent(slot ->
                        syncContext(memoryLevel, savedData, slot, cluster, ac.islandIndex()));
                return;
            }
        }
        savedData.getActiveMemorySlot(player.getUUID())
                .flatMap(savedData::getMemorySlot)
                .ifPresent(slot -> syncContext(memoryLevel, savedData, slot, null, -1));
    }

    public static void syncAllContextsForSlot(MinecraftServer server, FrameboundSavedData.MemorySlotData slot) {
        if (server == null || slot == null) {
            return;
        }
        ServerLevel memoryLevel = server.getLevel(FrameboundMod.MEMORY_WORLD_KEY);
        if (memoryLevel == null) {
            return;
        }
        FrameboundSavedData savedData = FrameboundSavedData.get(server);
        syncContext(memoryLevel, savedData, slot, null, -1);
        for (FrameboundSavedData.GalleryClusterRecord cluster : savedData.findClustersByCanonicalSlot(slot.slotIndex)) {
            for (int i = 0; i < cluster.islands.size(); i++) {
                if (cluster.islands.get(i).canonicalSlotIndex == slot.slotIndex) {
                    syncContext(memoryLevel, savedData, slot, cluster, i);
                }
            }
        }
    }

    public static void syncContext(
            ServerLevel memoryLevel,
            FrameboundSavedData savedData,
            FrameboundSavedData.MemorySlotData slot,
            FrameboundSavedData.GalleryClusterRecord clusterOrNull,
            int islandIndex
    ) {
        if (memoryLevel == null || slot == null) {
            return;
        }
        int clusterIdx = clusterOrNull != null ? clusterOrNull.clusterIndex : -1;
        FrameboundSavedData.GalleryIslandNode island =
                (clusterOrNull != null && islandIndex >= 0 && islandIndex < clusterOrNull.islands.size())
                        ? clusterOrNull.islands.get(islandIndex) : null;
        String ctxKey = buildContextKey(slot.slotIndex, clusterIdx, islandIndex);
        List<WorldViewpointPose> poses = getWorldViewpoints(slot, island);

        Set<String> validKeys = new HashSet<>(poses.size());
        for (WorldViewpointPose pose : poses) {
            String key = ctxKey + ":" + pose.viewpointId();
            validKeys.add(key);
            PaintingViewpointEntity entity = MANAGED_ENTITIES.get(key);
            if (entity == null || entity.isRemoved() || entity.level() != memoryLevel) {
                entity = new PaintingViewpointEntity(ModEntities.PAINTING_VIEWPOINT, memoryLevel);
                entity.configureServerState(
                        pose.viewpointId(),
                        slot.slotIndex,
                        clusterIdx,
                        islandIndex,
                        pose.origin(),
                        slot.windowDisplayMode,
                        pose.label(),
                        pose.visualX(),
                        pose.visualY(),
                        pose.visualZ(),
                        pose.eyeX(),
                        pose.eyeY(),
                        pose.eyeZ(),
                        pose.yaw()
                );
                memoryLevel.addFreshEntity(entity);
                MANAGED_ENTITIES.put(key, entity);
            } else {
                entity.configureServerState(
                        pose.viewpointId(),
                        slot.slotIndex,
                        clusterIdx,
                        islandIndex,
                        pose.origin(),
                        slot.windowDisplayMode,
                        pose.label(),
                        pose.visualX(),
                        pose.visualY(),
                        pose.visualZ(),
                        pose.eyeX(),
                        pose.eyeY(),
                        pose.eyeZ(),
                        pose.yaw()
                );
            }
        }

        String prefix = ctxKey + ":";
        Iterator<Map.Entry<String, PaintingViewpointEntity>> it = MANAGED_ENTITIES.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, PaintingViewpointEntity> entry = it.next();
            if (entry.getKey().startsWith(prefix) && !validKeys.contains(entry.getKey())) {
                if (!entry.getValue().isRemoved()) {
                    entry.getValue().discard();
                }
                it.remove();
            }
        }
    }

    public static void clearHighlights() {
        for (PaintingViewpointEntity e : MANAGED_ENTITIES.values()) {
            if (!e.isRemoved()) {
                e.setActiveCamera(false);
                e.setObserverCount(0);
            }
        }
    }

    public static void setContextStatus(String ctxKey, UUID activeViewpointId, UUID originId, int observerCount) {
        String prefix = ctxKey + ":";
        for (Map.Entry<String, PaintingViewpointEntity> entry : MANAGED_ENTITIES.entrySet()) {
            if (!entry.getKey().startsWith(prefix)) {
                continue;
            }
            PaintingViewpointEntity e = entry.getValue();
            if (e.isRemoved()) {
                continue;
            }
            UUID vpId = e.getViewpointUuid();
            if (activeViewpointId != null && activeViewpointId.equals(vpId)) {
                e.setActiveCamera(true);
            }
            if (originId != null && originId.equals(vpId) && observerCount > 0) {
                e.setObserverCount(Math.max(e.getObserverCount(), observerCount));
            }
        }
    }

    public static void clearCluster(int clusterIndex) {
        String prefix = "c" + clusterIndex + "_";
        Iterator<Map.Entry<String, PaintingViewpointEntity>> it = MANAGED_ENTITIES.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, PaintingViewpointEntity> entry = it.next();
            if (entry.getKey().startsWith(prefix)) {
                if (!entry.getValue().isRemoved()) {
                    entry.getValue().discard();
                }
                it.remove();
            }
        }
    }

    public static void clearAll() {
        for (PaintingViewpointEntity e : MANAGED_ENTITIES.values()) {
            if (!e.isRemoved()) {
                e.discard();
            }
        }
        MANAGED_ENTITIES.clear();
    }

    public static void moveOriginViewpoint(ServerPlayer player, double x, double y, double z, float yaw) {
        ContextTarget target = resolvePlayerContext(player);
        if (target == null) {
            return;
        }
        FrameboundSavedData.MemorySlotData slot = target.slot();
        FrameboundSavedData.MemoryViewpoint origin = slot.ensureOriginViewpoint();
        FrameboundSavedData.MemoryViewpoint updated = fromWorldPose(
                origin.viewpointId, slot, target.island(), x, y, z, yaw, origin.label, true);
        origin.relX = updated.relX;
        origin.relY = updated.relY;
        origin.relZ = updated.relZ;
        origin.relYaw = updated.relYaw;
        target.savedData().setDirty();

        syncAllContextsForSlot(player.server, slot);
        WorldViewpointPose worldPose = toWorldPose(slot, target.island(), origin);
        player.serverLevel().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.AMETHYST_BLOCK_PLACE, SoundSource.PLAYERS, 0.8f, 1.25f);
        player.displayClientMessage(
                Component.translatable("message.framebound.viewpoint_moved").withStyle(ChatFormatting.AQUA),
                true
        );
        ServerPlayNetworking.send(player, new ModPayloads.StartViewpointCapturePayload(
                origin.viewpointId, worldPose.yaw(), worldPose.eyeX(), worldPose.eyeY(), worldPose.eyeZ()));
    }

    public static void addCameraViewpoint(ServerPlayer player, double x, double y, double z, float yaw) {
        ContextTarget target = resolvePlayerContext(player);
        if (target == null) {
            return;
        }
        FrameboundSavedData.MemorySlotData slot = target.slot();
        slot.ensureOriginViewpoint();
        if (slot.viewpoints.size() >= FrameboundSavedData.MAX_VIEWPOINTS_PER_SLOT) {
            player.displayClientMessage(
                    Component.translatable("message.framebound.viewpoint_limit",
                            FrameboundSavedData.MAX_VIEWPOINTS_PER_SLOT).withStyle(ChatFormatting.YELLOW),
                    true
            );
            return;
        }
        int nextCamNum = slot.viewpoints.size() + 1;
        String label = "#" + nextCamNum;
        UUID camId = UUID.randomUUID();
        FrameboundSavedData.MemoryViewpoint added = fromWorldPose(
                camId, slot, target.island(), x, y, z, yaw, label, false);
        slot.viewpoints.add(added);
        target.savedData().setDirty();

        syncAllContextsForSlot(player.server, slot);
        WorldViewpointPose worldPose = toWorldPose(slot, target.island(), added);
        player.serverLevel().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.SPYGLASS_USE, SoundSource.PLAYERS, 0.8f, 1.35f);
        player.displayClientMessage(
                Component.translatable("message.framebound.viewpoint_added", nextCamNum).withStyle(ChatFormatting.GREEN),
                true
        );
        ServerPlayNetworking.send(player, new ModPayloads.StartViewpointCapturePayload(
                camId, worldPose.yaw(), worldPose.eyeX(), worldPose.eyeY(), worldPose.eyeZ()));
    }

    public static void resetOriginViewpoint(ServerPlayer player, int slotIndex, int clusterIndex, int islandIndex) {
        FrameboundSavedData savedData = FrameboundSavedData.get(player.server);
        Optional<FrameboundSavedData.MemorySlotData> slotOpt = savedData.getMemorySlot(slotIndex);
        if (slotOpt.isEmpty()) {
            return;
        }
        FrameboundSavedData.MemorySlotData slot = slotOpt.get();
        FrameboundSavedData.MemoryViewpoint origin = slot.ensureOriginViewpoint();
        origin.relX = 0.0;
        origin.relY = 0.0;
        origin.relZ = 0.0;
        origin.relYaw = 0.0f;
        savedData.setDirty();

        syncAllContextsForSlot(player.server, slot);
        FrameboundSavedData.GalleryIslandNode island = resolveIsland(savedData, clusterIndex, islandIndex);
        WorldViewpointPose worldPose = toWorldPose(slot, island, origin);
        player.serverLevel().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.8f, 1.0f);
        player.displayClientMessage(
                Component.translatable("message.framebound.viewpoint_reset").withStyle(ChatFormatting.AQUA),
                true
        );
        ServerPlayNetworking.send(player, new ModPayloads.StartViewpointCapturePayload(
                origin.viewpointId, worldPose.yaw(), worldPose.eyeX(), worldPose.eyeY(), worldPose.eyeZ()));
    }

    public static void removeCameraViewpoint(ServerPlayer player, int slotIndex, UUID viewpointId) {
        if (viewpointId == null) {
            return;
        }
        FrameboundSavedData savedData = FrameboundSavedData.get(player.server);
        Optional<FrameboundSavedData.MemorySlotData> slotOpt = savedData.getMemorySlot(slotIndex);
        if (slotOpt.isEmpty()) {
            return;
        }
        FrameboundSavedData.MemorySlotData slot = slotOpt.get();
        boolean removed = slot.viewpoints.removeIf(vp -> !vp.origin && viewpointId.equals(vp.viewpointId));
        if (!removed) {
            return;
        }
        savedData.setDirty();
        if (!viewpointId.equals(slot.photoId)) {
            PhotoPanoramaStorage.deletePanorama(player.server, viewpointId);
        }
        syncAllContextsForSlot(player.server, slot);
        player.serverLevel().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.ITEM_FRAME_REMOVE_ITEM, SoundSource.PLAYERS, 0.8f, 1.0f);
        player.displayClientMessage(
                Component.translatable("message.framebound.viewpoint_removed").withStyle(ChatFormatting.GRAY),
                true
        );
    }

    public static void cycleDisplayMode(ServerPlayer player, int slotIndex) {
        FrameboundSavedData savedData = FrameboundSavedData.get(player.server);
        Optional<FrameboundSavedData.MemorySlotData> slotOpt = savedData.getMemorySlot(slotIndex);
        if (slotOpt.isEmpty()) {
            return;
        }
        FrameboundSavedData.MemorySlotData slot = slotOpt.get();
        slot.windowDisplayMode = (slot.windowDisplayMode + 1) % 3;
        savedData.setDirty();
        syncAllContextsForSlot(player.server, slot);
        player.serverLevel().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS, 0.6f, 1.2f);
        String msgKey = switch (slot.windowDisplayMode) {
            case PaintingViewpointEntity.DISPLAY_MINIMAL -> "message.framebound.viewpoint_mode_minimal";
            case PaintingViewpointEntity.DISPLAY_HIDDEN -> "message.framebound.viewpoint_mode_hidden";
            default -> "message.framebound.viewpoint_mode_full";
        };
        player.displayClientMessage(Component.translatable(msgKey).withStyle(ChatFormatting.AQUA), true);
    }

    public static void cycleVisibilityForPlayer(ServerPlayer player) {
        ContextTarget target = resolvePlayerContext(player);
        if (target != null) {
            cycleDisplayMode(player, target.slot().slotIndex);
        }
    }

    private record ContextTarget(
            FrameboundSavedData savedData,
            FrameboundSavedData.MemorySlotData slot,
            FrameboundSavedData.GalleryIslandNode island
    ) {
    }

    private static ContextTarget resolvePlayerContext(ServerPlayer player) {
        if (player == null || !player.serverLevel().dimension().equals(FrameboundMod.MEMORY_WORLD_KEY)) {
            return null;
        }
        FrameboundSavedData savedData = FrameboundSavedData.get(player.server);
        Optional<FrameboundSavedData.ActiveClusterState> acOpt = savedData.getActiveCluster(player.getUUID());
        if (acOpt.isPresent()) {
            FrameboundSavedData.ActiveClusterState ac = acOpt.get();
            Optional<FrameboundSavedData.GalleryClusterRecord> clOpt = savedData.getCluster(ac.clusterIndex());
            if (clOpt.isPresent() && ac.islandIndex() >= 0 && ac.islandIndex() < clOpt.get().islands.size()) {
                FrameboundSavedData.GalleryIslandNode island = clOpt.get().islands.get(ac.islandIndex());
                Optional<FrameboundSavedData.MemorySlotData> slotOpt = savedData.getMemorySlot(island.canonicalSlotIndex);
                if (slotOpt.isPresent()) {
                    return new ContextTarget(savedData, slotOpt.get(), island);
                }
            }
        }
        Optional<FrameboundSavedData.MemorySlotData> slotOpt = savedData.getActiveMemorySlot(player.getUUID())
                .flatMap(savedData::getMemorySlot);
        return slotOpt.map(slot -> new ContextTarget(savedData, slot, null)).orElse(null);
    }

    private static FrameboundSavedData.GalleryIslandNode resolveIsland(
            FrameboundSavedData savedData, int clusterIndex, int islandIndex) {
        if (clusterIndex < 0 || islandIndex < 0) {
            return null;
        }
        return savedData.getCluster(clusterIndex)
                .filter(c -> islandIndex < c.islands.size())
                .map(c -> c.islands.get(islandIndex))
                .orElse(null);
    }
}
