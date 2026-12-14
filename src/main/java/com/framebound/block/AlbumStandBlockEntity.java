package com.framebound.block;

import com.framebound.ModBlockEntities;
import com.framebound.ModItems;
import com.framebound.PhotoMetadata;
import com.framebound.item.TravelerAlbumItem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/**
 * Holds a Traveler's Album displayed open on a desk stand for shared multiplayer viewing and travel.
 */
public class AlbumStandBlockEntity extends BlockEntity {
    private ItemStack albumStack = ItemStack.EMPTY;

    public AlbumStandBlockEntity(BlockPos pos, BlockState blockState) {
        super(ModBlockEntities.ALBUM_STAND, pos, blockState);
    }

    public boolean hasAlbum() {
        return !albumStack.isEmpty() && albumStack.is(ModItems.TRAVELER_ALBUM);
    }

    public ItemStack getAlbumStack() {
        return albumStack;
    }

    public void setAlbumStack(ItemStack stack) {
        this.albumStack = stack == null || stack.isEmpty() ? ItemStack.EMPTY : stack.copyWithCount(1);
        setChanged();
        if (this.level != null && !this.level.isClientSide()) {
            BlockState state = getBlockState();
            this.level.sendBlockUpdated(this.worldPosition, state, state, Block.UPDATE_ALL);
        }
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (level instanceof net.minecraft.server.level.ServerLevel server && hasAlbum()) {
            ItemStack dropped = albumStack;
            albumStack = ItemStack.EMPTY;
            net.minecraft.world.Containers.dropItemStack(server, pos.getX() + .5, pos.getY() + .6, pos.getZ() + .5, dropped);
        }
        super.preRemoveSideEffects(pos, state);
    }

    public ItemStack takeAlbumStack() {
        ItemStack removed = this.albumStack;
        setAlbumStack(ItemStack.EMPTY);
        return removed;
    }

    public List<PhotoMetadata> getPhotos() {
        if (!hasAlbum()) {
            return List.of();
        }
        return TravelerAlbumItem.getPhotos(albumStack);
    }

    public PhotoMetadata getCoverPhoto() {
        List<PhotoMetadata> photos = getPhotos();
        if (photos.isEmpty()) {
            return null;
        }
        for (PhotoMetadata photo : photos) {
            if (photo.favorite()) {
                return photo;
            }
        }
        return photos.get(0);
    }

    @Override
    protected void saveAdditional(net.minecraft.world.level.storage.ValueOutput tag) {
        super.saveAdditional(tag);
        if (!albumStack.isEmpty()) {
            tag.store("albumItem", ItemStack.CODEC, albumStack);
        }
    }

    @Override
    protected void loadAdditional(net.minecraft.world.level.storage.ValueInput tag) {
        super.loadAdditional(tag);
        this.albumStack = tag.read("albumItem",ItemStack.CODEC).orElse(ItemStack.EMPTY);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
