package com.framebound;

import com.framebound.world.FrameboundSavedData;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MemorySlotGridTest {
    @Test
    void slotsHaveAtLeast2048BlockSeparationAndNoDuplicates() {
        Set<String> centers = new HashSet<>();
        for (int i = 0; i < 200; i++) {
            int cx = FrameboundSavedData.slotCenterX(i);
            int cz = FrameboundSavedData.slotCenterZ(i);
            assertTrue(centers.add(cx + "," + cz), "Duplicate center at slot " + i);
            assertEquals(0, cx % 2048);
            assertEquals(0, cz % 2048);
        }

        for (int a = 0; a < 80; a++) {
            for (int b = a + 1; b < 80; b++) {
                int dx = Math.abs(FrameboundSavedData.slotCenterX(a) - FrameboundSavedData.slotCenterX(b));
                int dz = Math.abs(FrameboundSavedData.slotCenterZ(a) - FrameboundSavedData.slotCenterZ(b));
                assertTrue(Math.max(dx, dz) >= 2048, "Slots " + a + " and " + b + " too close");
            }
        }
    }
}
