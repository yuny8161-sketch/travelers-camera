package com.framebound.world;

import com.framebound.FrameboundMod;
import com.framebound.PhotoKind;
import com.framebound.PhotoMetadata;
import com.framebound.entity.PhotoFrameEntity;
import com.framebound.network.MemoryAtmospherePayload;
import com.framebound.network.ModPayloads;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Periodically syncs live 3D poses of players inside a painting to nearby observers
 * looking at portal-enabled wall frames (with multi-camera auto-director selection when
 * tracking mode is enabled), and relays outside observers back into the painting's
 * Origin Window so inside and outside players can see each other.
 */
public final class FrameLivePlayerTracker {
    private static final double OBSERVER_RANGE = 32.0;
    private static final double WINDOW_WATCH_RANGE = 14.0;
    private static final double WARP_CAPTURE_RADIUS_SQ = 64.0 * 64.0;
    private static final int CAMERA_HOLD_TICKS = 20;

    private static final Map<UUID, Set<Integer>> ACTIVE_OBSERVER_FRAMES = new HashMap<>();
    private static final Map<UUID, SelectedCamera> FRAME_CAMERAS = new HashMap<>();
    private static final Map<UUID, Set<UUID>> ACTIVE_INSIDE_OBSERVERS = new HashMap<>();

    private record SelectedCamera(UUID viewpointId, long selectedTick) {
    }

    private FrameLivePlayerTracker() {
    }

    public static void clear() {
        ACTIVE_OBSERVER_FRAMES.clear();
        FRAME_CAMERAS.clear();
        ACTIVE_INSIDE_OBSERVERS.clear();
    }

