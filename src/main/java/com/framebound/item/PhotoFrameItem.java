package com.framebound.item;

import com.framebound.ModDataComponents;
import com.framebound.FrameStyle;
import com.framebound.FramePlacement;
import com.framebound.PhotoFrameSize;
import com.framebound.entity.PhotoFrameEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.GameEvent;

import java.util.List;

/**
 * A missing size selects automatic wall fitting.
 */
public class PhotoFrameItem extends Item {
    public PhotoFrameItem(Properties properties) {
        super(properties);
    }

    public static PhotoFrameSize getSize(ItemStack stack) {
        return stack.getOrDefault(ModDataComponents.FRAME_SIZE, PhotoFrameSize.WIDE);
    }

    private static Component sizeLabel(ItemStack stack) {
        PhotoFrameSize size = stack.get(ModDataComponents.FRAME_SIZE);
        return Component.translatable(size == null ? "framebound.frame_size.auto" : size.translationKey());
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.isShiftKeyDown()) {
            if (!level.isClientSide) {
                PhotoFrameSize current = stack.get(ModDataComponents.FRAME_SIZE);
                if (current == PhotoFrameSize.EPIC_SCROLL) stack.remove(ModDataComponents.FRAME_SIZE);
                else stack.set(ModDataComponents.FRAME_SIZE, current == null ? PhotoFrameSize.SMALL : current.next());
                level.playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS, 0.7f, 1.15f);
                player.displayClientMessage(
                        Component.translatable("message.framebound.frame_size_changed",
                                sizeLabel(stack)).withStyle(ChatFormatting.AQUA),
                        true
                );
            }
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }
        return InteractionResultHolder.pass(stack);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Direction face = context.getClickedFace();
        if (!face.getAxis().isHorizontal()) {
            return InteractionResult.FAIL;
        }
        Player player = context.getPlayer();
        ItemStack stack = context.getItemInHand();
        BlockPos attachPos = context.getClickedPos().relative(face);
        Level level = context.getLevel();

        if (player != null && !player.mayUseItemAt(attachPos, face, stack)) {
            return InteractionResult.FAIL;
        }

        if (level.isClientSide) return InteractionResult.SUCCESS;
        PhotoFrameSize preferred = stack.get(ModDataComponents.FRAME_SIZE);
        PhotoFrameEntity frameEntity = new PhotoFrameEntity(level, attachPos, face, PhotoFrameSize.SMALL);
        frameEntity.setFrameStyle(stack.getOrDefault(ModDataComponents.FRAME_STYLE, FrameStyle.WOOD));
        FramePlacement match = FramePlacement.find(preferred, candidate -> {
            BlockPos anchor = candidate.anchor(attachPos, face);
            return (player == null || player.mayUseItemAt(anchor, face, stack))
                    && frameEntity.testPlacement(anchor, candidate.size());
        });
        if (match == null) {
            if (player != null) {
                player.displayClientMessage(
                        Component.translatable("message.framebound.frame_no_space").withStyle(ChatFormatting.YELLOW),
                        true
                );
            }
            return InteractionResult.CONSUME;
        }

        frameEntity.applyPlacement(match.anchor(attachPos, face), match.size());
        if (level.addFreshEntity(frameEntity)) {
            frameEntity.playPlacementSound();
            level.gameEvent(player, GameEvent.ENTITY_PLACE, frameEntity.position());
            if (player == null || !player.getAbilities().instabuild) {
                stack.shrink(1);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.framebound.photo_frame.size",
                sizeLabel(stack)).withStyle(ChatFormatting.AQUA));
        tooltip.add(Component.translatable("tooltip.framebound.photo_frame.style",
                Component.translatable(stack.getOrDefault(ModDataComponents.FRAME_STYLE, FrameStyle.WOOD).key()))
                .withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.translatable("tooltip.framebound.photo_frame.use1").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.framebound.photo_frame.use2").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.framebound.photo_frame.use3").withStyle(ChatFormatting.DARK_GRAY));
    }
}
