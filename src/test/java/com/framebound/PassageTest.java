package com.framebound;

import com.framebound.world.Passage;
import com.framebound.world.Passage.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PassageTest {
    @Test void sourcesAndOverrides() {
        assertEquals(Effect.MIRROR, Passage.auto(Source.FRAME,PhotoKind.MEMORY,FrameStyle.WOOD,true));
        assertEquals(Effect.INK, Passage.auto(Source.FRAME,PhotoKind.LIVING,FrameStyle.SOLAR,false));
        assertEquals(Effect.MIRROR, Passage.auto(Source.PRINT,PhotoKind.MEMORY,FrameStyle.WOOD,false));
        assertEquals(Effect.MIRROR, Passage.auto(Source.ALBUM,PhotoKind.LIVING,FrameStyle.WOOD,false));
        assertEquals(Effect.MIRROR, Passage.auto(Source.STAND,PhotoKind.MEMORY,FrameStyle.WOOD,false));
        assertEquals(Effect.FRAMES, Passage.auto(Source.FRAME,PhotoKind.LIVING,FrameStyle.AMETHYST,true));
        for (var source : Source.values())
            assertEquals(source == Source.FRAME ? Effect.CLOCK : Effect.MIRROR,Passage.auto(source,PhotoKind.WARP,FrameStyle.AMETHYST,true));
    }

    @Test void archivedFlightCannotBePicked() {
        assertFalse(Passage.PLAYABLE.contains(Effect.FLIGHT));
        for (var source : Source.values())
            for (var kind : PhotoKind.values())
                for (var style : FrameStyle.values())
                    for (boolean portal : new boolean[]{true,false})
                        assertTrue(Passage.PLAYABLE.contains(Passage.auto(source,kind,style,portal)));
    }

    @Test void holdForLoadAndResumeOnArrival() {
        var p = new Passage(100,false);
        p.arrive(150);
        assertFalse(p.send(2179,false));
        assertTrue(p.send(2180,false));
        assertTrue(p.waiting());
        assertEquals(.6f,p.progress(6680));
        p.arrive(6680);
        assertFalse(p.waiting());
        p.arrive(7330);
        assertEquals(.8f,p.progress(7340),.001f);
        assertEquals(1f,p.progress(8000));
        assertFalse(p.expired(20000));
    }

    @Test void revisitCompletesInOneSecondWithoutLoading() {
        var p = new Passage(0,true);
        assertFalse(p.send(569,false));
        assertTrue(p.send(570,false));
        p.arrive(570);
        assertEquals(1f,p.progress(1000));
    }

    @Test void skippingAndTimeoutNeverDoubleSend() {
        var p = new Passage(0,false);
        assertTrue(p.send(250,true));
        assertFalse(p.send(255,true));
        assertFalse(p.send(2400,false));
        assertFalse(p.expired(6249));
        assertTrue(p.expired(6250));
        assertFalse(p.send(6250,true));
    }

    @Test void flightWaitsForArrivalBeforeUnfoldingAtEitherSpeed() {
        for (boolean quick : new boolean[]{false,true}) {
            int approach = quick ? 2700 : 3900;
            int reveal = quick ? 1800 : 2600;
            var trip = new Passage(0,quick,true);
            assertFalse(trip.send(approach-1,false));
            assertTrue(trip.send(approach,false));
            assertEquals(.6f,trip.progress(approach+1200));
            trip.arrive(approach+1200);
            assertEquals(.8f,trip.progress(approach+1200+reveal/2),.001f);
            assertEquals(1f,trip.progress(approach+1200+reveal));
        }
    }

    @Test void flightDoesNotChangeFrameTimingAndSkipsOnce() {
        var frame = new Passage(0,false,false);
        assertTrue(frame.send(2080,false));
        frame.arrive(2080);
        assertEquals(1f,frame.progress(3400));
        var flight = new Passage(0,false,true);
        assertTrue(flight.send(200,true));
        assertFalse(flight.send(3900,false));
    }
}