    public static void tick(MinecraftServer server) {
        if ((server.getTickCount() & 1) != 0) {
            return;
        }
        FrameboundSavedData savedData = FrameboundSavedData.get(server);
        ServerLevel memoryLevel = server.getLevel(FrameboundMod.MEMORY_WORLD_KEY);
        Map<UUID, Set<Integer>> nextActive = new HashMap<>();
        Map<UUID, Set<UUID>> nextInsideObservers = new HashMap<>();
        long tick = server.getTickCount();

        PaintingViewpointManager.clearHighlights();

        for (ServerLevel level : server.getAllLevels()) {
            List<ServerPlayer> viewers = level.players();
            if (viewers.isEmpty()) {
                continue;
            }

            Set<PhotoFrameEntity> candidateFrames = new HashSet<>();
            for (ServerPlayer viewer : viewers) {
                List<PhotoFrameEntity> nearby = level.getEntitiesOfClass(
                        PhotoFrameEntity.class,
                        viewer.getBoundingBox().inflate(OBSERVER_RANGE),
                        f -> f.isPortalView() && f.getPhotoMetadata() != null
                );
                candidateFrames.addAll(nearby);
            }
            if (candidateFrames.isEmpty()) {
                continue;
            }

            for (PhotoFrameEntity frame : candidateFrames) {
                PhotoMetadata photo = frame.getPhotoMetadata();
                if (photo == null) {
                    continue;
                }
                List<ServerPlayer> occupants = findOccupants(server, savedData, memoryLevel, photo);
                FrameViewChoice choice = resolveFrameView(
                        tick, memoryLevel, savedData, frame, photo, occupants);

                List<ModPayloads.LivePlayerState> states =
                        buildStatesForViewpoint(occupants, choice.originX(), choice.originFeetY(),
                                choice.originZ(), choice.originYaw());

                for (ServerPlayer viewer : viewers) {
                    if (viewer.distanceToSqr(frame) > OBSERVER_RANGE * OBSERVER_RANGE) {
                        continue;
                    }
                    List<ModPayloads.LivePlayerState> viewerStates = filterViewer(viewer, states);
                    boolean hadActive = ACTIVE_OBSERVER_FRAMES
                            .getOrDefault(viewer.getUUID(), Set.of())
                            .contains(frame.getId());
                    if (!viewerStates.isEmpty() || choice.customOriginOrCut()) {
                        ServerPlayNetworking.send(viewer, new ModPayloads.FrameLivePlayersPayload(
                                frame.getId(),
                                choice.panoramaId(),
                                choice.trackingActive(),
                                viewerStates
                        ));
                        nextActive.computeIfAbsent(viewer.getUUID(), k -> new HashSet<>()).add(frame.getId());
                    } else if (hadActive) {
                        ServerPlayNetworking.send(viewer, new ModPayloads.FrameLivePlayersPayload(
                                frame.getId(),
                                photo.photoId(),
                                false,
                                List.of()
                        ));
                    }
                }

                // Bidirectional: project outside wall observers into the Origin Window inside MEMORY_WORLD
                if (photo.kind().isMemorySlice() && !occupants.isEmpty() && choice.originViewpointId() != null) {
                    List<ModPayloads.LivePlayerState> outsideObservers = buildOutsideObservers(frame, viewers);
                    if (choice.ctxKey() != null) {
                        PaintingViewpointManager.setContextStatus(
                                choice.ctxKey(),
                                choice.trackingActive() ? choice.panoramaId() : null,
                                choice.originViewpointId(),
                                outsideObservers.size()
                        );
                    }
                    if (!outsideObservers.isEmpty()) {
                        ModPayloads.ViewpointObserversPayload obsPayload =
                                new ModPayloads.ViewpointObserversPayload(choice.originViewpointId(), outsideObservers);
                        for (ServerPlayer occ : occupants) {
                            ServerPlayNetworking.send(occ, obsPayload);
                            nextInsideObservers.computeIfAbsent(occ.getUUID(), k -> new HashSet<>())
                                    .add(choice.originViewpointId());
                        }
                    }
                }
            }
        }

        // Clean up observer entries whose frames unloaded while active
        for (Map.Entry<UUID, Set<Integer>> prevEntry : ACTIVE_OBSERVER_FRAMES.entrySet()) {
            ServerPlayer viewer = server.getPlayerList().getPlayer(prevEntry.getKey());
            if (viewer == null) {
                continue;
            }
            Set<Integer> stillActive = nextActive.getOrDefault(prevEntry.getKey(), Set.of());
            for (int oldFrameId : prevEntry.getValue()) {
                if (!stillActive.contains(oldFrameId)) {
                    ServerPlayNetworking.send(viewer, new ModPayloads.FrameLivePlayersPayload(
                            oldFrameId, MemoryAtmospherePayload.EMPTY_UUID, false, List.of()));
                }
            }
        }
        ACTIVE_OBSERVER_FRAMES.clear();
        ACTIVE_OBSERVER_FRAMES.putAll(nextActive);

        // Clear stale outside observer projections inside paintings
        for (Map.Entry<UUID, Set<UUID>> prevObs : ACTIVE_INSIDE_OBSERVERS.entrySet()) {
            ServerPlayer occ = server.getPlayerList().getPlayer(prevObs.getKey());
            if (occ == null) {
                continue;
            }
            Set<UUID> stillWatching = nextInsideObservers.getOrDefault(prevObs.getKey(), Set.of());
            for (UUID oldOriginId : prevObs.getValue()) {
                if (!stillWatching.contains(oldOriginId)) {
                    ServerPlayNetworking.send(occ, new ModPayloads.ViewpointObserversPayload(oldOriginId, List.of()));
                }
            }
        }
        ACTIVE_INSIDE_OBSERVERS.clear();
        ACTIVE_INSIDE_OBSERVERS.putAll(nextInsideObservers);
    }

    private record FrameViewChoice(
            UUID panoramaId,
            UUID originViewpointId,
            boolean trackingActive,
            boolean customOriginOrCut,
            String ctxKey,
            double originX,
            double originFeetY,
            double originZ,
            float originYaw
    ) {
    }

