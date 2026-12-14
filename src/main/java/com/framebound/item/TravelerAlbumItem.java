package com.framebound.item;

import com.framebound.ClientBridge;
import com.framebound.ModDataComponents;
import com.framebound.PhotoMetadata;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;

public class TravelerAlbumItem extends Item {
    public TravelerAlbumItem(Properties properties) {
        super(properties);
    }

    public static List<PhotoMetadata> getPhotos(ItemStack stack) {
        return stack.getOrDefault(ModDataComponents.ALBUM_PHOTOS, List.of());
    }

    public static void addPhoto(ItemStack stack, PhotoMetadata photo) {
        List<PhotoMetadata> updated = new ArrayList<>(getPhotos(stack));
        updated.add(photo);
        stack.set(ModDataComponents.ALBUM_PHOTOS, List.copyOf(updated));
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide()) {
            ClientBridge.get().openAlbum(hand);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, net.minecraft.world.item.component.TooltipDisplay display, java.util.function.Consumer<Component> tooltip, TooltipFlag flag) {
        List<PhotoMetadata> photos = getPhotos(stack);
        long favCount = photos.stream().filter(PhotoMetadata::favorite).count();
        if (favCount > 0) {
            tooltip.accept(Component.translatable("tooltip.framebound.album.count_with_fav", photos.size(), favCount)
                    .withStyle(ChatFormatting.AQUA));
        } else {
            tooltip.accept(Component.translatable("tooltip.framebound.album.count", photos.size())
                    .withStyle(ChatFormatting.AQUA));
        }
        tooltip.accept(Component.translatable("tooltip.framebound.album.use").withStyle(ChatFormatting.GRAY));
    }
}
