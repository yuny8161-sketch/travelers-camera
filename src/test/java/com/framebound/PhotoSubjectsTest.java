package com.framebound;

import com.framebound.network.ModPayloads.PhotoSubjectsPayload;
import com.framebound.world.CreatureSnapshotHelper;
import io.netty.buffer.Unpooled;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PhotoSubjectsTest {
    @Test void subjectListKeepsTheCorrectPhotoAndEveryEntity() {
        for (int count : new int[]{0, 1, CreatureSnapshotHelper.MAX_SCENE_MOBS}) {
            var data = new PhotoSubjectsPayload(UUID.randomUUID(), Stream.generate(UUID::randomUUID).limit(count).toList());
            var buf = Unpooled.buffer();
            try {
                PhotoSubjectsPayload.STREAM_CODEC.encode(buf, data);
                assertEquals(data, PhotoSubjectsPayload.STREAM_CODEC.decode(buf));
                assertEquals(0, buf.readableBytes());
            } finally {
                buf.release();
            }
        }
    }
}
