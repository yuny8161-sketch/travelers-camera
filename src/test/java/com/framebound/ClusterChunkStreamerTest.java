package com.framebound;

import com.framebound.world.ClusterChunkStreamer;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class ClusterChunkStreamerTest {
    @Test
    void streamRadiusClampsViewDistance() {
        assertEquals(4, ClusterChunkStreamer.streamRadius(2));
        assertEquals(9, ClusterChunkStreamer.streamRadius(8));
        assertEquals(12, ClusterChunkStreamer.streamRadius(32));
    }

    @Test
    void selectNearestPicksClosestWithinRadiusAndRespectsMax() {
        long c00 = ChunkPos.asLong(0, 0);
        long c10 = ChunkPos.asLong(1, 0);
        long c33 = ChunkPos.asLong(3, 3);
        long c20 = ChunkPos.asLong(20, 20);
        Set<Long> pending = Set.of(c00, c10, c33, c20);

        List<Long> picked = ClusterChunkStreamer.selectNearest(pending, List.of(new int[]{0, 0}), 4, 2);
        assertEquals(List.of(c00, c10), picked);
        assertFalse(picked.contains(c20));

        List<Long> allInRange = ClusterChunkStreamer.selectNearest(pending, List.of(new int[]{0, 0}), 4, 10);
        assertEquals(List.of(c00, c10, c33), allInRange);
        assertFalse(allInRange.contains(c20));

        assertTrue(ClusterChunkStreamer.selectNearest(pending, List.of(new int[]{0, 0}), 4, 0).isEmpty());
    }

    @Test
    void selectNearestCombinesMultiplePlayersAndDeduplicates() {
        long c10 = ChunkPos.asLong(1, 0);
        long c19 = ChunkPos.asLong(20, 19);
        long c20 = ChunkPos.asLong(20, 20);
        Set<Long> pending = Set.of(c10, c19, c20);

        List<Long> picked = ClusterChunkStreamer.selectNearest(
                pending,
                List.of(new int[]{0, 0}, new int[]{20, 20}),
                4,
                5
        );
        assertEquals(3, picked.size());
        assertEquals(c20, picked.get(0));
        assertTrue(picked.contains(c10));
        assertTrue(picked.contains(c19));
    }
}
