package com.framebound.client.mixin;

import com.framebound.client.MemoryAtmosphereClient;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.world.level.material.FogType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FogRenderer.class)
public abstract class FogRendererMixin {
    @Shadow
    private static float fogRed;
    @Shadow
    private static float fogGreen;
    @Shadow
    private static float fogBlue;

    @Inject(method = "setupColor", at = @At("TAIL"))
    private static void framebound$tintPaperEdgeFogColor(Camera camera, float partialTick, ClientLevel level, int renderDistance, float darkenWorldAmount, CallbackInfo ci) {
        if (camera.getFluidInCamera() == FogType.NONE) {
            float[] backdrop = MemoryAtmosphereClient.resolveDimensionBackdropRgb(level, camera.getPosition());
            if (backdrop != null) {
                fogRed = backdrop[0];
                fogGreen = backdrop[1];
                fogBlue = backdrop[2];
                RenderSystem.clearColor(fogRed, fogGreen, fogBlue, 0.0f);
            }
        }

        float proximity = MemoryAtmosphereClient.getEdgeProximity(camera.getEntity());
        if (proximity > 0.01f) {
            float blend = proximity * 0.85f;
            float[] rgb = MemoryAtmosphereClient.getEdgeFogColor();
            fogRed = fogRed + (rgb[0] - fogRed) * blend;
            fogGreen = fogGreen + (rgb[1] - fogGreen) * blend;
            fogBlue = fogBlue + (rgb[2] - fogBlue) * blend;
            RenderSystem.clearColor(fogRed, fogGreen, fogBlue, 0.0f);
            return;
        }
        MemoryAtmosphereClient.WeatherFogParams weatherFog = MemoryAtmosphereClient.getWeatherFog(Math.max(48.0f, renderDistance * 16.0f));
        if (weatherFog.strength() > 0.01f) {
            float blend = weatherFog.strength() * 0.78f;
            fogRed = fogRed + (weatherFog.r() - fogRed) * blend;
            fogGreen = fogGreen + (weatherFog.g() - fogGreen) * blend;
            fogBlue = fogBlue + (weatherFog.b() - fogBlue) * blend;
            RenderSystem.clearColor(fogRed, fogGreen, fogBlue, 0.0f);
        } else if (MemoryAtmosphereClient.isDawnMistActive()) {
            fogRed = fogRed + (0.90f - fogRed) * 0.25f;
            fogGreen = fogGreen + (0.87f - fogGreen) * 0.25f;
            fogBlue = fogBlue + (0.82f - fogBlue) * 0.25f;
            RenderSystem.clearColor(fogRed, fogGreen, fogBlue, 0.0f);
        }
    }

    @Inject(method = "setupFog", at = @At("TAIL"))
    private static void framebound$pullPaperEdgeFog(Camera camera, FogRenderer.FogMode fogMode, float farPlaneDistance, boolean shouldCreateFog, float partialTick, CallbackInfo ci) {
        float proximity = MemoryAtmosphereClient.getEdgeProximity(camera.getEntity());
        if (proximity > 0.01f) {
            float targetStart = 2.0f + (1.0f - proximity) * 14.0f;
            float targetEnd = 9.0f + (1.0f - proximity) * 32.0f;
            RenderSystem.setShaderFogStart(Math.min(RenderSystem.getShaderFogStart(), targetStart));
            RenderSystem.setShaderFogEnd(Math.min(RenderSystem.getShaderFogEnd(), targetEnd));
            return;
        }
        MemoryAtmosphereClient.WeatherFogParams weatherFog = MemoryAtmosphereClient.getWeatherFog(farPlaneDistance);
        if (weatherFog.strength() > 0.01f) {
            float curStart = RenderSystem.getShaderFogStart();
            float curEnd = RenderSystem.getShaderFogEnd();
            float s = weatherFog.strength();
            float targetStart = curStart + (weatherFog.startDist() - curStart) * s;
            float targetEnd = curEnd + (weatherFog.endDist() - curEnd) * s;
            RenderSystem.setShaderFogStart(Math.min(curStart, targetStart));
            RenderSystem.setShaderFogEnd(Math.min(curEnd, targetEnd));
        } else if (MemoryAtmosphereClient.isDawnMistActive()) {
            RenderSystem.setShaderFogStart(Math.min(RenderSystem.getShaderFogStart(), 18.0f));
            RenderSystem.setShaderFogEnd(Math.min(RenderSystem.getShaderFogEnd(), Math.max(72.0f, farPlaneDistance * 0.72f)));
        }
    }
}