    private static FrameViewChoice resolveFrameView(
            long tick,
            ServerLevel memoryLevel,
            FrameboundSavedData savedData,
            PhotoFrameEntity frame,
            PhotoMetadata photo,
            List<ServerPlayer> occupants
    ) {
        if (!photo.kind().isMemorySlice()) {
            boolean track = frame.isTrackPlayers() && !occupants.isEmpty();
            return new FrameViewChoice(
                    photo.photoId(), null, track, false, null,
                    photo.x(), photo.y(), photo.z(), photo.yaw()
            );
        }

        Optional<FrameboundSavedData.MemorySlotData> slotOpt = savedData.getMemorySlot(photo.memorySlot());
        if (slotOpt.isEmpty()) {
            return new FrameViewChoice(
                    photo.photoId(), photo.photoId(), false, false, null,
                    photo.x(), photo.y(), photo.z(), photo.yaw()
            );
        }
        FrameboundSavedData.MemorySlotData slot = slotOpt.get();
        FrameboundSavedData.GalleryIslandNode island = null;
        int clusterIdx = -1;
        int islandIdx = -1;
        for (ServerPlayer occ : occupants) {
            Optional<FrameboundSavedData.ActiveClusterState> acOpt = savedData.getActiveCluster(occ.getUUID());
            if (acOpt.isPresent()) {
                FrameboundSavedData.ActiveClusterState ac = acOpt.get();
                Optional<FrameboundSavedData.GalleryClusterRecord> clOpt = savedData.getCluster(ac.clusterIndex());
                if (clOpt.isPresent() && ac.islandIndex() >= 0 && ac.islandIndex() < clOpt.get().islands.size()) {
                    FrameboundSavedData.GalleryIslandNode node = clOpt.get().islands.get(ac.islandIndex());
                    if (node.canonicalSlotIndex == slot.slotIndex) {
                        island = node;
                        clusterIdx = ac.clusterIndex();
                        islandIdx = ac.islandIndex();
                        break;
                    }
                }
            }
        }

        String ctxKey = PaintingViewpointManager.buildContextKey(slot.slotIndex, clusterIdx, islandIdx);
        List<PaintingViewpointManager.WorldViewpointPose> poses =
                PaintingViewpointManager.getWorldViewpoints(slot, island);
        if (poses.isEmpty()) {
            return new FrameViewChoice(
                    photo.photoId(), photo.photoId(), false, false, ctxKey,
                    slot.centerX + 0.5, slot.centerY, slot.centerZ + 0.5, slot.yaw
            );
        }

        PaintingViewpointManager.WorldViewpointPose originPose = poses.get(0);
        boolean hasMovedOrigin = false;
        if (!slot.viewpoints.isEmpty()) {
            FrameboundSavedData.MemoryViewpoint origVp = slot.ensureOriginViewpoint();
            hasMovedOrigin = Math.abs(origVp.relX) > 0.05 || Math.abs(origVp.relY) > 0.05
                    || Math.abs(origVp.relZ) > 0.05 || Math.abs(origVp.relYaw) > 1.0f;
        }

        if (!frame.isTrackPlayers() || occupants.isEmpty() || memoryLevel == null) {
            FRAME_CAMERAS.remove(frame.getUUID());
            return new FrameViewChoice(
                    originPose.viewpointId(),
                    originPose.viewpointId(),
                    false,
                    hasMovedOrigin,
                    ctxKey,
                    originPose.eyeX(),
                    originPose.eyeY() - 1.62,
                    originPose.eyeZ(),
                    originPose.yaw()
            );
        }

        // Auto-director: pick best viewpoint (clear LOS, good distance, hysteresis) for primary occupant
        ServerPlayer primary = null;
        for (ServerPlayer occ : occupants) {
            if (!occ.isSpectator()) {
                primary = occ;
                break;
            }
        }
        if (primary == null) {
            return new FrameViewChoice(
                    originPose.viewpointId(),
                    originPose.viewpointId(),
                    false,
                    hasMovedOrigin,
                    ctxKey,
                    originPose.eyeX(),
                    originPose.eyeY() - 1.62,
                    originPose.eyeZ(),
                    originPose.yaw()
            );
        }

        Vec3 targetEye = primary.getEyePosition();
        SelectedCamera prev = FRAME_CAMERAS.get(frame.getUUID());
        int prevIndex = -1;
        List<PaintingViewpointManager.CandidateScore> scores = new ArrayList<>(poses.size());
        for (int i = 0; i < poses.size(); i++) {
            PaintingViewpointManager.WorldViewpointPose vp = poses.get(i);
            if (prev != null && prev.viewpointId().equals(vp.viewpointId())) {
                prevIndex = i;
            }
            Vec3 vpEye = new Vec3(vp.eyeX(), vp.eyeY(), vp.eyeZ());
            double dist = vpEye.distanceTo(targetEye);
            boolean los = dist <= 96.0 && hasClearLineOfSight(memoryLevel, primary, vpEye, targetEye);
            scores.add(new PaintingViewpointManager.CandidateScore(i, los, dist));
        }

        int chosenIdx = PaintingViewpointManager.selectBestViewpointIndex(scores, prevIndex);
        if (prevIndex >= 0 && chosenIdx != prevIndex && prev != null && tick - prev.selectedTick() < CAMERA_HOLD_TICKS) {
            // Respect hold timer as long as previous camera still has line-of-sight or chosen doesn't
            boolean prevLos = scores.get(prevIndex).lineOfSight();
            boolean chosenLos = chosenIdx >= 0 && scores.get(chosenIdx).lineOfSight();
            if (prevLos || !chosenLos) {
                chosenIdx = prevIndex;
            }
        }
        PaintingViewpointManager.WorldViewpointPose chosen =
                chosenIdx >= 0 ? poses.get(chosenIdx) : originPose;
        if (prev == null || !prev.viewpointId().equals(chosen.viewpointId())) {
            FRAME_CAMERAS.put(frame.getUUID(), new SelectedCamera(chosen.viewpointId(), tick));
        }

        return new FrameViewChoice(
                chosen.viewpointId(),
                originPose.viewpointId(),
                true,
                true,
                ctxKey,
                chosen.eyeX(),
                chosen.eyeY() - 1.62,
                chosen.eyeZ(),
                chosen.yaw()
        );
    }

