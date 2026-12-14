package com.framebound;

import com.framebound.world.PhotoTravelService;
import com.framebound.world.FrameboundSavedData;
import com.framebound.world.FrameboundSavedData.ReturnAnchor;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.assertEquals;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PhotoTravelReturnTest {
    @Test
    void memoryWorldIsNeverAcceptedAsReturnDimension() {
        assertTrue(PhotoTravelService.isValidReturnDimension(ResourceLocation.withDefaultNamespace("overworld")));
        assertTrue(PhotoTravelService.isValidReturnDimension(ResourceLocation.withDefaultNamespace("the_nether")));
        assertTrue(PhotoTravelService.isValidReturnDimension(ResourceLocation.withDefaultNamespace("the_end")));

        assertFalse(PhotoTravelService.isValidReturnDimension(FrameboundMod.MEMORY_WORLD_KEY.location()));
        assertFalse(PhotoTravelService.isValidReturnDimension(null));
    }
    @Test
    void latestOutsideDepartureWinsEvenWithoutPriorReturn() {
        var data = new FrameboundSavedData();
        var player = UUID.randomUUID();
        var first = new ReturnAnchor(ResourceLocation.withDefaultNamespace("overworld"), 5,64,5,0,0,"A");
        var latest = new ReturnAnchor(ResourceLocation.withDefaultNamespace("the_end"), 31.25,71,-6.75,75,-14,"B");
        data.recordDeparture(player, first);
        data.recordDeparture(player, latest);
        assertEquals(latest, data.getReturnAnchor(player).orElseThrow());
        assertEquals(latest, ReturnAnchor.fromTag(latest.toTag()));
    }

    @Test
    void islandHopsPreserveOutsideAnchorAndReturnsArePerPlayer() {
        var data = new FrameboundSavedData();
        var player = UUID.randomUUID();
        var other = UUID.randomUUID();
        var start = new ReturnAnchor(ResourceLocation.withDefaultNamespace("overworld"), 1,70,3,15,4,"A");
        var inside = new ReturnAnchor(FrameboundMod.MEMORY_WORLD_KEY.location(), 200,80,32,5,3,"B");
        data.recordDeparture(player, start);
        data.recordDeparture(player, inside);
        data.recordDeparture(other, inside);
        assertEquals(start, data.getReturnAnchor(player).orElseThrow());
        assertTrue(data.getReturnAnchor(other).isEmpty());
        data.recordDeparture(other, start);
        data.clearReturnAnchor(player);
        assertTrue(data.getReturnAnchor(player).isEmpty());
        assertEquals(start, data.getReturnAnchor(other).orElseThrow());
    }
}
