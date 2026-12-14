package com.framebound;

import com.framebound.world.MemorySnapshotBackup;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class MemorySnapshotBackupTest {
    @Test
    void packAndUnpackByteIndicesRoundTripsFullUnsignedRange() {
        int[] indices = new int[MemorySnapshotBackup.SECTION_CELLS];
        for (int i = 0; i < indices.length; i++) {
            indices[i] = i % 256;
        }
        byte[] packed = MemorySnapshotBackup.packByteIndices(indices);
        int[] unpacked = MemorySnapshotBackup.unpackByteIndices(packed);
        assertArrayEquals(indices, unpacked);

        assertThrows(IllegalArgumentException.class, () -> MemorySnapshotBackup.packByteIndices(new int[10]));
        assertThrows(IllegalArgumentException.class, () -> MemorySnapshotBackup.unpackByteIndices(new byte[10]));
    }
}
