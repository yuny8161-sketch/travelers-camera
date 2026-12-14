package com.framebound.world;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CreatureRecallTest {
    private static CompoundTag entry(String marker) {
        var nbt = new CompoundTag();
        var tags = new ListTag();
        tags.add(StringTag.valueOf(marker));
        nbt.put("Tags",tags);
        return new PhotoCreatureStorage.CapturedCreatureEntry(
                "minecraft:cow","Cow",false,0,0,0,0,0,0,nbt).toTag();
    }

    @Test void provenanceIncludesPlayerAndPhoto() {
        UUID owner=UUID.randomUUID(),photo=UUID.randomUUID();
        String prefix=PhotoCreatureStorage.releaseKey(owner,photo);
        String marker=prefix+"7:"+UUID.randomUUID();
        assertFalse(marker.startsWith(PhotoCreatureStorage.releaseKey(UUID.randomUUID(),photo)));
        assertFalse(marker.startsWith(PhotoCreatureStorage.releaseKey(owner,UUID.randomUUID())));
        assertFalse(CreatureSnapshotHelper.sanitizeRawNbt(entry(marker).getCompoundOrEmpty("nbt")).contains("Tags"));
    }

    @Test void recallingOneReleasePreservesOtherCopiesAndOriginalScene() {
        var entries=new ListTag();
        String prefix=PhotoCreatureStorage.releaseKey(UUID.randomUUID(),UUID.randomUUID())+"7:";
        String a=prefix+UUID.randomUUID(),b=prefix+UUID.randomUUID();
        entries.add(entry(a));
        entries.add(entry(b));
        entries.add(new CompoundTag());
        assertTrue(PhotoCreatureStorage.removeTaggedEntry(entries,a));
        assertEquals(2,entries.size());
        assertEquals(entry(b),entries.get(0));
        assertFalse(PhotoCreatureStorage.removeTaggedEntry(entries,a));
        assertEquals(new CompoundTag(),entries.get(1));
    }
}
