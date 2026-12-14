package com.framebound.world;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Fox;
import net.minecraft.world.entity.animal.MushroomCow;
import net.minecraft.world.entity.animal.Panda;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.animal.axolotl.Axolotl;
import net.minecraft.world.entity.animal.goat.Goat;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.ElderGuardian;
import net.minecraft.world.entity.monster.Ghast;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.item.DyeColor;

import java.util.List;

/**
 * Pure & world-side helpers for capturing, sanitizing, classifying, and safely respawning
 * Living Photography creatures while guaranteeing zero wild spawns, zero UUID collisions,
 * and zero destructive AI inside paintings.
 */
public final class CreatureSnapshotHelper {
    public static final String SNAPSHOT_MOB_TAG = "framebound_snapshot_mob";
    public static final String CTX_TAG_PREFIX = "framebound_ctx_";
    public static final int MAX_SCENE_MOBS = 40;

    private static final List<String> STRIPPED_KEYS = List.of(
            "UUID",
            "Pos",
            "Motion",
            "Rotation",
            "Passengers",
            "Leash",
            "leash",
            "PortalCooldown",
            "SleepingX",
            "SleepingY",
            "SleepingZ",
            "HomePosX",
            "HomePosY",
            "HomePosZ",
            "AngryAt",
            "AngerTime",
            "HurtBy",
            "HurtByTimestamp",
            "Brain",
            "ActiveEffects",
            "active_effects",
            "Tags",
            "DeathTime",
            "HurtTime",
            "Fire",
            "OnGround",
            "Invulnerable",
            "NoAI",
            "NoGravity",
            "Silent",
            "PersistenceRequired",
            "IsImmuneToZombification",
            "Invul"
    );

    private CreatureSnapshotHelper() {
    }

    public static boolean isRareVariant(Mob mob) {
        if (mob == null) {
            return false;
        }
        if (mob.hasCustomName()) {
            return true;
        }
        if (mob instanceof Axolotl ax && ax.getVariant() == Axolotl.Variant.BLUE) {
            return true;
        }
        if (mob instanceof Sheep sheep && sheep.getColor() == DyeColor.PINK) {
            return true;
        }
        if (mob instanceof Panda panda && panda.isBrown()) {
            return true;
        }
        if (mob instanceof Fox fox && fox.getVariant() == Fox.Type.SNOW) {
            return true;
        }
        if (mob instanceof MushroomCow mooshroom && mooshroom.getVariant() == MushroomCow.MushroomType.BROWN) {
            return true;
        }
        if (mob instanceof Goat goat && goat.isScreamingGoat()) {
            return true;
        }
        if (mob instanceof Creeper creeper && creeper.isPowered()) {
            return true;
        }
        return mob instanceof EnderDragon
                || mob instanceof WitherBoss
                || mob instanceof Warden
                || mob instanceof ElderGuardian;
    }

    public static boolean mustStayFrozenInMemory(Entity entity) {
        return entity instanceof EnderDragon
                || entity instanceof WitherBoss
                || entity instanceof Ghast;
    }

    public static CompoundTag sanitizeMobNbt(Mob mob) {
        CompoundTag raw = new CompoundTag();
        mob.save(raw);
        ResourceLocation key = EntityType.getKey(mob.getType());
        if (key != null && (!raw.contains("id", Tag.TAG_STRING) || raw.getString("id").isBlank())) {
            raw.putString("id", key.toString());
        }
        return sanitizeRawNbt(raw);
    }

    public static CompoundTag sanitizeRawNbt(CompoundTag raw) {
        CompoundTag clean = raw != null ? raw.copy() : new CompoundTag();
        for (String key : STRIPPED_KEYS) {
            clean.remove(key);
        }
        if (clean.contains("Health", Tag.TAG_ANY_NUMERIC) && clean.getFloat("Health") <= 0.0f) {
            clean.remove("Health");
        }
        return clean;
    }

    public static CompoundTag prepareSpawnTag(
            CompoundTag sanitized,
            double x,
            double y,
            double z,
            float yaw,
            float headYaw,
            float pitch
    ) {
        CompoundTag spawn = sanitized != null ? sanitized.copy() : new CompoundTag();
        spawn.remove("UUID");

        ListTag pos = new ListTag();
        pos.add(DoubleTag.valueOf(x));
        pos.add(DoubleTag.valueOf(y));
        pos.add(DoubleTag.valueOf(z));
        spawn.put("Pos", pos);

        ListTag motion = new ListTag();
        motion.add(DoubleTag.valueOf(0.0));
        motion.add(DoubleTag.valueOf(0.0));
        motion.add(DoubleTag.valueOf(0.0));
        spawn.put("Motion", motion);

        ListTag rot = new ListTag();
        rot.add(FloatTag.valueOf(yaw));
        rot.add(FloatTag.valueOf(pitch));
        spawn.put("Rotation", rot);

        spawn.putFloat("HeadYaw", headYaw);
        return spawn;
    }
}
