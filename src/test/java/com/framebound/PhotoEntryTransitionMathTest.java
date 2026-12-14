package com.framebound;

import com.framebound.world.PhotoEntryTransitionMath.Rect;
import static com.framebound.world.PhotoEntryTransitionMath.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PhotoEntryTransitionMathTest {
    @Test void wallApproachHasTwoBalancedSteps() {
        assertEquals(0,steps(0).forward());
        assertEquals(.5,steps(.5f).forward(),1e-6);
        assertEquals(1,steps(1).forward(),1e-6);
        assertEquals(.034,steps(.25f).lift(),1e-6);
        assertEquals(.034,steps(.75f).lift(),1e-6);
        assertEquals(0,steps(.5f).lift(),1e-6);
        assertEquals(steps(.25f).sway(),-steps(.75f).sway(),1e-6);
        for(int i=1;i<=100;i++) assertTrue(steps(i/100f).forward()>=steps((i-1)/100f).forward());
    }

    @Test void wallDissolvesOnlyDuringSecondStepAndStopsShort() {
        assertEquals(0,steps(.6f).dissolve());
        assertEquals(1,steps(1).dissolve());
        assertEquals(0,cameraTravel(.12));
        assertEquals(.33,cameraTravel(.5),1e-6);
        assertEquals(1.55,cameraTravel(6),1e-6);
    }

    @Test void approachAndFocusClampAtBothEnds() {
        assertEquals(0,ease(-1));
        assertEquals(.5f,ease(.5f));
        assertEquals(1,ease(2));
        assertEquals(1,zoom(0,false));
        assertEquals(.88f,zoom(1,false),.0001);
        assertEquals(.84f,zoom(1,true),.0001);
    }

    @Test void fullScreenCoverIsCenteredAndNeverStretched() {
        for (int w:new int[]{320,720,1920,3440}) {
            Rect r=new Rect(0,0,w,1080).cover();
            assertTrue(r.w()>=w && r.h()>=1080);
            assertEquals(16f/9,r.w()/r.h(),.0001);
            assertEquals(w/2f,r.x()+r.w()/2,.001);
            assertEquals(540,r.y()+r.h()/2,.001);
        }
    }

    @Test void pageStartsAtItsOwnPosition() {
        Rect a=new Rect(12,40,152,86),b=new Rect(0,0,400,240);
        assertEquals(a,a.mix(b,0));
        assertEquals(b,a.mix(b,1));
        assertEquals(new Rect(6,20,276,163),a.mix(b,.5f));
    }

    @Test void doNotRevealDuringLightingOrMissingChunks() {
        assertFalse(reveal(199,5));
        assertFalse(reveal(1700,4));
        assertTrue(reveal(250,5));
        assertFalse(reveal(1799,0));
        assertTrue(reveal(1800,0));
    }

    @Test void fadeIsMonotoneAndReturnIsShorter() {
        for(boolean back:new boolean[]{true,false}) {
            int end=back?450:650;
            assertEquals(1,alpha(0,back));
            assertEquals(.5f,alpha(end/2,back));
            for (int i=0;i<end;i++) assertTrue(alpha(i,back)>=alpha(i+1,back));
            assertEquals(0,alpha(end,back));
        }
    }

    @Test void walkingRequiresIntentAndFrontSide() {
        assertTrue(walk(true,false,false,0,.4,.1,.2,2,2,.8,.1));
        for(double dist:new double[]{-.1,.65,1})
            assertFalse(walk(true,false,false,0,dist,0,0,2,2,.8,.1));
        assertFalse(walk(true,false,false,0,.4,1,0,2,2,.8,.1));
        assertFalse(walk(true,false,false,0,.4,0,-1,2,2,.8,.1));
        assertFalse(walk(true,false,false,0,.4,0,0,2,2,.55,.1));
        assertFalse(walk(true,false,false,0,.4,0,0,2,2,.9,0));
    }

    @Test void gallerySafeguardsAndCooldown() {
        for (int i=50;i>0;i--) assertFalse(walk(true,false,false,i,.4,0,0,2,2,1,1));
        assertFalse(walk(false,false,false,0,.4,0,0,1,1,1,1));
        assertFalse(walk(true,true,false,0,.4,0,0,2,2,1,1));
        assertFalse(walk(true,false,true,0,.4,0,0,2,2,1,1));
    }
}
