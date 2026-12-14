package com.framebound.world;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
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

    static CompoundTag snapshot(Entity e) {
        var out = net.minecraft.world.level.storage.TagValueOutput.createWithContext(net.minecraft.util.ProblemReporter.DISCARDING,e.registryAccess());
        e.saveWithoutId(out);
        return out.buildResult();
    }

    static CompoundTag appearance(CompoundTag raw) {
        CompoundTag look = new CompoundTag();
        for (String key : List.of("id","Type","CustomDisplayTile","DisplayState","DisplayOffset",
                "Pose","Small","ShowArms","NoBasePlate","Invisible","equipment","HandItems","ArmorItems")) {
            if (raw.contains(key)) look.put(key, raw.get(key).copy());
        }
        return look;
    }

    static boolean interactive(String id) {
        if (id.matches("minecraft:(?:acacia|birch|cherry|dark_oak|jungle|mangrove|oak|pale_oak|poplar|spruce)_(?:chest_)?boat|minecraft:bamboo_(?:chest_)?raft")) return true;
        return switch (id) {
            case "minecraft:boat", "minecraft:chest_boat", "minecraft:minecart",
                    "minecraft:chest_minecart", "minecraft:hopper_minecart",
                    "minecraft:furnace_minecart", "minecraft:armor_stand" -> true;
            default -> false;
        };
    }

    public static Entity create(net.minecraft.server.level.ServerLevel level, CompoundTag look) {
        if (!interactive(look.getStringOr("id", ""))) return null;
        CompoundTag tag = appearance(look);
        // Keep photographed equipment on display without creating removable copies.
        if ("minecraft:armor_stand".equals(tag.getStringOr("id", ""))) {
            int locked = 0;
            var equipment=tag.getCompoundOrEmpty("equipment");
            var slots=List.of("mainhand","feet","legs","chest","head","offhand");
            for(int i=0;i<slots.size();i++) if(equipment.contains(slots.get(i))) locked |= 1 << (i+8);
            for (String key : List.of("HandItems", "ArmorItems")) {
                var items = tag.getListOrEmpty(key);
                for (int i = 0; i < items.size(); i++) {
                    if (items.getCompoundOrEmpty(i).isEmpty()) continue;
                    int slot = key.equals("ArmorItems") ? i + 1 : (i == 0 ? 0 : 5);
                    locked |= 1 << (slot + 8);
                }
            }
            tag.putInt("DisabledSlots", locked);
        }
        Entity entity = EntityType.loadEntityRecursive(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING,level.registryAccess(),tag), level, net.minecraft.world.entity.EntitySpawnReason.LOAD, e -> e);
        if (entity != null) entity.setPermanentlyInvulnerable(true);
        return entity;
    }

    static void capture(ServerPlayer player, FrameboundSavedData.MemorySlotData slot,
                        List<PhotoCreatureStorage.CapturedCreatureEntry> entries) {
        var level = player.level();
        int r = Math.max(slot.maxRange, slot.coreRadius) + 1;
        var box = new AABB(player.getX()-r, level.getMinY(), player.getZ()-r,
                player.getX()+r, level.getMaxY() + 1, player.getZ()+r);
        var props = level.getEntitiesOfClass(Entity.class, box, e -> e.isAlive()
                && (e instanceof AbstractBoat || e instanceof AbstractMinecart || e instanceof ArmorStand)
                && EntityType.getKey(e.getType()).getNamespace().equals("minecraft")
                && MemorySnapshotBuilder.signedDistanceInside(e.getX()-player.getX(), e.getZ()-player.getZ(),
                    slot.yaw,slot.pitch,slot.maxRange,slot.coreRadius,slot.horizontalAngle) >= 0);
        props.sort(Comparator.comparingDouble(e -> e.distanceToSqr(player)));
        for (var e : props.stream().limit(96).toList()) {
            CompoundTag look = appearance(snapshot(e));
            look.putString("id", EntityType.getKey(e.getType()).toString());
            if (look.sizeInBytes() > 65536) continue;
            float yaw = Mth.wrapDegrees(e.getYRot()-slot.yaw);
            entries.add(new PhotoCreatureStorage.CapturedCreatureEntry(MARKER, "", false,
                    e.getX()-player.getBlockX()-.5, e.getY()-player.getBlockY(), e.getZ()-player.getBlockZ()-.5,
                    yaw, yaw, e.getXRot(), look));
        }
    }
}
