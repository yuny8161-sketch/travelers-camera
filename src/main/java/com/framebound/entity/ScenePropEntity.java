package com.framebound.entity;

import com.framebound.ModEntities;
import com.framebound.world.SceneProps;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

/** Inert visual copy. No inventory, riders, physics, drops or ticking vehicle logic. */
public final class ScenePropEntity extends Entity {
    private static final EntityDataAccessor<CompoundTag> LOOK =
            SynchedEntityData.defineId(ScenePropEntity.class, EntityDataSerializers.COMPOUND_TAG);

    public ScenePropEntity(EntityType<? extends ScenePropEntity> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    public ScenePropEntity(Level level, CompoundTag look) {
        this(ModEntities.SCENE_PROP, level);
        entityData.set(LOOK, look.copy());
    }

    public CompoundTag look() { return entityData.get(LOOK); }

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(LOOK, new CompoundTag());
    }

    @Override protected void addAdditionalSaveData(CompoundTag tag) {
        tag.put("Appearance", look().copy());
    }

    @Override protected void readAdditionalSaveData(CompoundTag tag) {
        entityData.set(LOOK, tag.getCompound("Appearance"));
    }

    private boolean checked;

    @Override public void tick() {
        // Upgrade previously populated photos once their chunks start ticking.
        if (checked || !(level() instanceof net.minecraft.server.level.ServerLevel server)) return;
        checked = true;
        Entity replacement = SceneProps.create(server, look());
        if (replacement == null) return;
        replacement.moveTo(getX(), getY(), getZ(), getYRot(), getXRot());
        getTags().forEach(replacement::addTag);
        if (server.addFreshEntity(replacement)) discard();
    }
}
