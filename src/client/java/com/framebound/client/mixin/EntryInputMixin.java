package com.framebound.client.mixin;

import com.framebound.client.PhotoEntryTransitionClient;

import net.minecraft.client.player.KeyboardInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardInput.class)
abstract class EntryInputMixin {
    @Inject(method="tick", at=@At("TAIL"))
    private void framebound$steadyLanding(CallbackInfo ci) {
        if (!PhotoEntryTransitionClient.lockMovement()) return;
        var input=(net.minecraft.client.player.ClientInput)(Object)this;
        input.keyPresses=net.minecraft.world.entity.player.Input.EMPTY;
        ((MoveAccessor)input).framebound$move(net.minecraft.world.phys.Vec2.ZERO);
    }
}
