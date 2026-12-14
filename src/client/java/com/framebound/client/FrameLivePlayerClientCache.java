package com.framebound.client;

import com.framebound.network.MemoryAtmospherePayload;
import com.framebound.network.ModPayloads;
import com.framebound.world.PortalProjectionMath;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Client-side cache & smooth interpolator for live player poses inside wall-mounted portal frames,
 * smoothed gimbal pan/tilt/zoom camera state, and outside observers projected back into Origin Windows.
 */
public final class FrameLivePlayerClientCache {
    private static final long INTERP_WINDOW_MS = 110L;
    private static final long EXPIRE_MS = 1500L;

    private static final Map<Integer, FrameSlotEntry> FRAMES = new HashMap<>();
    private static final Map<UUID, TrackCollectionEntry> WINDOW_OBSERVERS = new HashMap<>();

    private FrameLivePlayerClientCache() {
    }

    public record InterpolatedPlayer(
            UUID playerId,
            String name,
            float relRight,
            float relUp,
            float relForward,
            float relBodyYaw,
            float relHeadYaw,
            float headPitch,
            float walkPos,
            float walkSpeed,
            byte flags
    ) {
    }

    private static final class PlayerTrack {
        InterpolatedPlayer prev;
        ModPayloads.LivePlayerState curr;
        long updatedMs;

        PlayerTrack(ModPayloads.LivePlayerState initial, long now) {
            this.prev = toInterpolated(initial);
            this.curr = initial;
            this.updatedMs = now;
        }

        void push(ModPayloads.LivePlayerState next, long now) {
            this.prev = interpolate(now);
            this.curr = next;
            this.updatedMs = now;
        }

        private static InterpolatedPlayer toInterpolated(ModPayloads.LivePlayerState s) {
            return new InterpolatedPlayer(
                    s.playerId(), s.name(),
                    s.relRight(), s.relUp(), s.relForward(),
                    s.relBodyYaw(), s.relHeadYaw(), s.headPitch(),
                    s.walkPos(), s.walkSpeed(), s.flags()
            );
        }

        InterpolatedPlayer interpolate(long now) {
            float t = Mth.clamp((now - updatedMs) / (float) INTERP_WINDOW_MS, 0.0f, 1.0f);
            return new InterpolatedPlayer(
                    curr.playerId(),
                    curr.name(),
                    Mth.lerp(t, prev.relRight(), curr.relRight()),
                    Mth.lerp(t, prev.relUp(), curr.relUp()),
                    Mth.lerp(t, prev.relForward(), curr.relForward()),
                    Mth.rotLerp(t, prev.relBodyYaw(), curr.relBodyYaw()),
                    Mth.rotLerp(t, prev.relHeadYaw(), curr.relHeadYaw()),
                    Mth.lerp(t, prev.headPitch(), curr.headPitch()),
                    Mth.lerp(t, prev.walkPos(), curr.walkPos()),
                    Mth.lerp(t, prev.walkSpeed(), curr.walkSpeed()),
                    curr.flags()
            );
        }
    }

    private static final class TrackCollectionEntry {
        final Map<UUID, PlayerTrack> tracks = new HashMap<>();
        long lastPacketMs;

        void update(List<ModPayloads.LivePlayerState> incomingList, long now) {
            this.lastPacketMs = now;
            if (incomingList == null || incomingList.isEmpty()) {
                this.tracks.clear();
                return;
            }
            Map<UUID, ModPayloads.LivePlayerState> incoming = new HashMap<>();
            for (ModPayloads.LivePlayerState s : incomingList) {
                incoming.put(s.playerId(), s);
                PlayerTrack track = this.tracks.get(s.playerId());
                if (track == null) {
                    this.tracks.put(s.playerId(), new PlayerTrack(s, now));
                } else {
                    track.push(s, now);
                }
            }
            this.tracks.keySet().removeIf(id -> !incoming.containsKey(id));
        }

        List<InterpolatedPlayer> sample(long now) {
            if (tracks.isEmpty()) {
                return List.of();
            }
            List<InterpolatedPlayer> out = new ArrayList<>(tracks.size());
            for (PlayerTrack track : tracks.values()) {
                out.add(track.interpolate(now));
            }
            return out;
        }
    }

    private static final class FrameSlotEntry {
        final TrackCollectionEntry collection = new TrackCollectionEntry();
        UUID activePanoramaId = null;
        boolean trackingActive = false;
        float smoothYaw = 0.0f;
        float smoothPitch = 0.0f;
        float smoothZoom = 1.0f;
        long lastRenderNs = 0L;
        boolean pendingSnap = true;
    }

