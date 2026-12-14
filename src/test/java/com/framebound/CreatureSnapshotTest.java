package com.framebound;

import com.framebound.world.CreatureSnapshotHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CreatureSnapshotTest {
    @Test
    void sanitizeRawNbtStripsIdentityAndTransientStateWhileKeepingVariants() {
        CompoundTag raw = new CompoundTag();
        raw.putString("id", "minecraft:axolotl");
        raw.putUUID("UUID", UUID.randomUUID());
        raw.putInt("Variant", 4); // Blue axolotl variant
        raw.putString("CustomName", "\"Little Blue\"");
        raw.putFloat("Health", 14.0f);
        raw.put("Brain", new CompoundTag());
        raw.put("Leash", new CompoundTag());
        raw.put("Passengers", new ListTag());
        raw.putUUID("AngryAt", UUID.randomUUID());
        raw.putInt("AngerTime", 400);
        raw.putBoolean("Invulnerable", true);
        raw.putBoolean("NoAI", true);
        raw.putBoolean("NoGravity", true);
        raw.putBoolean("Silent", true);
        raw.putBoolean("PersistenceRequired", true);
        raw.putBoolean("IsImmuneToZombification", true);
        raw.putInt("Invul", 220);
        raw.putShort("Fire", (short) 160);

        ListTag oldPos = new ListTag();
        oldPos.add(DoubleTag.valueOf(100.0));
        oldPos.add(DoubleTag.valueOf(64.0));
        oldPos.add(DoubleTag.valueOf(-200.0));
        raw.put("Pos", oldPos);

        CompoundTag clean = CreatureSnapshotHelper.sanitizeRawNbt(raw);
        assertEquals("minecraft:axolotl", clean.getString("id"));
        assertEquals(4, clean.getInt("Variant"));
        assertEquals("\"Little Blue\"", clean.getString("CustomName"));
        assertEquals(14.0f, clean.getFloat("Health"));

        assertFalse(clean.hasUUID("UUID"));
        assertFalse(clean.contains("Pos"));
        assertFalse(clean.contains("Brain"));
        assertFalse(clean.contains("Leash"));
        assertFalse(clean.contains("Passengers"));
        assertFalse(clean.contains("AngryAt"));
        assertFalse(clean.contains("AngerTime"));
        assertFalse(clean.contains("Invulnerable"));
        assertFalse(clean.contains("NoAI"));
        assertFalse(clean.contains("NoGravity"));
        assertFalse(clean.contains("Silent"));
        assertFalse(clean.contains("PersistenceRequired"));
        assertFalse(clean.contains("IsImmuneToZombification"));
        assertFalse(clean.contains("Invul"));
        assertFalse(clean.contains("Fire"));

        // Prepare spawn tag at a new release position and orientation
        CompoundTag spawn = CreatureSnapshotHelper.prepareSpawnTag(clean, 12.5, 80.0, -30.5, 135.0f, 140.0f, -5.0f);
        assertFalse(spawn.hasUUID("UUID"));
        ListTag pos = spawn.getList("Pos", Tag.TAG_DOUBLE);
        assertEquals(12.5, pos.getDouble(0));
        assertEquals(80.0, pos.getDouble(1));
        assertEquals(-30.5, pos.getDouble(2));

        ListTag rot = spawn.getList("Rotation", Tag.TAG_FLOAT);
        assertEquals(135.0f, rot.getFloat(0));
        assertEquals(-5.0f, rot.getFloat(1));
        assertEquals(140.0f, spawn.getFloat("HeadYaw"));

        // Zero or negative health must be stripped so released mobs don't die instantly
        CompoundTag deadMob = new CompoundTag();
        deadMob.putString("id", "minecraft:sheep");
        deadMob.putFloat("Health", 0.0f);
        assertFalse(CreatureSnapshotHelper.sanitizeRawNbt(deadMob).contains("Health"));
        assertTrue(CreatureSnapshotHelper.sanitizeRawNbt(raw).contains("Health"));
    }
}
