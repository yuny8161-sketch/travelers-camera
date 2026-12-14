package com.framebound.mixin;

import com.framebound.FrameboundMod;
import com.framebound.world.FrameboundSavedData;
import com.framebound.world.GalleryClusterManager;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BlockItem.class)
public abstract class BlockItemMixin {
    @Inject(method = "place", at = @At("HEAD"), cancellable = true)
    private void framebound$cancelPlaceWhenLockedInMemoryWorld(
            BlockPlaceContext context,
            CallbackInfoReturnable<InteractionResult> cir
    ) {
        if (!(context.getLevel() instanceof ServerLevel serverLevel)
                || !serverLevel.dimension().equals(FrameboundMod.MEMORY_WORLD_KEY)) {
            return;
        }
        BlockPos placedPos = context.getClickedPos();
        FrameboundSavedData data = FrameboundSavedData.get(serverLevel.getServer());
        boolean locked = data.findClusterIslandAt(placedPos.getX(), placedPos.getZ())
                .flatMap(hit -> data.getMemorySlot(hit.island().canonicalSlotIndex))
                .or(() -> data.findSlotContaining(placedPos.getX(), placedPos.getZ()))
                .map(slot -> slot.locked)
                .orElse(false);
        if (locked) {
            if (context.getPlayer() instanceof ServerPlayer sp) {
                sp.displayClientMessage(
                        Component.translatable("message.framebound.memory_locked").withStyle(ChatFormatting.YELLOW),
                        true
                );
                sp.inventoryMenu.sendAllDataToRemote();
            }
            cir.setReturnValue(InteractionResult.FAIL);
        }
    }

    @Inject(method = "place", at = @At("RETURN"))
    private void framebound$trackPlacedBlockInMemoryWorld(
            BlockPlaceContext context,
            CallbackInfoReturnable<InteractionResult> cir
    ) {
        if (!cir.getReturnValue().consumesAction()) {
            return;
        }
        if (context.getLevel() instanceof ServerLevel serverLevel
                && serverLevel.dimension().equals(FrameboundMod.MEMORY_WORLD_KEY)) {
            BlockPos placedPos = context.getClickedPos();
            FrameboundSavedData data = FrameboundSavedData.get(serverLevel.getServer());
            var clusterHit = data.findClusterIslandAt(placedPos.getX(), placedPos.getZ());
            if (clusterHit.isPresent()) {
                GalleryClusterManager.mirrorBlockEditToCanonical(
                        serverLevel, data, clusterHit.get().island(), placedPos,
                        serverLevel.getBlockState(placedPos), true
                );
                return;
            }
            data.findSlotContaining(placedPos.getX(), placedPos.getZ()).ifPresent(slot -> {
                slot.playerPlacedBlocks.add(placedPos.asLong());
                data.setDirty();
            });
        }
    }
}