    public static void onUpdate(ModPayloads.FrameLivePlayersPayload payload) {
        long now = System.currentTimeMillis();
        UUID pano = payload.activePanoramaId();
        boolean hasCustomPano = pano != null && !MemoryAtmospherePayload.EMPTY_UUID.equals(pano);
        boolean hasPlayers = payload.players() != null && !payload.players().isEmpty();

        if (!hasPlayers && !hasCustomPano && !payload.trackingActive()) {
            FRAMES.remove(payload.frameEntityId());
            return;
        }
        FrameSlotEntry entry = FRAMES.computeIfAbsent(payload.frameEntityId(), k -> new FrameSlotEntry());
        UUID nextPano = hasCustomPano ? pano : null;
        if (nextPano != null && !nextPano.equals(entry.activePanoramaId)) {
            entry.pendingSnap = true;
        }
        entry.activePanoramaId = nextPano;
        entry.trackingActive = payload.trackingActive();
        entry.collection.update(payload.players(), now);
    }

    public static UUID getActivePanoramaId(int frameEntityId) {
        FrameSlotEntry entry = FRAMES.get(frameEntityId);
        if (entry == null) {
            return null;
        }
        long now = System.currentTimeMillis();
        if (now - entry.collection.lastPacketMs > EXPIRE_MS) {
            return null;
        }
        return entry.activePanoramaId;
    }

    public static boolean isTrackingActive(int frameEntityId) {
        FrameSlotEntry entry = FRAMES.get(frameEntityId);
        if (entry == null) {
            return false;
        }
        return System.currentTimeMillis() - entry.collection.lastPacketMs <= EXPIRE_MS && entry.trackingActive;
    }

    public static List<InterpolatedPlayer> getInterpolatedPlayers(int frameEntityId) {
        FrameSlotEntry entry = FRAMES.get(frameEntityId);
        if (entry == null || entry.collection.tracks.isEmpty()) {
            return List.of();
        }
        long now = System.currentTimeMillis();
        if (now - entry.collection.lastPacketMs > EXPIRE_MS) {
            return List.of();
        }
        return entry.collection.sample(now);
    }

    public static PortalProjectionMath.GimbalPose stepGimbal(
            int frameEntityId,
            PortalProjectionMath.GimbalPose target
    ) {
        PortalProjectionMath.GimbalPose safeTarget = target != null ? target : PortalProjectionMath.GimbalPose.NEUTRAL;
        FrameSlotEntry entry = FRAMES.computeIfAbsent(frameEntityId, k -> new FrameSlotEntry());
        long nowNs = System.nanoTime();
        if (entry.pendingSnap || entry.lastRenderNs == 0L) {
            entry.smoothYaw = safeTarget.yawDeg();
            entry.smoothPitch = safeTarget.pitchDeg();
            entry.smoothZoom = safeTarget.zoom();
            entry.lastRenderNs = nowNs;
            entry.pendingSnap = false;
            return safeTarget;
        }
        float dt = Mth.clamp((nowNs - entry.lastRenderNs) / 1.0e9f, 0.0f, 0.1f);
        entry.lastRenderNs = nowNs;
        float alpha = 1.0f - (float) Math.exp(-dt * 7.0f);

        float yawDiff = Mth.wrapDegrees(safeTarget.yawDeg() - entry.smoothYaw);
        entry.smoothYaw = Mth.wrapDegrees(entry.smoothYaw + yawDiff * alpha);
        entry.smoothPitch = Mth.lerp(alpha, entry.smoothPitch, safeTarget.pitchDeg());
        entry.smoothZoom = Mth.lerp(alpha, entry.smoothZoom, safeTarget.zoom());
        return new PortalProjectionMath.GimbalPose(entry.smoothYaw, entry.smoothPitch, entry.smoothZoom);
    }

    public static void onObserversUpdate(ModPayloads.ViewpointObserversPayload payload) {
        UUID originId = payload.originViewpointId();
        if (originId == null || MemoryAtmospherePayload.EMPTY_UUID.equals(originId)) {
            return;
        }
        if (payload.observers() == null || payload.observers().isEmpty()) {
            WINDOW_OBSERVERS.remove(originId);
            return;
        }
        long now = System.currentTimeMillis();
        WINDOW_OBSERVERS.computeIfAbsent(originId, k -> new TrackCollectionEntry()).update(payload.observers(), now);
    }

    public static List<InterpolatedPlayer> getInterpolatedObservers(UUID originViewpointId) {
        if (originViewpointId == null) {
            return List.of();
        }
        TrackCollectionEntry entry = WINDOW_OBSERVERS.get(originViewpointId);
        if (entry == null || entry.tracks.isEmpty()) {
            return List.of();
        }
        long now = System.currentTimeMillis();
        if (now - entry.lastPacketMs > EXPIRE_MS) {
            WINDOW_OBSERVERS.remove(originViewpointId);
            return List.of();
        }
        return entry.sample(now);
    }

    public static void clearAll() {
        FRAMES.clear();
        WINDOW_OBSERVERS.clear();
    }
}
