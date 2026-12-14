package com.framebound.client.mixin;

import com.framebound.client.PhotoEntryTransitionClient;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.KeyboardInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardInput.class)
abstract class EntryInputMixin {
    @Inject(method="tick", at=@At("TAIL"))
    private void framebound$steadyLanding(boolean slow, float scale, CallbackInfo ci) {
        if (!PhotoEntryTransitionClient.lockMovement()) return;
        Input input=(Input)(Object)this;
        input.leftImpulse=input.forwardImpulse=0;
        input.up=input.down=input.left=input.right=input.jumping=false;
    }
}
