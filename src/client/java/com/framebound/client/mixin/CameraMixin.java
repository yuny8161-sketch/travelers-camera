package com.framebound.client.mixin;

import com.framebound.client.CameraViewfinderClient;
import com.framebound.client.FrameboundVfxClient;
import com.framebound.client.MemoryAtmosphereClient;
import net.minecraft.client.Camera;
import com.framebound.client.SelfieClient;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
public abstract class CameraMixin {
    @Shadow
    protected abstract void setRotation(float yRot, float xRot);

    @Shadow
    protected abstract void setPosition(Vec3 pos);

    @Shadow
    public abstract float yRot();

    @Shadow
    public abstract float xRot();

    @Inject(method = "alignWithEntity", at = @At("TAIL"))
    private void framebound$overridePanoramaCamera(
            
            float partialTick,
            CallbackInfo ci
    ) {
        Entity entity=((Camera)(Object)this).entity();
        var level=net.minecraft.client.Minecraft.getInstance().level;
        if (level==null) return;
        if (CameraViewfinderClient.isPanoramaCapturing()) {
            Vec3 eyePos = CameraViewfinderClient.getPanoramaEyePos();
            if (eyePos != null) {
                this.setPosition(eyePos);
            }
            this.setRotation(CameraViewfinderClient.getPanoramaYaw(), CameraViewfinderClient.getPanoramaPitch());
        } else if (SelfieClient.active() && entity == net.minecraft.client.Minecraft.getInstance().player) {
            this.setPosition(SelfieClient.position(entity, level, partialTick));
            this.setRotation(SelfieClient.pose().yaw(), SelfieClient.pose().pitch());
        } else {
            if (entity != null) {
                MemoryAtmosphereClient.updateRenderPosition(entity.getPosition(partialTick));
            }
            Vec3 step=com.framebound.client.PhotoEntryTransitionClient.wallCamera();
            if (step!=null) this.setPosition(step);
            float kick = FrameboundVfxClient.getShutterPitchKick(partialTick);
            if (Math.abs(kick) > 0.005f) {
                this.setRotation(this.yRot(), Mth.clamp(this.xRot() + kick, -90.0f, 90.0f));
            }
        }
    }
}
