package com.framebound.item;

import com.framebound.ClientBridge;
import com.framebound.ModDataComponents;
import com.framebound.PhotoMetadata;
import com.framebound.world.PaintingCreatureManager;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.List;

public class PhotoItem extends Item {
    public PhotoItem(Properties properties) {
        super(properties);
    }

    @Override
    public Component getName(ItemStack stack) {
        PhotoMetadata data = stack.get(ModDataComponents.PHOTO_DATA);
        if (data != null && !data.title().isBlank()) {
            return Component.literal(data.title());
        }
        return super.getName(stack);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        if (player == null || !player.isShiftKeyDown()) {
            return InteractionResult.PASS;
        }
        ItemStack stack = context.getItemInHand();
        PhotoMetadata data = stack.get(ModDataComponents.PHOTO_DATA);
        if (data == null || !data.hasReleasableMob()) {
            return InteractionResult.PASS;
        }
        if (!context.getLevel().isClientSide() && player instanceof ServerPlayer sp) {
            if (!sp.getCooldowns().isOnCooldown(stack)) {
                BlockPos placePos = context.getClickedPos().relative(context.getClickedFace());
                float yaw = Mth.wrapDegrees(sp.getYRot() + 180.0f);
                if (PaintingCreatureManager.releasePortraitCreature(sp, data, Vec3.atBottomCenterOf(placePos), yaw)) {
                    sp.getCooldowns().addCooldown(stack, 20);
                }
            }
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        PhotoMetadata photo = stack.get(ModDataComponents.PHOTO_DATA);
        if (photo != null) {
            player.startUsingItem(hand);
            if (level.isClientSide()) ClientBridge.get().raise(hand, photo);
            return InteractionResult.CONSUME;
        }
        if (level.isClientSide()) ClientBridge.get().openSinglePhoto(hand);
        return InteractionResult.SUCCESS;
    }

    @Override
    public int getUseDuration(ItemStack stack, net.minecraft.world.entity.LivingEntity entity) { return 72000; }

    @Override
    public net.minecraft.world.item.ItemUseAnimation getUseAnimation(ItemStack stack) {
        return net.minecraft.world.item.ItemUseAnimation.NONE;
    }

    @Override
    public boolean releaseUsing(ItemStack stack, Level level, net.minecraft.world.entity.LivingEntity entity, int remaining) {
        if (level.isClientSide() && entity instanceof Player) ClientBridge.get().lower();
        return false;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, net.minecraft.world.item.component.TooltipDisplay display, java.util.function.Consumer<Component> tooltip, TooltipFlag flag) {
        PhotoMetadata data = stack.get(ModDataComponents.PHOTO_DATA);
        if (data == null) {
            tooltip.accept(Component.translatable("tooltip.framebound.photo.empty").withStyle(ChatFormatting.GRAY));
            return;
        }
        tooltip.accept(Component.translatable(data.kind().translationKey())
                .withStyle(data.kind().chatColor()));
        if (data.hasReleasableMob() || data.capturedMobCount() > 0) {
            String name = (data.primaryMobName() != null && !data.primaryMobName().isBlank())
                    ? data.primaryMobName() : data.primaryMobType();
            String rareMark = data.rareSubject() ? " ★" : "";
            tooltip.accept(Component.translatable("tooltip.framebound.photo.creature", name + rareMark, data.capturedMobCount())
                    .withStyle(data.rareSubject() ? ChatFormatting.GOLD : ChatFormatting.GREEN));
        }
        if (data.favorite()) {
            tooltip.accept(Component.translatable("tooltip.framebound.photo.favorited").withStyle(ChatFormatting.GOLD));
        }
        if (!data.note().isBlank()) {
            tooltip.accept(Component.literal(data.note()).withStyle(ChatFormatting.ITALIC, ChatFormatting.GRAY));
        }
        tooltip.accept(Component.literal(String.format("XYZ: %d, %d, %d",
                (int) Math.floor(data.x()), (int) Math.floor(data.y()), (int) Math.floor(data.z())))
                .withStyle(ChatFormatting.DARK_GRAY));
        tooltip.accept(Component.translatable("tooltip.framebound.photo.use").withStyle(ChatFormatting.GRAY));
        if (data.hasReleasableMob()) {
            tooltip.accept(Component.translatable("tooltip.framebound.photo.release_hint").withStyle(ChatFormatting.AQUA));
        }
    }
}
