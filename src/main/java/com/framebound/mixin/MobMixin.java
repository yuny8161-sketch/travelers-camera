package com.framebound.mixin;

import com.framebound.FrameboundMod;
import com.framebound.world.CreatureSnapshotHelper;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Mob.class)
public abstract class MobMixin {
    @Inject(method = "isSunBurnTick", at = @At("HEAD"), cancellable = true)
    private void framebound$preventSunBurnInMemory(CallbackInfoReturnable<Boolean> cir) {
        Mob self = (Mob) (Object) this;
        if (self.level().dimension().equals(FrameboundMod.MEMORY_WORLD_KEY)
                && self.entityTags().contains(CreatureSnapshotHelper.SNAPSHOT_MOB_TAG)) {
            cir.setReturnValue(false);
        }
    }
}
