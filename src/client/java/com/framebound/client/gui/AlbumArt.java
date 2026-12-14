package com.framebound.client.gui;

import com.framebound.client.CameraViewfinderClient;
import com.framebound.client.HeldGearClient;
import com.framebound.world.AlbumMotion;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.world.item.ItemStack;

import java.util.UUID;

final class AlbumArt {
    private AlbumArt() {}

    static void spread(GuiGraphics g, int x, int y, int w, int h) {
        int mid = x + w / 2;
        g.fill(x-3, y, x+w+6, y+h+6, 0x800E0906);
        g.fill(x-4, y-4, x+w+4, y+h+4, 0xFF512C23);
        g.renderOutline(x-4, y-4, w+8, h+8, 0xFFCA9250);
        g.fill(x-2, y-1, x+w+2, y+h+2, 0xFFAE8155);
        g.fillGradient(x, y, x+w, y+h, 0xFFFFF4D9, 0xFFF1DFBB);
        for (int edge : new int[]{x-4, x+w-12}) {
            for (int cap : new int[]{y-4, y+h+1}) {
                g.fill(edge, cap, edge+16, cap+3, 0xFFE0B064);
                g.fill(edge+2, cap, edge+14, cap+1, 0xFFFFDF94);
            }
        }
        // The bookmark rests on the lower margin clear of the page counter.
        g.fill(mid+57, y+h-15, mid+65, y+h+5, 0xFF762334);
        g.fill(mid+58, y+h-15, mid+61, y+h+5, 0xFFAC3943);
        g.fill(mid+57, y+h+2, mid+65, y+h+4, 0xFFDAA454);
        g.fill(mid-1, y, mid+1, y+h, 0xFF986D45);
        for (int i = 1; i <= 8; i++) {
            int shade = ((9-i)*9 << 24) | 0x613612;
            g.fill(mid-i-1, y, mid-i, y+h, shade);
            g.fill(mid+i, y, mid+i+1, y+h, shade);
        }
        for (int dy : new int[]{20, 72, 124, 176}) {
            g.fill(mid-4, y+dy, mid+4, y+dy+3, 0xFF81572F);
            g.fill(mid-3, y+dy, mid+3, y+dy+1, 0xFFFFD787);
        }
        g.fill(x+10, y+h-28, mid-9, y+h-27, 0xFFCCB38A);
        g.fill(mid+9, y+h-28, x+w-10, y+h-27, 0xFFCCB38A);
    }

    static void model(GuiGraphics g, ItemStack album, UUID photo, AlbumMotion.Pose state) {
        if (CameraViewfinderClient.isPanoramaCapturing()) return;
        var pose = g.pose();
        float open = state.opening();
        float tilt = 1-open;
        float size = 210 + 50*open;
        // The local origin is the centre of the right board. Centre the spine as the lid opens.
        g.flush();
        pose.pushPose();
        try {
            pose.translate(0, 6*tilt, -310);
            pose.scale(size, -size, size);
            pose.mulPose(Axis.XP.rotationDegrees(13*tilt));
            pose.mulPose(Axis.YP.rotationDegrees(19*tilt));
            pose.mulPose(Axis.ZP.rotationDegrees(-6*tilt));
            pose.translate(5.5f/16*open, .4375f/16, 0);
            RenderSystem.enableDepthTest();
            HeldGearClient.drawBook(album, pose, g.bufferSource(), LightTexture.FULL_BRIGHT,
                    state.latch(), open, photo);
            // Keep depth testing on while the cover passes in front of the pages.
            g.bufferSource().endBatch();
        } finally {
            pose.popPose();
        }
    }
}
