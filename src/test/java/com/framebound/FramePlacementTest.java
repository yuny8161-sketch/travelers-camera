package com.framebound;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static com.framebound.PhotoFrameSize.*;

class FramePlacementTest {
    private boolean fits(FramePlacement p, int x, int y, int width, int height) {
        int w = p.size().widthBlocks(), h = p.size().heightBlocks();
        int left = x + p.across() - (w-1)/2, bottom = y + p.up() - (h-1)/2;
        assertTrue(left <= x && x < left+w && bottom <= y && y < bottom+h);
        return left >= 0 && bottom >= 0 && left+w <= width && bottom+h <= height;
    }

    @Test void everyCellOfEverySupportedWall() {
        for (var size : values()) {
            for (int x=0; x<size.widthBlocks(); x++) for (int y=0; y<size.heightBlocks(); y++) {
                int a=x,b=y;
                var placed=FramePlacement.find(null,p->fits(p,a,b,size.widthBlocks(),size.heightBlocks()));
                assertEquals(size, placed.size());
            }
        }
    }

    @Test void prefersOriginAndRespectsSelection() {
        assertEquals(new FramePlacement(EPIC_SCROLL,2,1),FramePlacement.find(null,p->true));
        assertEquals(WIDE, FramePlacement.find(WIDE,p->true).size());
        assertEquals(SMALL,FramePlacement.find(SMALL,p->true).size());
        assertEquals(TALL,FramePlacement.find(WIDE,p->fits(p,0,0,1,2)).size());
        assertEquals(SMALL,FramePlacement.find(MURAL,p->fits(p,0,0,1,1)).size());
        assertNull(FramePlacement.find(null,p->false));
    }

    @Test void edgeAnchorsFollowAllFourWalls() {
        for (Direction face : Direction.Plane.HORIZONTAL) {
            var p = FramePlacement.find(null,c->fits(c,3,1,4,2));
            assertEquals(BlockPos.ZERO.relative(face.getClockWise(),2).below(),p.anchor(BlockPos.ZERO,face));
        }
    }
    @Test void changingSizesNeverWalksAwayFromFirstClick() {
        for (Direction face : Direction.Plane.HORIZONTAL) {
            BlockPos start = new BlockPos(10, 66, -90);
            var size = SMALL;
            do {
                var p = FramePlacement.nextFit(size, candidate -> true);
                size = p.size();
                assertEquals(start, p.anchor(start,face)
                        .relative(face.getClockWise(),(size.widthBlocks()-1)/2)
                        .below((size.heightBlocks()-1)/2));
            } while (size != SMALL);
        }
    }

    @Test void avoidsOccupiedSideAndSkipsImpossibleSizes() {
        var left = FramePlacement.nextFit(SMALL,p -> fits(p,1,0,2,1));
        assertEquals(new FramePlacement(WIDE,-1,0),left);
        assertEquals(TALL,FramePlacement.nextFit(SMALL,p -> fits(p,0,0,1,2)).size());
        assertNull(FramePlacement.nextFit(SMALL,p -> fits(p,0,0,1,1)));
    }
}
