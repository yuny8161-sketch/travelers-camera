package com.framebound.client;

import com.framebound.PhotoKind;
import com.framebound.world.PhotoShotMath;
import com.mojang.math.Axis;
import net.minecraft.util.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.UUID;

/** GUI only. Reuse the local print so the player never sees the panorama camera turn. */
final class PhotoShotHud {
    private final PhotoAfterglow glow;
    private final boolean living;
    private final UUID photo;
    private final int accent;
    private final String subject;
    private final long start = Util.getMillis();
    private long finishedAt = -1;

    PhotoShotHud(UUID photo, PhotoKind mode, int focus, String subject) {
        glow = new PhotoAfterglow(photo, mode, focus);
        living = mode == PhotoKind.LIVING;
        this.photo = photo;
        this.accent = mode.accentColor();
        this.subject = subject;
    }

    void finish() {
        finishedAt = Util.getMillis() - start;
        glow.finish(start + Math.max(200, finishedAt));
    }

    boolean render(GuiGraphicsExtractor g) {
        long elapsed = Util.getMillis() - start;
        var frame = PhotoShotMath.sample(elapsed, finishedAt);
        if (frame.done()) return false;
        int w = g.guiWidth(), h = g.guiHeight();
        Identifier texture = ClientPhotoTextureManager.getLocal(photo);
        if (finishedAt < 0 || elapsed < 165) {
            g.fill(0, 0, w, h, 0xFF100F12);
            int width = Math.min(w, h * 16 / 9), height = width * 9 / 16;
            if (texture != null) {
                g.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, texture,(w-width)/2,(h-height)/2,0f,0f,width,height,1, 1, 1, 1);
            }
        }
        glow.renderLight(g);
        if (frame.closure() > 0) iris(g, w, h, frame.closure());
        if (finishedAt < 0 && elapsed > 450) {
            g.centeredText(Minecraft.getInstance().font,
                    Component.translatable("gui.framebound.capturing_panorama"), w/2, h/2 + 26, 0xFFFFEBD1);
        }
        if (texture != null && frame.reveal() > 0) print(g, texture, w, h, frame);
        return true;
    }

    private void iris(GuiGraphicsExtractor g, int w, int h, float closure) {
        // Eight rotated half planes leave a regular octagon. Each seam starts at a vertex.
        int extent = (int)Math.ceil(Math.hypot(w, h)) + 3;
        int radius = Math.round(extent * .5f * (1 - closure));
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate(w * .5f, h * .5f);
        pose.rotate((float)Math.toRadians(32 * closure));
        for (int i = 0; i < 8; i++) {
            g.fill(radius, -extent, extent, extent, 0xFF171619);
            pose.rotate((float)Math.toRadians(45));
        }
        int corner = Math.round(radius * .414214f);
        for (int i = 0; i < 8; i++) {
            g.fill(radius, -corner, radius + 1, corner, 0xD0000000 | accent);
            pose.pushMatrix();
            pose.translate(radius, corner);
            pose.rotate((float)Math.toRadians(57));
            g.fill(0, -4, extent, 0, 0x55000000);
            g.fill(0, 0, extent, 1, 0xA0000000 | accent);
            g.fill(0, 1, extent, 3, 0x0FFFFFFF);
            pose.popMatrix();
            pose.rotate((float)Math.toRadians(45));
        }
        pose.popMatrix();
    }

    private void print(GuiGraphicsExtractor g, Identifier texture, int w, int h, PhotoShotMath.Frame f) {
        float show = f.reveal(), tuck = f.tuck(), scale = show * (1 - tuck);
        if (scale < .01f) return;
        int width = 16 * Math.max(1, Math.min(w / 32, h / 20));
        int height = width * 9 / 16;
        int x = -width / 2, y = -height / 2 - 5;
        int pad = Math.max(4, width / 38);
        g.fill(0, 0, w, h, ((int)(28 * scale) << 24) | 0x100C18);
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate(w * (.5f + (living ? .30f : .08f) * scale),
                h * (.5f + .47f * tuck + (living ? .17f * scale : 0)) - 5 * scale);
        if (living) scale *= .57f;
        pose.rotate((float)Math.toRadians(-9 + 14 * show - 16 * tuck));
        pose.scale(scale, scale);
        int bottom = y + height + 15;
        g.fill(x-pad+3, y-pad+4, -x+pad+3, bottom+4, 0x7508040A);
        g.fill(x-pad, y-pad, -x+pad, bottom, 0xFFFFF1D5);
        g.fill(x-1, y-1, -x+1, y+height+1, 0xFFB8A386);
        g.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, texture,x,y,0f,0f,width,height,1, 1, 1, 1);
        var font = Minecraft.getInstance().font;
        if (subject.isBlank()) {
            star(g, 0, bottom - 8, 4);
        } else {
            String label = font.plainSubstrByWidth(subject, width - 6);
            g.text(font, label, -font.width(label)/2, bottom - 11, 0xFF315742, false);
        }
        int ray = Math.round(7 * (float)Math.sin(Math.PI * show));
        if (ray > 0) {
            star(g, x-pad, y-pad, ray);
            star(g, -x+pad, bottom, ray);
        }
        pose.popMatrix();
    }

    private void star(GuiGraphicsExtractor g, int x, int y, int size) {
        g.fill(x-size, y, x+size+1, y+1, 0xFF000000 | accent);
        g.fill(x, y-size, x+1, y+size+1, 0xFF000000 | accent);
        g.fill(x-1, y-1, x+2, y+2, 0xFFFFDD92);
    }
}
