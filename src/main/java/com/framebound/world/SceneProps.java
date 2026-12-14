package com.framebound.world;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.phys.AABB;
import java.util.Comparator;
import java.util.List;

public final class SceneProps {
    public static final String MARKER = "framebound:scene_prop";

    // Direct section writes bypass normal block entity creation. Rebuild only the shell.
    static void restoreShell(net.minecraft.world.level.chunk.LevelChunk chunk, net.minecraft.core.BlockPos pos) {
        var state = chunk.getBlockState(pos);
        var block = state.getBlock();
        if (RedstoneRecovery.machine(block) || block instanceof net.minecraft.world.level.block.BedBlock
                || block instanceof net.minecraft.world.level.block.AbstractChestBlock
                || block instanceof net.minecraft.world.level.block.ShulkerBoxBlock
                || block instanceof net.minecraft.world.level.block.BellBlock
                || block instanceof net.minecraft.world.level.block.DecoratedPotBlock) {
            chunk.getBlockEntity(pos.immutable(), net.minecraft.world.level.chunk.LevelChunk.EntityCreationType.IMMEDIATE);
        }
    }

    static CompoundTag appearance(CompoundTag raw) {
        CompoundTag look = new CompoundTag();
        for (String key : List.of("id","Type","CustomDisplayTile","DisplayState","DisplayOffset",
                "Pose","Small","ShowArms","NoBasePlate","Invisible","HandItems","ArmorItems")) {
            if (raw.contains(key)) look.put(key, raw.get(key).copy());
        }
        return look;
    }

    static boolean interactive(String id) {
        return switch (id) {
            case "minecraft:boat", "minecraft:chest_boat", "minecraft:minecart",
                    "minecraft:chest_minecart", "minecraft:hopper_minecart",
                    "minecraft:furnace_minecart", "minecraft:armor_stand" -> true;
            default -> false;
        };
    }

    public static Entity create(net.minecraft.server.level.ServerLevel level, CompoundTag look) {
        if (!interactive(look.getString("id"))) return null;
        CompoundTag tag = appearance(look);
        // Keep photographed equipment on display without creating removable copies.
        if ("minecraft:armor_stand".equals(tag.getString("id"))) {
            int locked = 0;
            for (String key : List.of("HandItems", "ArmorItems")) {
                var items = tag.getList(key, net.minecraft.nbt.Tag.TAG_COMPOUND);
                for (int i = 0; i < items.size(); i++) {
                    if (items.getCompound(i).isEmpty()) continue;
                    int slot = key.equals("ArmorItems") ? i + 1 : (i == 0 ? 0 : 5);
                    locked |= 1 << (slot + 8);
                }
            }
            tag.putInt("DisabledSlots", locked);
        }
        Entity entity = EntityType.loadEntityRecursive(tag, level, e -> e);
        if (entity != null) entity.setInvulnerable(true);
        return entity;
    }

    static void capture(ServerPlayer player, FrameboundSavedData.MemorySlotData slot,
                        List<PhotoCreatureStorage.CapturedCreatureEntry> entries) {
        var level = player.serverLevel();
        int r = Math.max(slot.maxRange, slot.coreRadius) + 1;
        var box = new AABB(player.getX()-r, level.getMinBuildHeight(), player.getZ()-r,
                player.getX()+r, level.getMaxBuildHeight(), player.getZ()+r);
        var props = level.getEntitiesOfClass(Entity.class, box, e -> e.isAlive()
                && (e instanceof Boat || e instanceof AbstractMinecart || e instanceof ArmorStand)
                && EntityType.getKey(e.getType()).getNamespace().equals("minecraft")
                && MemorySnapshotBuilder.signedDistanceInside(e.getX()-player.getX(), e.getZ()-player.getZ(),
                    slot.yaw,slot.pitch,slot.maxRange,slot.coreRadius,slot.horizontalAngle) >= 0);
        props.sort(Comparator.comparingDouble(e -> e.distanceToSqr(player)));
        for (var e : props.stream().limit(96).toList()) {
            CompoundTag look = appearance(e.saveWithoutId(new CompoundTag()));
            look.putString("id", EntityType.getKey(e.getType()).toString());
            if (look.sizeInBytes() > 65536) continue;
            float yaw = Mth.wrapDegrees(e.getYRot()-slot.yaw);
            entries.add(new PhotoCreatureStorage.CapturedCreatureEntry(MARKER, "", false,
                    e.getX()-player.getBlockX()-.5, e.getY()-player.getBlockY(), e.getZ()-player.getBlockZ()-.5,
                    yaw, yaw, e.getXRot(), look));
        }
    }
}
