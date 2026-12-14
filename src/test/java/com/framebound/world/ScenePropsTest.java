package com.framebound.world;

import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ScenePropsTest {
    @Test void redstoneDelayIsRelativeToSourceTime() {
        assertEquals(4, RedstoneRecovery.delay(10004,10000));
        assertEquals(1, RedstoneRecovery.delay(99,100));
        assertEquals(1, RedstoneRecovery.delay(100,100));
    }
    @Test void interactivePropsExcludeDangerousOrUnknownTypes() {
        for (String id : new String[]{"boat","chest_boat","oak_boat","cherry_chest_boat","bamboo_raft","bamboo_chest_raft","minecart","chest_minecart",
                "hopper_minecart","furnace_minecart","armor_stand"})
            assertTrue(SceneProps.interactive("minecraft:" + id));
        for (String id : new String[]{"minecraft:tnt_minecart","minecraft:command_block_minecart",
                "minecraft:spawner_minecart","other:boat",""})
            assertFalse(SceneProps.interactive(id));
    }

    @Test void keepsAppearanceWithoutInventoryOrPassengers() {
        CompoundTag raw = new CompoundTag();
        raw.putString("id","minecraft:chest_boat");
        raw.putString("Type","birch");
        for (String key : new String[]{"Items","Passengers","UUID","Pos","Motion","LootTable","Command"})
            raw.putString(key,"removed");
        var look = SceneProps.appearance(raw);
        assertEquals(2, look.size());
        assertEquals("birch",look.getStringOr("Type", ""));
        assertTrue(raw.contains("Items"));
    }

    @Test void propsRoundTripWithRelativePositionAndPose() {
        var tag = new CompoundTag();
        tag.putString("id","minecraft:armor_stand");
        tag.putBoolean("ShowArms",true);
        var entry = new PhotoCreatureStorage.CapturedCreatureEntry(SceneProps.MARKER,"",false,
                -2.5,3,1.75,90,90,0,SceneProps.appearance(tag));
        assertEquals(entry,PhotoCreatureStorage.CapturedCreatureEntry.fromTag(entry.toTag()));
    }

    @Test void rebuildingGalleryInvalidatesOnlyItsOwnContexts() {
        var data = new FrameboundSavedData();
        for (String key : new String[]{"c1_0","c1_3","c11_0","s1"}) data.markCreatureContextPopulated(key);
        data.clearClusterCreatureContexts(1);
        assertFalse(data.isCreatureContextPopulated("c1_0"));
        assertFalse(data.isCreatureContextPopulated("c1_3"));
        assertTrue(data.isCreatureContextPopulated("c11_0"));
        assertTrue(data.isCreatureContextPopulated("s1"));
    }
}
