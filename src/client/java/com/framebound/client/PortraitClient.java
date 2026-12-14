package com.framebound.client;

import com.framebound.world.PortraitLens;
import com.mojang.renderpearl.backend.opengl.GlStateManager;
import com.mojang.renderpearl.backend.opengl.GlTexture;
import static org.lwjgl.opengl.GL30.*;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import org.lwjgl.system.MemoryUtil;
import org.slf4j.LoggerFactory;

import java.nio.FloatBuffer;
import java.util.Arrays;
import java.util.Locale;
import static org.lwjgl.opengl.GL11.*;

public final class PortraitClient {
    private static KeyMapping cycle;
    private static PortraitLens lens = PortraitLens.OFF;
    private static float manual;
    private static float lastFocus = 4;
    private static boolean unavailable;

    private static final LensPreview preview = new LensPreview();
    private static boolean failed, visible;

    static void resetPreview() {
        visible = false;
        preview.reset();
    }

    static void disconnect() {
        preview.close();
        visible = false;
        failed = false;
        unavailable = false;
    }

    private static float tolerance(boolean selfie) {
        if (selfie) return .52f;
        if (manual > 0) return .08f;
        var mc = Minecraft.getInstance();
        var subject = mc.crosshairPickEntity;
        if (!(subject instanceof net.minecraft.world.entity.LivingEntity) && mc.level != null
                && CameraViewfinderClient.focusedEntityId() >= 0) {
            subject = mc.level.getEntity(CameraViewfinderClient.focusedEntityId());
        }
        return subject instanceof net.minecraft.world.entity.LivingEntity
                ? Math.clamp(subject.getBbWidth() * .85f, .22f, 1.2f) : .08f;
    }

    static void renderPreview() {
        if (!enabled() || failed || !CameraViewfinderClient.isActive()
                || CameraViewfinderClient.isPanoramaCapturing()) return;
        var mc = Minecraft.getInstance();
        var target = mc.gameRenderer.mainRenderTarget();
        boolean selfie = SelfieClient.active() && manual == 0;
        try {
            if (!(target.getDepthTexture() instanceof GlTexture depth) || !(target.getColorTexture() instanceof GlTexture color)) { unavailable=true; return; }
            int previousRead=glGetInteger(GL_READ_FRAMEBUFFER_BINDING),previousDraw=glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
            int fbo=glGenFramebuffers();
            try {
            glBindFramebuffer(GL_FRAMEBUFFER,fbo);
            glFramebufferTexture2D(GL_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,color.glId(),0);
            glFramebufferTexture2D(GL_FRAMEBUFFER,GL_DEPTH_ATTACHMENT,GL_TEXTURE_2D,depth.glId(),0);
            if(glCheckFramebufferStatus(GL_FRAMEBUFFER)!=GL_FRAMEBUFFER_COMPLETE) return;
            float focus = preview.render(fbo, color.glId(), depth.glId(),
                    target.width, target.height, mc.gameRenderer.gameRenderState().levelRenderState.cameraRenderState.depthFar, lens,
                    selfie ? SelfieClient.subjectDepth : manual, tolerance(selfie));
            if (focus > 0) lastFocus = focus;
            visible = preview.present(fbo, target.width, target.height,
                    mc.level != null && mc.level.dimension() == net.minecraft.world.level.Level.END);
            } finally {
                glBindFramebuffer(GL_READ_FRAMEBUFFER,previousRead);
                glBindFramebuffer(GL_DRAW_FRAMEBUFFER,previousDraw);
                glDeleteFramebuffers(fbo);
            }
        } catch (RuntimeException ex) {
            failed = true;
            preview.close();
            LoggerFactory.getLogger("framebound-camera").warn("Live preview unavailable", ex);
        }
    }



