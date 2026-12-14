package com.framebound.client.mixin;

import com.framebound.client.MemoryAtmosphereClient;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(net.minecraft.client.renderer.SkyRenderer.class)
abstract class ClientLevelMixin {
    @Inject(method="extractRenderState",at=@At("TAIL"))
    private void framebound$sky(net.minecraft.client.multiplayer.ClientLevel level,float partial,net.minecraft.client.Camera camera,SkyRenderState state,CallbackInfo ci){
        if (!MemoryAtmosphereClient.shouldFreezeAtmosphere(level)) return;
        var color=MemoryAtmosphereClient.getSkyColorOverride(level,camera.position());
        if(color!=null) state.skyColor=new org.joml.Vector3f((float)color.x,(float)color.y,(float)color.z);
        if(MemoryAtmosphereClient.isActiveEndAtmosphere() || MemoryAtmosphereClient.isActiveNetherAtmosphere()) state.starBrightness=0;
    }
}
