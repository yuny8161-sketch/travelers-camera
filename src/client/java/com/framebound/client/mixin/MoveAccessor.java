package com.framebound.client.mixin;
@org.spongepowered.asm.mixin.Mixin(net.minecraft.client.player.ClientInput.class)
interface MoveAccessor {
    @org.spongepowered.asm.mixin.gen.Accessor("moveVector") void framebound$move(net.minecraft.world.phys.Vec2 value);
}