    static void register() {
        cycle = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.framebound.lens",
                InputConstants.Type.KEYBOARD, com.mojang.blaze3d.platform.InputConstants.KEY_J, com.framebound.client.FrameboundClientMod.CATEGORY));
    }

    static void tick() {
        while (cycle.consumeClick()) {
            if (!CameraViewfinderClient.isActive()) continue;
            lens = lens.next();
            resetPreview();
            manual = 0;
        }
    }

    public static boolean enabled() { return lens != PortraitLens.OFF; }

    static float zoom(float base) { return lens.zoom(base); }

    public static void adjust(double delta) {
        float start = manual > 0 ? manual : SelfieClient.active() ? SelfieClient.subjectDepth : lastFocus;
        manual = Math.clamp((float)(start * Math.pow(2, Math.signum(delta) / 6)), .3f, 512f);
    }

    public static void auto() { manual = 0; }

    static Component label() {
        Component key = cycle.getTranslatedKeyMessage();
        if (!enabled()) return Component.translatable("gui.framebound.optics.off", key);
        String focus = manual > 0 ? String.format(Locale.ROOT, "%.1f m", manual) : visible && !failed ? String.format(Locale.ROOT, "AF %.1f m", lastFocus) : "AF";
        return Component.translatable("gui.framebound.optics.on", key, lens.mm,
                Double.toString(lens.aperture), focus, Component.translatable(visible && !failed ? "gui.framebound.optics.live" : "gui.framebound.optics.still"));
    }

    static void notifyFallback() {
        if (unavailable) {
            unavailable = false;
            var player = Minecraft.getInstance().player;
            if (player != null) player.sendSystemMessage(Component.translatable("gui.framebound.optics.fallback"));
        }
    }

    static void expose(NativeImage photo, Depth exposure) {
        if (!enabled() || CameraViewfinderClient.isPanoramaCapturing()) return;
        unavailable = true;
        try {
            int w = photo.getWidth(), h = photo.getHeight();
            float[] z = exposure==null ? null : exposure.sample(w,h);
            if (z == null) return;
            float[] center = new float[25];
            for (int i = 0; i < center.length; i++)
                center[i] = z[(h/2 + i/5 - 2)*w + w/2 + i%5 - 2];
            Arrays.sort(center);
            boolean selfie = SelfieClient.active() && manual == 0;
            float focus = manual > 0 ? manual : selfie ? SelfieClient.subjectDepth : center[12];
            lastFocus = focus;
            int[] pixels = new int[w*h];
            for (int y = 0; y < h; y++)
                for (int x = 0; x < w; x++) pixels[y*w+x] = net.minecraft.util.ARGB.toABGR(photo.getPixel(x, y));
            int[] result = lens.expose(pixels, z, w, h, focus, exposure.tolerance());
            if (result != pixels) {
                for (int y = 0; y < h; y++)
                    for (int x = 0; x < w; x++) photo.setPixel(x,y,net.minecraft.util.ARGB.fromABGR(result[y*w+x]));
            }
            unavailable = false;
        } catch (RuntimeException ex) {
            LoggerFactory.getLogger("framebound-camera").warn("Depth unavailable, keeping original photo", ex);
        }
    }

    // The 26.3 screenshot callback may run several frames later. Pair color with
    // the same shutter frame, even if the camera has moved in the meantime.
    record Depth(int width,int height,float[] values,float tolerance) {
        float[] sample(int w,int h) {
            if(width==w && height==h) return values;
            float[] result=new float[w*h];
            for(int y=0;y<h;y++) for(int x=0;x<w;x++)
                result[y*w+x]=values[(2*y+1)*height/(2*h)*width+(2*x+1)*width/(2*w)];
            return result;
        }
    }

    static Depth shutter(int w,int h) {
        if(!enabled())return null;
        var target=Minecraft.getInstance().gameRenderer.mainRenderTarget();
        int cw=Math.min(target.width,(int)Math.round((double)target.height*w/h));
        int ch=Math.min(target.height,(int)Math.round((double)target.width*h/w));
        try {
            float[] values=readDepth(w,h,(target.width-cw)/2,(target.height-ch)/2,cw,ch);
            return values==null?null:new Depth(w,h,values,tolerance(SelfieClient.active() && manual == 0));
        } catch(RuntimeException ex) {
            LoggerFactory.getLogger("framebound-camera").warn("Cannot read shutter depth",ex);
            return null;
        }
    }

    // Read the final depth texture once at shutter time. Never bind Iris framebuffers for drawing.
    private static float[] readDepth(int w, int h, int x0, int y0, int cw, int ch) {
        var mc = Minecraft.getInstance();
        var target = mc.gameRenderer.mainRenderTarget();
        if(!(target.getDepthTexture() instanceof GlTexture depthTexture)) return null;
        int id = depthTexture.glId(), sw = target.width, sh = target.height;
        float far = mc.gameRenderer.gameRenderState().levelRenderState.cameraRenderState.depthFar;
        if (id <= 0 || sw < x0+cw || sh < y0+ch || (long)sw*sh > 16777216 || !(far > 1)
                || glGetInteger(org.lwjgl.opengl.GL21.GL_PIXEL_PACK_BUFFER_BINDING) != 0) return null;
        int old = glGetInteger(GL_TEXTURE_BINDING_2D);
        int[] options = {GL_PACK_ALIGNMENT, GL_PACK_ROW_LENGTH, GL_PACK_SKIP_ROWS, GL_PACK_SKIP_PIXELS, GL_PACK_SWAP_BYTES};
        int[] saved = Arrays.stream(options).map(org.lwjgl.opengl.GL11::glGetInteger).toArray();
        FloatBuffer depth = null;
        try {
            GlStateManager._bindTexture(id);
            if (glGetTexLevelParameteri(GL_TEXTURE_2D, 0, GL_TEXTURE_WIDTH) != sw
                    || glGetTexLevelParameteri(GL_TEXTURE_2D, 0, GL_TEXTURE_HEIGHT) != sh) return null;
            for (int option : options) glPixelStorei(option, option == GL_PACK_ALIGNMENT ? 1 : 0);
            depth = MemoryUtil.memCallocFloat(sw*sh);
            glGetTexImage(GL_TEXTURE_2D, 0, GL_DEPTH_COMPONENT, GL_FLOAT, depth);
            float[] z = new float[w*h];
            float min = 1, max = 0;
            for (int y = 0; y < h; y++) {
                int row = (sh - 1 - y0 - (2*y+1)*ch/(2*h)) * sw;
                for (int x = 0; x < w; x++) {
                    float d = depth.get(row + x0 + (2*x+1)*cw/(2*w));
                    if (!(d >= 0 && d <= 1)) return null;
                    min = Math.min(min, d);
                    max = Math.max(max, d);
                    z[y*w+x] = PortraitLens.depth(1f-d, far);
                }
            }
            return max - min > .000001f ? z : null;
        } finally {
            if (depth != null) MemoryUtil.memFree(depth);
            for (int i = 0; i < options.length; i++) glPixelStorei(options[i], saved[i]);
            GlStateManager._bindTexture(old);
        }
    }
}
