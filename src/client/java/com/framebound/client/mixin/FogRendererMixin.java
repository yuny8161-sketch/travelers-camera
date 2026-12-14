package com.framebound.client.mixin;

import com.framebound.client.MemoryAtmosphereClient;
import net.minecraft.client.renderer.fog.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(FogRenderer.class)
abstract class FogRendererMixin {
    @Inject(method="setupFog", at=@At("RETURN"))
    private void framebound$fog(net.minecraft.client.Camera camera,int distance,net.minecraft.client.DeltaTracker tick,float dark,net.minecraft.client.multiplayer.ClientLevel level,CallbackInfoReturnable<FogData> cir){
        if(!MemoryAtmosphereClient.shouldFreezeAtmosphere(level) || camera.getFluidInCamera()!=net.minecraft.world.level.material.FogType.NONE)return;
        var fog=cir.getReturnValue();
        float[] rgb=MemoryAtmosphereClient.resolveDimensionBackdropRgb(level,camera.position());
        if(rgb!=null) fog.color.set(rgb[0],rgb[1],rgb[2],fog.color.w);
        float p=MemoryAtmosphereClient.getEdgeProximity(camera.entity());
        var weather=MemoryAtmosphereClient.getWeatherFog(Math.max(48,distance*16));
        if(p>.01f){
            rgb=MemoryAtmosphereClient.getEdgeFogColor();
            fog.color.lerp(new org.joml.Vector4f(rgb[0],rgb[1],rgb[2],fog.color.w),p*.85f);
            fog.renderDistanceStart=Math.min(fog.renderDistanceStart,2+(1-p)*14);
            fog.renderDistanceEnd=Math.min(fog.renderDistanceEnd,9+(1-p)*32);
        }else if(weather!=null){
            fog.color.lerp(new org.joml.Vector4f(weather.r(),weather.g(),weather.b(),fog.color.w),weather.strength()*.78f);
            fog.renderDistanceStart+=(weather.startDist()-fog.renderDistanceStart)*weather.strength();
            fog.renderDistanceEnd+=(weather.endDist()-fog.renderDistanceEnd)*weather.strength();
        }else if(MemoryAtmosphereClient.isDawnMistActive()) fog.color.lerp(new org.joml.Vector4f(.9f,.87f,.82f,fog.color.w),.25f);
    }
}
