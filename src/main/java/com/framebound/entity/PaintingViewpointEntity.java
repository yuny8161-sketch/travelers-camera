package com.framebound.entity;

import com.framebound.network.ModPayloads;
import com.framebound.world.PaintingViewpointManager;
import com.framebound.world.PhotoTravelService;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

import java.util.UUID;

/**
 * In-painting floating external window / camera viewpoint entity.
 * Shows where the outside wall frame is looking from, lets players walk/click back out,
 * and allows placing extra camera angles for multi-camera director switching.
 */
public class PaintingViewpointEntity extends Entity {
    public static final int DISPLAY_FULL = 0;
    public static final int DISPLAY_MINIMAL = 1;
    public static final int DISPLAY_HIDDEN = 2;

    private static final EntityDataAccessor<String> DATA_VIEWPOINT_ID =
            SynchedEntityData.defineId(PaintingViewpointEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Integer> DATA_SLOT_INDEX =
            SynchedEntityData.defineId(PaintingViewpointEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_ORIGIN =
            SynchedEntityData.defineId(PaintingViewpointEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> DATA_DISPLAY_MODE =
            SynchedEntityData.defineId(PaintingViewpointEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<String> DATA_LABEL =
            SynchedEntityData.defineId(PaintingViewpointEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Boolean> DATA_ACTIVE_CAMERA =
            SynchedEntityData.defineId(PaintingViewpointEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> DATA_OBSERVER_COUNT =
            SynchedEntityData.defineId(PaintingViewpointEntity.class, EntityDataSerializers.INT);

    private int clusterIndex = -1;
    private int islandIndex = -1;
    private double captureEyeX;
    private double captureEyeY;
    private double captureEyeZ;
    private float captureYaw;

    public PaintingViewpointEntity(EntityType<? extends PaintingViewpointEntity> entityType, Level level) {
        super(entityType, level);
        this.noPhysics = true;
        this.setNoGravity(true);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_VIEWPOINT_ID, "");
        builder.define(DATA_SLOT_INDEX, -1);
        builder.define(DATA_ORIGIN, true);
        builder.define(DATA_DISPLAY_MODE, DISPLAY_FULL);
        builder.define(DATA_LABEL, "");
        builder.define(DATA_ACTIVE_CAMERA, false);
        builder.define(DATA_OBSERVER_COUNT, 0);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (DATA_ORIGIN.equals(key)) {
            this.setBoundingBox(this.makeBoundingBox());
        }
    }

    public void configureServerState(
            UUID viewpointId,
            int slotIndex,
            int clusterIndex,
            int islandIndex,
            boolean origin,
            int displayMode,
            String label,
            double visualX,
            double visualY,
            double visualZ,
            double captureEyeX,
            double captureEyeY,
            double captureEyeZ,
            float captureYaw
    ) {
        this.clusterIndex = clusterIndex;
        this.islandIndex = islandIndex;
        this.captureEyeX = captureEyeX;
        this.captureEyeY = captureEyeY;
        this.captureEyeZ = captureEyeZ;
        this.captureYaw = captureYaw;

        this.entityData.set(DATA_VIEWPOINT_ID, viewpointId != null ? viewpointId.toString() : "");
        this.entityData.set(DATA_SLOT_INDEX, slotIndex);
        this.entityData.set(DATA_ORIGIN, origin);
        this.entityData.set(DATA_DISPLAY_MODE, Math.max(DISPLAY_FULL, Math.min(DISPLAY_HIDDEN, displayMode)));
        this.entityData.set(DATA_LABEL, label != null ? label : "");

        this.setYRot(captureYaw);
        this.setXRot(0.0f);
        this.setPos(visualX, visualY, visualZ);
        this.setBoundingBox(this.makeBoundingBox());
    }

    public UUID getViewpointUuid() {
        String raw = this.entityData.get(DATA_VIEWPOINT_ID);
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    public int getSlotIndex() {
        return this.entityData.get(DATA_SLOT_INDEX);
    }

    public boolean isOriginWindow() {
        return this.entityData.get(DATA_ORIGIN);
    }

    public int getDisplayMode() {
        return this.entityData.get(DATA_DISPLAY_MODE);
    }

    public void setDisplayMode(int mode) {
        this.entityData.set(DATA_DISPLAY_MODE, Math.max(DISPLAY_FULL, Math.min(DISPLAY_HIDDEN, mode)));
    }

    public String getLabel() {
        return this.entityData.get(DATA_LABEL);
    }

    public boolean isActiveCamera() {
        return this.entityData.get(DATA_ACTIVE_CAMERA);
    }

    public void setActiveCamera(boolean active) {
        this.entityData.set(DATA_ACTIVE_CAMERA, active);
    }

    public int getObserverCount() {
        return this.entityData.get(DATA_OBSERVER_COUNT);
    }

    public void setObserverCount(int count) {
        this.entityData.set(DATA_OBSERVER_COUNT, Math.max(0, count));
    }

    public int getClusterIndex() {
        return clusterIndex;
    }

    public int getIslandIndex() {
        return islandIndex;
    }

    @Override
    protected AABB makeBoundingBox(net.minecraft.world.phys.Vec3 location) {
        double yawRad = Math.toRadians(this.getYRot());
        double rightX = Math.abs(-Math.cos(yawRad));
        double rightZ = Math.abs(-Math.sin(yawRad));
        double fwdX = Math.abs(-Math.sin(yawRad));
        double fwdZ = Math.abs(Math.cos(yawRad));

        double halfWidth = isOriginWindow() ? 1.15 : 0.55;
        double halfThick = 0.22;
        double halfHeight = isOriginWindow() ? 0.72 : 0.42;

        double hx = Math.max(0.28, halfWidth * rightX + halfThick * fwdX);
        double hz = Math.max(0.28, halfWidth * rightZ + halfThick * fwdZ);
        return new AABB(
                this.getX() - hx,
                this.getY() - halfHeight,
                this.getZ() - hz,
                this.getX() + hx,
                this.getY() + halfHeight,
                this.getZ() + hz
        );
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    public boolean isInvulnerable() {
        return true;
    }

    

    @Override
    public boolean canBeCollidedWith(Entity other) {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean isPickable() {
        return getDisplayMode() != DISPLAY_HIDDEN;
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand, net.minecraft.world.phys.Vec3 hit) {
        if (level().isClientSide() && isOriginWindow() && !player.isShiftKeyDown()) com.framebound.ClientBridge.get().home();
        if (!this.level().isClientSide() && player instanceof ServerPlayer sp) {
            if (sp.isShiftKeyDown()) {
                PaintingViewpointManager.cycleDisplayMode(sp, getSlotIndex());
            } else if (!isOriginWindow()) {
                UUID vpId = getViewpointUuid();
                if (vpId != null) {
                    ServerPlayNetworking.send(sp, new ModPayloads.StartViewpointCapturePayload(
                            vpId, this.captureYaw, this.captureEyeX, this.captureEyeY, this.captureEyeZ));
                }
            }
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public boolean hurtServer(net.minecraft.server.level.ServerLevel server, DamageSource source, float amount) {
        if (!this.level().isClientSide() && source.getEntity() instanceof ServerPlayer sp && sp.isShiftKeyDown()) {
            if (isOriginWindow()) {
                PaintingViewpointManager.resetOriginViewpoint(sp, getSlotIndex(), this.clusterIndex, this.islandIndex);
            } else {
                PaintingViewpointManager.removeCameraViewpoint(sp, getSlotIndex(), getViewpointUuid());
            }
        }
        return false;
    }

    @Override
    protected void readAdditionalSaveData(net.minecraft.world.level.storage.ValueInput tag) {
        // Transient managed entity; persisted inside FrameboundSavedData instead.
    }

    @Override
    protected void addAdditionalSaveData(net.minecraft.world.level.storage.ValueOutput tag) {
        // Transient managed entity; persisted inside FrameboundSavedData instead.
    }
}
