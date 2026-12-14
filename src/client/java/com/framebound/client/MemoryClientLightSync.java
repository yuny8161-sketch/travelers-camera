package com.framebound.client;

import net.minecraft.client.Minecraft;
import net.minecraft.world.level.ChunkPos;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Deduplicated post-settle client section refresh queue for memory_world.
 * Ensures Sodium/vanilla mesh builders re-dirty affected sections a few ticks after
 * light updates commit to visibleSectionData, preventing in-flight zero-light meshes.
 */
public final class MemoryClientLightSync {
    public static final int DEFAULT_DELAY_TICKS = 3;
    public static final int MAX_CHUNKS_PER_TICK = 16;

    private static final Map<Long, PendingRefresh> PENDING = new LinkedHashMap<>();

    private MemoryClientLightSync() {
    }

    private static final class PendingRefresh {
        final int chunkX;
        final int chunkZ;
        int minSecY;
        int maxSecY;
        int ticksRemaining;

        PendingRefresh(int chunkX, int chunkZ, int minSecY, int maxSecY, int ticksRemaining) {
            this.chunkX = chunkX;
            this.chunkZ = chunkZ;
            this.minSecY = minSecY;
            this.maxSecY = maxSecY;
            this.ticksRemaining = ticksRemaining;
        }
    }

    public static void scheduleChunkRefresh(int chunkX, int chunkZ, int minSecY, int maxSecY) {
        if (minSecY > maxSecY) {
            return;
        }
        long key = ChunkPos.pack(chunkX, chunkZ);
        PendingRefresh existing = PENDING.get(key);
        if (existing != null) {
            existing.minSecY = Math.min(existing.minSecY, minSecY);
            existing.maxSecY = Math.max(existing.maxSecY, maxSecY);
            existing.ticksRemaining = DEFAULT_DELAY_TICKS;
        } else {
            PENDING.put(key, new PendingRefresh(chunkX, chunkZ, minSecY, maxSecY, DEFAULT_DELAY_TICKS));
        }
    }

    public static void clear() {
        PENDING.clear();
    }

    public static int pendingCount() {
        return PENDING.size();
    }

    public static void tick(Minecraft mc) {
        if (mc == null || mc.level == null || !MemoryAtmosphereClient.isInMemoryWorld(mc.level)) {
            clear();
            return;
        }
        if (PENDING.isEmpty()) {
            return;
        }

        List<PendingRefresh> due = null;
        Iterator<Map.Entry<Long, PendingRefresh>> it = PENDING.entrySet().iterator();
        while (it.hasNext()) {
            PendingRefresh entry = it.next().getValue();
            entry.ticksRemaining--;
            if (entry.ticksRemaining <= 0) {
                if (due == null) {
                    due = new ArrayList<>();
                }
                if (due.size() < MAX_CHUNKS_PER_TICK) {
                    due.add(entry);
                    it.remove();
                }
            }
        }

        if (due == null || due.isEmpty()) {
            return;
        }

        mc.level.getChunkSource().getLightEngine().runLightUpdates();
        int levelMinSec = mc.level.getMinSectionY();
        int levelMaxSecInclusive = mc.level.getMaxSectionY()+1 - 1;
        for (PendingRefresh r : due) {
            if (!mc.level.getChunkSource().hasChunk(r.chunkX, r.chunkZ)) {
                continue;
            }
            int fromSec = Math.max(levelMinSec, r.minSecY);
            int toSec = Math.min(levelMaxSecInclusive, r.maxSecY);
            for (int secY = fromSec; secY <= toSec; secY++) {
                mc.level.setSectionDirtyWithNeighbors(r.chunkX, secY, r.chunkZ);
            }
        }
    }
}
