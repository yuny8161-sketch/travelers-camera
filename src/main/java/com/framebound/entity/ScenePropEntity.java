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
    private static final EntityDataAccessor<String> LOOK =
            SynchedEntityData.defineId(ScenePropEntity.class, EntityDataSerializers.STRING);

    public ScenePropEntity(EntityType<? extends ScenePropEntity> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    public ScenePropEntity(Level level, CompoundTag look) {
        this(ModEntities.SCENE_PROP, level);
        entityData.set(LOOK, look.toString());
    }

    public CompoundTag look() { try { return net.minecraft.nbt.TagParser.parseCompoundFully(entityData.get(LOOK)); } catch(Exception ex){ return new CompoundTag(); } }

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(LOOK, "{}");
    }

    @Override protected void addAdditionalSaveData(net.minecraft.world.level.storage.ValueOutput tag) {
        tag.store("Appearance",CompoundTag.CODEC,look());
    }

    @Override protected void readAdditionalSaveData(net.minecraft.world.level.storage.ValueInput tag) {
        entityData.set(LOOK, tag.read("Appearance",CompoundTag.CODEC).orElseGet(CompoundTag::new).toString());
    }

    @Override public boolean hurtServer(net.minecraft.server.level.ServerLevel server, net.minecraft.world.damagesource.DamageSource source,float amount) { return false; }
    private boolean checked;

    @Override public void tick() {
        // Upgrade previously populated photos once their chunks start ticking.
        if (checked || !(level() instanceof net.minecraft.server.level.ServerLevel server)) return;
        checked = true;
        Entity replacement = SceneProps.create(server, look());
        if (replacement == null) return;
        replacement.snapTo(getX(), getY(), getZ(), getYRot(), getXRot());
        entityTags().forEach(replacement::addTag);
        if (server.addFreshEntity(replacement)) discard();
    }
}
