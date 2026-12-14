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
        if (this.level != null && !this.level.isClientSide) {
            BlockState state = getBlockState();
            this.level.sendBlockUpdated(this.worldPosition, state, state, Block.UPDATE_ALL);
        }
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
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (!albumStack.isEmpty()) {
            tag.put("albumItem", albumStack.save(registries));
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains("albumItem")) {
            this.albumStack = ItemStack.parseOptional(registries, tag.getCompound("albumItem"));
        } else {
            this.albumStack = ItemStack.EMPTY;
        }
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
