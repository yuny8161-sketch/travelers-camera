package com.framebound.entity;

import com.framebound.ModDataComponents;
import com.framebound.ModEntities;
import com.framebound.ModItems;
import com.framebound.FrameStyle;
import com.framebound.PhotoFrameSize;
import com.framebound.FramePlacement;
import com.framebound.PhotoMetadata;
import com.framebound.world.GalleryClusterManager;
import com.framebound.world.PhotoTravelService;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DiodeBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.UUID;

/**
 * Wall-mounted gallery photo frame that renders a captured PhotoMetadata's image
 * and lets players right-click to jump straight inside the scenery.
 */
public class PhotoFrameEntity extends HangingEntity {
    private static final EntityDataAccessor<ItemStack> DATA_PHOTO_STACK =
            SynchedEntityData.defineId(PhotoFrameEntity.class, EntityDataSerializers.ITEM_STACK);
    private static final EntityDataAccessor<Integer> DATA_SIZE =
            SynchedEntityData.defineId(PhotoFrameEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_PORTAL_VIEW =
            SynchedEntityData.defineId(PhotoFrameEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_TRACK_PLAYERS =
            SynchedEntityData.defineId(PhotoFrameEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_BRIDGE_PORTAL =
            SynchedEntityData.defineId(PhotoFrameEntity.class, EntityDataSerializers.BOOLEAN);

    private static final EntityDataAccessor<Integer> DATA_STYLE =
            SynchedEntityData.defineId(PhotoFrameEntity.class, EntityDataSerializers.INT);

    public FrameStyle getFrameStyle() {
        return FrameStyle.fromIndex(entityData.get(DATA_STYLE));
    }

    public void setFrameStyle(FrameStyle style) {
        entityData.set(DATA_STYLE, style.ordinal());
    }

    private BlockPos placementOrigin;
    private static final EntityDataAccessor<java.util.Optional<BlockPos>> DATA_ANCHOR =
            SynchedEntityData.defineId(PhotoFrameEntity.class, EntityDataSerializers.OPTIONAL_BLOCK_POS);

    private UUID targetWallFrameId;
    private ResourceLocation targetWallDim;
    private boolean bridgeIsRight;
    private int hostMemorySlot = -1;

    public PhotoFrameEntity(EntityType<? extends PhotoFrameEntity> entityType, Level level) {
        super(entityType, level);
    }

    public PhotoFrameEntity(Level level, BlockPos pos, Direction direction, PhotoFrameSize size) {
        super(ModEntities.PHOTO_FRAME, level, pos);
        placementOrigin = pos.immutable();
        this.entityData.set(DATA_SIZE, (size != null ? size : PhotoFrameSize.WIDE).ordinal());
        this.setDirection(direction);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_PHOTO_STACK, ItemStack.EMPTY);
        builder.define(DATA_SIZE, PhotoFrameSize.WIDE.ordinal());
        builder.define(DATA_PORTAL_VIEW, false);
        builder.define(DATA_TRACK_PLAYERS, false);
        builder.define(DATA_BRIDGE_PORTAL, false);
        builder.define(DATA_STYLE, FrameStyle.WOOD.ordinal());
        builder.define(DATA_ANCHOR, java.util.Optional.empty());
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (DATA_SIZE.equals(key) || DATA_ANCHOR.equals(key)) {
            this.recalculateBoundingBox();
        }
    }

    public PhotoFrameSize getFrameSize() {
        return PhotoFrameSize.byOrdinal(this.entityData.get(DATA_SIZE));
    }

    public void setFrameSize(PhotoFrameSize size) {
        PhotoFrameSize safe = size != null ? size : PhotoFrameSize.WIDE;
        this.entityData.set(DATA_SIZE, safe.ordinal());
        this.recalculateBoundingBox();
    }

    public boolean testPlacement(BlockPos anchor, PhotoFrameSize size) {
        return fits(anchor, size, frameBox(anchor, direction, size));
    }

    public void applyPlacement(BlockPos anchor, PhotoFrameSize size) {
        this.pos = anchor.immutable();
        entityData.set(DATA_ANCHOR, java.util.Optional.of(this.pos));
        setFrameSize(size);
    }

    public ItemStack getPhotoStack() {
        return this.entityData.get(DATA_PHOTO_STACK);
    }

    public void setPhotoStack(ItemStack stack) {
        this.entityData.set(DATA_PHOTO_STACK, stack == null || stack.isEmpty() ? ItemStack.EMPTY : stack.copyWithCount(1));
    }

    public boolean isPortalView() {
        return this.entityData.get(DATA_PORTAL_VIEW);
    }

    public void setPortalView(boolean portalView) {
        this.entityData.set(DATA_PORTAL_VIEW, portalView);
    }

    public boolean isTrackPlayers() {
        return this.entityData.get(DATA_TRACK_PLAYERS);
    }

    public void setTrackPlayers(boolean trackPlayers) {
        this.entityData.set(DATA_TRACK_PLAYERS, trackPlayers);
    }

    /**
     * Cycles frame display mode: 0 = Flat painting, 1 = 3D window, 2 = 3D tracking camera.
     */
    public int cyclePortalMode() {
        if (!isPortalView()) {
            setPortalView(true);
            setTrackPlayers(false);
            return 1;
        }
        if (!isTrackPlayers()) {
            setTrackPlayers(true);
            return 2;
        }
        setPortalView(false);
        setTrackPlayers(false);
        return 0;
    }

    public boolean isBridgePortal() {
        return this.entityData.get(DATA_BRIDGE_PORTAL);
    }

    public UUID getTargetWallFrameId() {
        return targetWallFrameId;
    }

    public ResourceLocation getTargetWallDim() {
        return targetWallDim;
    }

    public boolean isBridgeRight() {
        return bridgeIsRight;
    }

    public int getHostMemorySlot() {
        return hostMemorySlot;
    }

    public void configureAsBridgePortal(
            int hostSlot,
            boolean isRight,
            ResourceLocation wallDim,
            UUID neighborWallFrameId,
            PhotoMetadata neighborPhoto
    ) {
        this.entityData.set(DATA_BRIDGE_PORTAL, true);
        setPortalView(true);
        ItemStack stack = new ItemStack(ModItems.PHOTO);
        stack.set(ModDataComponents.PHOTO_DATA, neighborPhoto);
        setPhotoStack(stack);
        this.hostMemorySlot = hostSlot;
        this.bridgeIsRight = isRight;
        this.targetWallDim = wallDim;
        this.targetWallFrameId = neighborWallFrameId;
        if (neighborPhoto != null && neighborPhoto.title() != null && !neighborPhoto.title().isBlank()) {
            this.setCustomName(Component.literal("✦ " + neighborPhoto.title()));
            this.setCustomNameVisible(true);
        }
    }

    @Override
    public boolean isInvulnerableTo(DamageSource source) {
        if (isBridgePortal()) {
            return true;
        }
        return super.isInvulnerableTo(source);
    }

    @Override
    public void tick() {
        if (!this.level().isClientSide && isBridgePortal()) {
            this.discard();
            return;
        }
        if (this.level().isClientSide && !isBridgePortal() && getPhotoMetadata() != null
                && this.random.nextInt(26) == 0) {
            Player nearest = this.level().getNearestPlayer(this, 7.0);
            if (nearest != null) {
                PhotoFrameSize size = getFrameSize();
                double halfW = size.widthBlocks() * 0.52;
                double halfH = size.heightBlocks() * 0.52;
                double side = (this.random.nextDouble() - 0.5) * 2.0 * halfW;
                double vert = (this.random.nextDouble() - 0.5) * 2.0 * halfH;
                Direction ccw = this.direction.getCounterClockWise();
                Vec3 center = this.getBoundingBox().getCenter();
                double px = center.x + ccw.getStepX() * side + this.direction.getStepX() * 0.08;
                double py = center.y + vert;
                double pz = center.z + ccw.getStepZ() * side + this.direction.getStepZ() * 0.08;
                this.level().addParticle(ParticleTypes.END_ROD, px, py, pz,
                        (this.random.nextDouble() - 0.5) * 0.004,
                        0.005 + this.random.nextDouble() * 0.004,
                        (this.random.nextDouble() - 0.5) * 0.004);
            }
        }
        super.tick();
    }

    public PhotoMetadata getPhotoMetadata() {
        ItemStack stack = getPhotoStack();
        if (stack.isEmpty()) {
            return null;
        }
        return stack.get(ModDataComponents.PHOTO_DATA);
    }

    @Override
    protected AABB calculateBoundingBox(BlockPos pos, Direction direction) {
        return frameBox(entityData.get(DATA_ANCHOR).orElse(pos), direction, getFrameSize());
    }

    private static AABB frameBox(BlockPos pos, Direction direction, PhotoFrameSize size) {
        int w = size.widthBlocks();
        int h = size.heightBlocks();
        Vec3 center = Vec3.atCenterOf(pos).relative(direction, -0.46875);
        Direction ccw = direction.getCounterClockWise();
        double offsetW = (w % 2 == 0) ? 0.5 : 0.0;
        double offsetH = (h % 2 == 0) ? 0.5 : 0.0;
        Vec3 boxCenter = center.relative(ccw, offsetW).relative(Direction.UP, offsetH);

        double sizeX = direction.getAxis() == Direction.Axis.X ? 0.0625 : w;
        double sizeZ = direction.getAxis() == Direction.Axis.Z ? 0.0625 : w;
        return AABB.ofSize(boxCenter, sizeX, h, sizeZ);
    }

    @Override
    public boolean survives() {
        return fits(this.pos, getFrameSize(), getBoundingBox());
    }

    private boolean fits(BlockPos anchor, PhotoFrameSize size, AABB box) {
        if (!level().noCollision(this, box)) return false;
        int w = size.widthBlocks();
        int h = size.heightBlocks();
        int startW = -(w - 1) / 2;
        int startH = -(h - 1) / 2;

        Direction ccw = this.direction.getCounterClockWise();
        BlockPos wallOrigin = anchor.relative(this.direction.getOpposite());
        BlockPos.MutableBlockPos checkPos = new BlockPos.MutableBlockPos();

        for (int dw = 0; dw < w; dw++) {
            for (int dh = 0; dh < h; dh++) {
                checkPos.set(wallOrigin)
                        .move(ccw, startW + dw)
                        .move(Direction.UP, startH + dh);
                BlockPos front = checkPos.relative(direction);
                BlockState occupant = level().getBlockState(front);
                // Buttons, levers and signs have a selection outline even without collision.
                if (!occupant.isAir() && !occupant.getShape(level(), front).isEmpty()) return false;
                BlockState state = this.level().getBlockState(checkPos);
                if (!state.isSolid() && !DiodeBlock.isDiode(state)) {
                    return false;
                }
            }
        }

        List<Entity> overlapping = this.level().getEntities(this, box,
                e -> e instanceof HangingEntity && e != this);
        return overlapping.isEmpty();
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (isBridgePortal()) {
            if (!this.level().isClientSide) {
                this.discard();
            }
            return InteractionResult.sidedSuccess(this.level().isClientSide);
        }
        ItemStack currentPhoto = getPhotoStack();
        ItemStack held = player.getItemInHand(hand);
        if (!currentPhoto.isEmpty()) {
            if (player.isShiftKeyDown()) {
                if (held.is(ModItems.CAMERA)) {
                    if (!this.level().isClientSide) {
                        int mode = cyclePortalMode();
                        this.playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 0.7f,
                                mode == 0 ? 0.9f : (mode == 1 ? 1.25f : 1.45f));
                        String msgKey = switch (mode) {
                            case 1 -> "message.framebound.frame_portal_on";
                            case 2 -> "message.framebound.frame_portal_track_on";
                            default -> "message.framebound.frame_portal_off";
                        };
                        ChatFormatting color = switch (mode) {
                            case 1 -> ChatFormatting.AQUA;
                            case 2 -> ChatFormatting.GREEN;
                            default -> ChatFormatting.GRAY;
                        };
                        player.displayClientMessage(Component.translatable(msgKey).withStyle(color), true);
                    }
                    return InteractionResult.sidedSuccess(this.level().isClientSide);
                }
                if (!this.level().isClientSide) {
                    PhotoMetadata oldPhoto = getPhotoMetadata();
                    ItemStack extracted = currentPhoto.copyWithCount(1);
                    setPhotoStack(ItemStack.EMPTY);
                    setPortalView(false);
                    setTrackPlayers(false);
                    if (!player.getInventory().add(extracted)) {
                        player.drop(extracted, false);
                    }
                    this.playSound(SoundEvents.ITEM_FRAME_REMOVE_ITEM, 0.8f, 1.0f);
                    GalleryClusterManager.onWallFrameChanged(this.level().getServer(), this, oldPhoto);
                }
                return InteractionResult.sidedSuccess(this.level().isClientSide);
            }

            if (level().isClientSide) com.framebound.ClientBridge.get().wall(this);
            return InteractionResult.sidedSuccess(this.level().isClientSide);
        }

        if (held.is(ModItems.PHOTO) && held.get(ModDataComponents.PHOTO_DATA) != null) {
            if (!this.level().isClientSide) {
                setPhotoStack(held.copyWithCount(1));
                setPortalView(false);
                setTrackPlayers(false);
                if (!player.getAbilities().instabuild) {
                    held.shrink(1);
                }
                this.playSound(SoundEvents.ITEM_FRAME_ADD_ITEM, 0.9f, 1.0f);
                player.displayClientMessage(
                        Component.translatable("message.framebound.frame_photo_placed").withStyle(ChatFormatting.GOLD),
                        true
                );
                GalleryClusterManager.onWallFrameChanged(this.level().getServer(), this, null);
            }
            return InteractionResult.sidedSuccess(this.level().isClientSide);
        }

        if (player.isShiftKeyDown()) {
            if (!this.level().isClientSide) {
                BlockPos origin = placementOrigin == null ? this.pos : placementOrigin;
                FramePlacement chosen = FramePlacement.nextFit(getFrameSize(), p ->
                        testPlacement(p.anchor(origin, direction), p.size()));
                if (chosen == null) {
                    player.displayClientMessage(
                            Component.translatable("message.framebound.frame_only_fit").withStyle(ChatFormatting.YELLOW),
                            true
                    );
                } else {
                    applyPlacement(chosen.anchor(origin, direction), chosen.size());
                    this.playSound(SoundEvents.ITEM_FRAME_ROTATE_ITEM, 0.8f, 1.05f);
                    player.displayClientMessage(
                            Component.translatable("message.framebound.frame_size_changed",
                                    Component.translatable(chosen.size().translationKey())).withStyle(ChatFormatting.AQUA),
                            true
                    );
                }
            }
            return InteractionResult.sidedSuccess(this.level().isClientSide);
        }

        if (hand == InteractionHand.MAIN_HAND && !this.level().isClientSide) {
            player.displayClientMessage(
                    Component.translatable("message.framebound.frame_empty_hint").withStyle(ChatFormatting.GRAY),
                    true
            );
        }
        return InteractionResult.PASS;
    }

    @Override
    public void dropItem(Entity brokenEntity) {
        PhotoMetadata oldPhoto = getPhotoMetadata();
        ItemStack photo = getPhotoStack();
        if (!this.level().isClientSide && !isBridgePortal()) {
            setPhotoStack(ItemStack.EMPTY);
            setPortalView(false);
            setTrackPlayers(false);
            GalleryClusterManager.onWallFrameRemoved(this.level().getServer(), this, oldPhoto);
        }
        if (!this.level().getGameRules().getBoolean(GameRules.RULE_DOENTITYDROPS)) {
            return;
        }
        this.playSound(SoundEvents.ITEM_FRAME_BREAK, 1.0f, 1.0f);

        if (!photo.isEmpty()) {
            this.spawnAtLocation(photo.copyWithCount(1));
        }

        if (brokenEntity instanceof Player player && player.getAbilities().instabuild) {
            return;
        }
        ItemStack frameDrop = new ItemStack(ModItems.PHOTO_FRAME);
        frameDrop.set(ModDataComponents.FRAME_SIZE, getFrameSize());
        if (getFrameStyle() != FrameStyle.WOOD) frameDrop.set(ModDataComponents.FRAME_STYLE, getFrameStyle());
        this.spawnAtLocation(frameDrop);
    }

    @Override
    public void playPlacementSound() {
        this.playSound(SoundEvents.ITEM_FRAME_PLACE, 1.0f, 1.0f);
    }

    @Override
    public ItemStack getPickResult() {
        ItemStack photo = getPhotoStack();
        if (!photo.isEmpty()) {
            return photo.copyWithCount(1);
        }
        ItemStack frameDrop = new ItemStack(ModItems.PHOTO_FRAME);
        frameDrop.set(ModDataComponents.FRAME_SIZE, getFrameSize());
        if (getFrameStyle() != FrameStyle.WOOD) frameDrop.set(ModDataComponents.FRAME_STYLE, getFrameStyle());
        return frameDrop;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        tag.putLong("placementOrigin", (placementOrigin == null ? this.pos : placementOrigin).asLong());
        tag.putByte("facing", (byte) this.direction.get2DDataValue());
        tag.putString("frameStyle", getFrameStyle().id());
        tag.putString("frameSize", getFrameSize().getSerializedName());
        tag.putBoolean("portalView", isPortalView());
        tag.putBoolean("trackPlayers", isTrackPlayers());
        tag.putBoolean("bridgePortal", isBridgePortal());
        tag.putBoolean("bridgeIsRight", this.bridgeIsRight);
        tag.putInt("hostMemorySlot", this.hostMemorySlot);
        if (this.targetWallFrameId != null) {
            tag.putUUID("targetWallFrameId", this.targetWallFrameId);
        }
        if (this.targetWallDim != null) {
            tag.putString("targetWallDim", this.targetWallDim.toString());
        }
        ItemStack photo = getPhotoStack();
        if (!photo.isEmpty()) {
            tag.put("photoItem", photo.save(this.registryAccess()));
        }
        super.addAdditionalSaveData(tag);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        if (tag.contains("facing")) {
            this.direction = Direction.from2DDataValue(tag.getByte("facing"));
        }
        setFrameStyle(FrameStyle.byId(tag.getString("frameStyle")));
        if (tag.contains("frameSize")) {
            setFrameSize(PhotoFrameSize.byName(tag.getString("frameSize")));
        }
        setPortalView(tag.contains("portalView") && tag.getBoolean("portalView"));
        setTrackPlayers(tag.contains("trackPlayers") && tag.getBoolean("trackPlayers"));
        this.entityData.set(DATA_BRIDGE_PORTAL, tag.contains("bridgePortal") && tag.getBoolean("bridgePortal"));
        this.bridgeIsRight = tag.contains("bridgeIsRight") && tag.getBoolean("bridgeIsRight");
        this.hostMemorySlot = tag.contains("hostMemorySlot") ? tag.getInt("hostMemorySlot") : -1;
        this.targetWallFrameId = tag.hasUUID("targetWallFrameId") ? tag.getUUID("targetWallFrameId") : null;
        this.targetWallDim = tag.contains("targetWallDim")
                ? ResourceLocation.tryParse(tag.getString("targetWallDim")) : null;
        if (tag.contains("photoItem")) {
            setPhotoStack(ItemStack.parseOptional(this.registryAccess(), tag.getCompound("photoItem")));
        } else {
            setPhotoStack(ItemStack.EMPTY);
        }
        super.readAdditionalSaveData(tag);
        placementOrigin = tag.contains("placementOrigin") ? BlockPos.of(tag.getLong("placementOrigin")) : this.pos;
        entityData.set(DATA_ANCHOR, java.util.Optional.of(this.pos));
        this.setDirection(this.direction);
    }

    @Override
    public Packet<ClientGamePacketListener> getAddEntityPacket(ServerEntity entity) {
        return new ClientboundAddEntityPacket(this, this.direction.get3DDataValue(), this.getPos());
    }

    @Override
    public void recreateFromPacket(ClientboundAddEntityPacket packet) {
        super.recreateFromPacket(packet);
        this.setDirection(Direction.from3DDataValue(packet.getData()));
    }
}