    private static boolean hasClearLineOfSight(
            ServerLevel level,
            ServerPlayer player,
            Vec3 from,
            Vec3 to
    ) {
        if (from.distanceToSqr(to) < 0.25) {
            return true;
        }
        BlockHitResult hit = level.clip(new ClipContext(
                from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, player));
        return hit.getType() == HitResult.Type.MISS;
    }

    private static List<ServerPlayer> findOccupants(
            MinecraftServer server,
            FrameboundSavedData savedData,
            ServerLevel memoryLevel,
            PhotoMetadata photo
    ) {
        if (photo.kind().isMemorySlice()) {
            if (memoryLevel == null || photo.memorySlot() < 0) {
                return List.of();
            }
            List<ServerPlayer> result = new ArrayList<>();
            for (ServerPlayer sp : memoryLevel.players()) {
                int activeSlot = savedData.getActiveMemorySlot(sp.getUUID()).orElse(-1);
                if (activeSlot == photo.memorySlot()) {
                    result.add(sp);
                }
            }
            return result;
        }
        ResourceKey<Level> targetKey = ResourceKey.create(Registries.DIMENSION, photo.sourceDimension());
        ServerLevel targetLevel = server.getLevel(targetKey);
        if (targetLevel == null) {
            return List.of();
        }
        List<ServerPlayer> result = new ArrayList<>();
        for (ServerPlayer sp : targetLevel.players()) {
            double dx = sp.getX() - photo.x();
            double dy = sp.getY() - photo.y();
            double dz = sp.getZ() - photo.z();
            if (dx * dx + dy * dy + dz * dz <= WARP_CAPTURE_RADIUS_SQ) {
                result.add(sp);
            }
        }
        return result;
    }

