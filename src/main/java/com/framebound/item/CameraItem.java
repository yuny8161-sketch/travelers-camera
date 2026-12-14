package com.framebound.item;

import com.framebound.CameraSettings;
import com.framebound.ClientBridge;
import com.framebound.FrameboundMod;
import com.framebound.ModDataComponents;
import com.framebound.PhotoKind;
import com.framebound.world.PaintingViewpointManager;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

public class CameraItem extends Item {
    public CameraItem(Properties properties) {
        super(properties);
    }

    public static PhotoKind getMode(ItemStack stack) {
        return stack.getOrDefault(ModDataComponents.CAMERA_MODE, PhotoKind.MEMORY);
    }

    public static CameraSettings getSettings(ItemStack stack) {
        return stack.getOrDefault(ModDataComponents.CAMERA_SETTINGS, CameraSettings.DEFAULT).sanitized();
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.isShiftKeyDown()) {
            if (!level.isClientSide) {
                if (level.dimension().equals(FrameboundMod.MEMORY_WORLD_KEY) && player instanceof ServerPlayer sp) {
                    PaintingViewpointManager.cycleVisibilityForPlayer(sp);
                } else {
                    PhotoKind next = getMode(stack).toggle();
                    stack.set(ModDataComponents.CAMERA_MODE, next);
                    level.playSound(null, player.getX(), player.getY(), player.getZ(),
                            SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS, 0.7f,
                            next.isMemorySlice() ? 1.0f : 1.35f);
                    player.displayClientMessage(
                            Component.translatable("message.framebound.camera_mode_switched",
                                    Component.translatable(next.translationKey()))
                                    .withStyle(next.chatColor()),
                            true
                    );
                }
            }
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }

        if (level.dimension().equals(FrameboundMod.MEMORY_WORLD_KEY)) {
            if (!level.isClientSide) {
                level.playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS, 0.5f, 0.6f);
                player.displayClientMessage(
                        Component.translatable("message.framebound.cannot_capture_in_memory").withStyle(ChatFormatting.YELLOW),
                        true
                );
            }
            return InteractionResultHolder.fail(stack);
        }

        if (level.isClientSide) {
            ClientBridge.get().onCameraRightClick(hand);
        }
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        PhotoKind mode = getMode(stack);
        CameraSettings settings = getSettings(stack);
        tooltip.add(Component.translatable("tooltip.framebound.camera.mode",
                Component.translatable(mode.translationKey()))
                .withStyle(mode.chatColor()));
        var rangeTooltip = settings.circular()
                ? Component.translatable("tooltip.framebound.camera.range_circle", settings.forwardRange())
                : Component.translatable("tooltip.framebound.camera.range",
                        settings.forwardRange(), settings.coreRadius(), settings.horizontalAngle());
        tooltip.add(rangeTooltip.withStyle(ChatFormatting.AQUA));
        tooltip.add(Component.translatable("tooltip.framebound.camera.style",
                Component.translatable(settings.edgeStyle().translationKey()),
                Component.translatable(settings.filter().translationKey()))
                .withStyle(ChatFormatting.DARK_AQUA));
        tooltip.add(Component.translatable("tooltip.framebound.camera.use").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.framebound.camera.settings").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.framebound.camera.zoom").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.framebound.camera.toggle").withStyle(ChatFormatting.DARK_GRAY));
    }
}
