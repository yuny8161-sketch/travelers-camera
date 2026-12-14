package com.framebound;

import com.framebound.world.AlbumMotion;
import com.framebound.world.HandMotion;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class HandMotionTest {
    @Test void eyepieceCentresFromEitherHand() {
        for (int side : new int[]{1,-1}) {
            assertEquals(.56f*side,HandMotion.aim(0,side).x());
            var m=HandMotion.aim(HandMotion.AIM_MS,side);
            assertEquals(0,m.x()+m.scale()*3.25/16,1e-6);
            assertEquals(0,m.y()+m.scale()*4.25/16,1e-6);
            assertTrue(m.z()+m.scale()*5.5/16<-.05);
            assertEquals(0,m.yaw(),1e-6);
        }
    }

    @Test void claspReleasesBeforeFrontBoardTurns() {
        for (int side : new int[]{-1,1}) {
            float angle=0;
            for(int t=0;t<=HandMotion.READ_MS;t++) {
                var m=HandMotion.read(t,side);
                if(m.opening()>0) assertTrue(m.latch()>.99f);
                assertTrue(m.opening()>=angle);
                angle=m.opening();
            }
            var end=HandMotion.read(HandMotion.READ_MS,side);
            assertEquals(1,end.opening());
            assertEquals(0,end.x()-5.5*end.scale()/16,1e-6);
        }
    }

    @Test void guiDoesNotReopenAndCanCloseImmediately() {
        var motion=AlbumMotion.fromHand(1000);
        assertEquals(new AlbumMotion.Pose(1,1,0),motion.pose(1000));
        assertEquals(new AlbumMotion.Pose(1,1,1),motion.pose(1150));
        motion.close(1000);
        assertEquals(1,motion.pose(1000).opening());
        assertTrue(motion.ended(1460));
    }

    private List<com.google.gson.JsonElement> parts(String model) throws IOException {
        try(var in=getClass().getResourceAsStream("/assets/framebound/models/item/"+model+".json")) {
            assertNotNull(in);
            return JsonParser.parseReader(new InputStreamReader(in,StandardCharsets.UTF_8))
                    .getAsJsonObject().getAsJsonArray("elements").asList();
        }
    }

    @Test void movingPiecesReconstructClosedAlbum() throws IOException {
        var remaining=new ArrayList<>(parts("traveler_album"));
        for(var name:List.of("album_body","album_cover","album_clasp")) {
            var elements=parts(name);
            assertFalse(elements.isEmpty());
            for(var element:elements) assertTrue(remaining.remove(element),name);
        }
        assertTrue(remaining.isEmpty());
    }
}