    private static List<ModPayloads.LivePlayerState> buildStatesForViewpoint(
            List<ServerPlayer> occupants,
            double originX,
            double originFeetY,
            double originZ,
            float originYaw
    ) {
        if (occupants.isEmpty()) {
            return List.of();
        }
        double yawRad = Math.toRadians(originYaw);
        double fwdX = -Math.sin(yawRad);
        double fwdZ = Math.cos(yawRad);
        double rightX = -Math.cos(yawRad);
        double rightZ = -Math.sin(yawRad);

        List<ModPayloads.LivePlayerState> list = new ArrayList<>(occupants.size());
        for (ServerPlayer p : occupants) {
            if (p.isSpectator()) {
                continue;
            }
            byte flags = packPlayerFlags(p);
            double dx = p.getX() - originX;
            double dy = p.getY() - originFeetY;
            double dz = p.getZ() - originZ;

            float relRight = (float) (dx * rightX + dz * rightZ);
            float relForward = (float) (dx * fwdX + dz * fwdZ);
            float relUp = (float) dy;
            float relBodyYaw = Mth.wrapDegrees(p.yBodyRot - originYaw);
            float relHeadYaw = Mth.wrapDegrees(p.getYHeadRot() - originYaw);
            float headPitch = p.getXRot();

            list.add(new ModPayloads.LivePlayerState(
                    p.getUUID(),
                    p.getScoreboardName(),
                    relRight,
                    relUp,
                    relForward,
                    relBodyYaw,
                    relHeadYaw,
                    headPitch,
                    p.walkAnimation.position(),
                    p.walkAnimation.speed(),
                    flags
            ));
        }
        return list;
    }

    private static List<ModPayloads.LivePlayerState> filterViewer(
            ServerPlayer viewer,
            List<ModPayloads.LivePlayerState> allStates
    ) {
        if (allStates.isEmpty()) {
            return allStates;
        }
        UUID viewerId = viewer.getUUID();
        List<ModPayloads.LivePlayerState> out = new ArrayList<>(allStates.size());
        for (ModPayloads.LivePlayerState s : allStates) {
            if (!s.playerId().equals(viewerId)) {
                out.add(s);
            }
        }
        return out;
    }

    private static List<ModPayloads.LivePlayerState> buildOutsideObservers(
            PhotoFrameEntity frame,
            List<ServerPlayer> viewers
    ) {
        Vec3 framePos = frame.position();
        float frameYaw = frame.getYRot();
        double yawRad = Math.toRadians(frameYaw);
        // Frame front normal (outward into the room) and frame local +X (viewer's right looking at wall)
        double outX = -Math.sin(yawRad);
        double outZ = Math.cos(yawRad);
        double frameRightX = Math.cos(yawRad);
        double frameRightZ = Math.sin(yawRad);

        List<ModPayloads.LivePlayerState> out = new ArrayList<>();
        for (ServerPlayer viewer : viewers) {
            if (viewer.isSpectator() || viewer.distanceToSqr(framePos) > WINDOW_WATCH_RANGE * WINDOW_WATCH_RANGE) {
                continue;
            }
            double dx = viewer.getX() - framePos.x;
            double dz = viewer.getZ() - framePos.z;
            double forwardOut = dx * outX + dz * outZ;
            if (forwardOut <= 0.25) {
                continue;
            }
            double frameLocalX = dx * frameRightX + dz * frameRightZ;
            // Looking back from inside the painting through the window mirrors horizontal left/right
            float relRight = (float) (-frameLocalX);
            float relForward = (float) forwardOut;
            float relUp = (float) (viewer.getY() - framePos.y + 1.62);
            float relBodyYaw = Mth.wrapDegrees(viewer.yBodyRot - frameYaw);
            float relHeadYaw = Mth.wrapDegrees(viewer.getYHeadRot() - frameYaw);

            out.add(new ModPayloads.LivePlayerState(
                    viewer.getUUID(),
                    viewer.getScoreboardName(),
                    relRight,
                    relUp,
                    relForward,
                    relBodyYaw,
                    relHeadYaw,
                    viewer.getXRot(),
                    viewer.walkAnimation.position(),
                    viewer.walkAnimation.speed(),
                    packPlayerFlags(viewer)
            ));
        }
        return out;
    }

    private static byte packPlayerFlags(ServerPlayer p) {
        byte flags = 0;
        if (p.isCrouching()) {
            flags |= ModPayloads.LivePlayerState.FLAG_CROUCHING;
        }
        if (p.isSwimming() || p.isFallFlying()) {
            flags |= ModPayloads.LivePlayerState.FLAG_SWIM_OR_FLY;
        }
        if (p.isSprinting()) {
            flags |= ModPayloads.LivePlayerState.FLAG_SPRINTING;
        }
        return flags;
    }
}
