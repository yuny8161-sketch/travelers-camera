package com.framebound.client.render;

import com.framebound.FrameStyle;
import com.framebound.client.CameraViewfinderClient;
import com.framebound.entity.PhotoFrameEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

/** All ornament dimensions are in bezel widths, so small frames keep their clear opening. */
final class FrameOrnaments {
    private static final ResourceLocation WALNUT = block("dark_oak_planks");
    private static final ResourceLocation BIRCH = block("stripped_birch_log");
    private static final ResourceLocation STONE = block("polished_blackstone");
    private static final ResourceLocation QUARTZ = block("quartz_block_side");
    private static final int GOLD = 0xE6AA48, LIGHT = 0xFFDE88, BRONZE = 0x895126;
    private static final int[] SIGNS = {-1, 1};

    private static ResourceLocation block(String name) {
        return ResourceLocation.withDefaultNamespace("textures/block/" + name + ".png");
    }

    static ResourceLocation surface(FrameStyle style, ResourceLocation wood) {
        return switch (style) {
            case WOOD -> wood;
            case VOYAGER -> WALNUT;
            case BLOSSOM -> BIRCH;
            case AMETHYST -> STONE;
            case SOLAR -> QUARTZ;
        };
    }

    private final VertexConsumer out;
    private final PoseStack.Pose pose;
    private final int light;
    private final float w, h, b, front, time;
    private final boolean fx;

    FrameOrnaments(MultiBufferSource buffers, PoseStack.Pose pose, int light,
                   float w, float h, float b, float front, PhotoFrameEntity frame, float partial) {
        this.out = buffers.getBuffer(RenderType.entitySolid(FrameboundWorldVfxRenderer.VFX_WHITE));
        this.pose = pose;
        this.light = light;
        this.w = w;
        this.h = h;
        this.b = b;
        this.front = front;
        fx = !CameraViewfinderClient.isPanoramaCapturing();
        time = fx ? ((frame.level().getGameTime() % 24000L) + partial) * .05f + frame.getId() % 20 : 0;
    }

    void draw(FrameStyle style, boolean tracking, boolean active) {
        int trim = switch (style) {
            case BLOSSOM -> 0xEF96AB;
            case AMETHYST -> 0x77469C;
            default -> GOLD;
        };
        for (int s : SIGNS) {
            rect(0, s*(h-.85f*b), 2*(w-.8f*b), .14f*b, 1, trim);
            rect(s*(w-.85f*b), 0, .14f*b, 2*(h-.8f*b), 1, trim);
            rect(0, s*(h-.12f*b), 2*w, .10f*b, 1, s > 0 ? 0xF7DCB2 : 0x855B48);
            for (int t : SIGNS) {
                float x = s*(w-.5f*b), y = t*(h-.5f*b);
                switch (style) {
                    case VOYAGER, SOLAR -> {
                        float width = style == FrameStyle.SOLAR ? .24f : .65f;
                        float len = style == FrameStyle.SOLAR ? 1.98f : 1.52f;
                        float ax = x-s*b*(len-width)/2, ay = y-t*b*(len-width)/2;
                        rect(ax, y, len*b, (width+.20f)*b, 2, BRONZE);
                        rect(x, ay, (width+.20f)*b, len*b, 2, BRONZE);
                        rect(ax, y, len*b, width*b, 3, GOLD);
                        rect(x, ay, width*b, len*b, 3, GOLD);
                        rect(ax, y+.30f*width*b, len*b, .11f*b, 4, LIGHT);
                        rect(x, y, .35f*b, .35f*b, 5, BRONZE);
                        rect(x, y+.05f*b, .20f*b, .20f*b, 6, LIGHT);
                    }
                    case BLOSSOM -> {
                        if (s != t) {
                            leaf(x-s*1.05f*b, y, b);
                            leaf(x, y-t*1.05f*b, b);
                            flower(x, y, b);
                            if (w >= 1) flower(x-s*1.7f*b, y, .58f*b);
                            if (h >= 1) flower(x, y-t*1.7f*b, .58f*b);
                        } else flower(x,y,.55f*b);
                    }
                    case AMETHYST -> crystal(x,y);
                    default -> {}
                }
            }
        }
        switch (style) {
            case VOYAGER -> compass();
            case SOLAR -> sun();
            case AMETHYST -> runes();
            case BLOSSOM -> petals();
            default -> {}
        }
        if (tracking && fx) {
            rect(w-2.9f*b, h-.48f*b, .38f*b, .38f*b, 10, 0x402B26);
            lit(w-2.9f*b, h-.48f*b, .24f*b, .24f*b, 11, active ? 0x68FFBF : 0xFFB254);
        }
    }

    private void compass() {
        float y = h-.5f*b;
        for (int i = 0; i < 3; i++) {
            float r = b*(1.48f - .23f*i);
            int color = i == 0 ? BRONZE : i == 1 ? LIGHT : 0x422D2A;
            rect(0,y,r,.62f*r,2+i,color);
            rect(0,y,.62f*r,r,2+i,color);
        }
        float angle = time * (float)(Math.PI / 10);
        float dx = (float)Math.sin(angle)*b*.48f, dy = (float)Math.cos(angle)*b*.48f;
        for (int s : SIGNS) {
            float x1 = s*dx, y1 = s*dy;
            quad(x1, y+y1, -y1*.25f, y+x1*.25f, 0, y, y1*.25f, y-x1*.25f, 6,
                    s > 0 ? 0xFF6558 : 0xFFF7DA, light);
        }
        rect(0,y,.15f*b,.15f*b,7,GOLD);
    }

    private void sun() {
        float y = h-.46f*b;
        rect(0,y,.90f*b,.90f*b,2,BRONZE);
        rect(0,y,.74f*b,.74f*b,3,GOLD);
        lit(0,y,.49f*b,.49f*b,4,pulse(0xFFCC52,0xFFFFD5,0));
        for (int s : SIGNS) {
            rect(s*1.22f*b,y,1.28f*b,.15f*b,3,GOLD);
            rect(s*.56f*b,y+.5f*b,.22f*b,.22f*b,3,GOLD);
            rect(0,y+s*.59f*b,.15f*b,.22f*b,3,GOLD);
            rect(s*1.2f*b,-h+.48f*b,1.65f*b,.12f*b,2,GOLD);
        }
    }

    private void flower(float x, float y, float size) {
        for (int s : SIGNS) {
            rect(x+s*.40f*size,y,.48f*size,.55f*size,4,0xDF7496);
            rect(x,y+s*.40f*size,.55f*size,.48f*size,4,0xDF7496);
            rect(x+s*.36f*size,y+.06f*size,.44f*size,.44f*size,5,0xFFAFC6);
            rect(x,y+s*.36f*size+.06f*size,.44f*size,.44f*size,5,0xFFDAE0);
        }
        rect(x,y,.36f*size,.36f*size,6,0xDC795A);
        rect(x,y+.05f*size,.24f*size,.24f*size,7,0xFFDF79);
    }

    private void leaf(float x,float y,float size) {
        rect(x,y,.65f*size,.52f*size,2,0x577435);
        rect(x-.08f*size,y+.10f*size,.5f*size,.29f*size,3,0xA8C663);
    }

    private void petals() {
        if (!fx) return;
        float t = time / 6;
        t -= (float)Math.floor(t);
        if (t >= .68f) return;
        float r = b * .22f * (float)Math.sin(t*Math.PI/.68);
        float x = -w + b*(.42f + .25f*(float)Math.sin(t*15));
        rect(x, h-b-1.35f*h*t, r, .68f*r, 8, 0xFFB4CF);
    }

    private void crystal(float x, float y) {
        float r = .53f*b;
        quad(x,y+r*1.45f,x-r,y,x,y-r*1.45f,x+r,y,3,0x613585,light);
        quad(x,y+r*1.25f,x-r*.78f,y,x,y-r*1.15f,x+r*.78f,y,4,
                pulse(0x8C4FCA,0xE4A5FF,x+y),fx ? LightTexture.FULL_BRIGHT : light);
        quad(x,y+r,x-r*.5f,y,x,y-r*.45f,x+r*.12f,y,5,0xF4D4FF,fx ? LightTexture.FULL_BRIGHT : light);
    }

    private void runes() {
        int n = Math.max(1, (int)(w*1.7f));
        for (int s : SIGNS) {
            float y = s*(h-b*.48f);
            for (int i = -n; i <= n; i++) {
                float x = i*(w-1.7f*b)/(n+1);
                int color = pulse(0x9253BF,0xE6B5FF,0);
                if ((i&1) == 0) {
                    for (int t : SIGNS) {
                        lit(x+t*b*.22f,y,.13f*b,.4f*b,3,color);
                        lit(x,y+t*b*.22f,.38f*b,.13f*b,3,color);
                    }
                } else {
                    lit(x,y,.15f*b,.52f*b,3,color);
                    lit(x+.14f*b,y+.19f*b,.3f*b,.13f*b,3,color);
                }
            }
        }
    }

    private int pulse(int low, int high, float phase) {
        return net.minecraft.util.FastColor.ARGB32.lerp(.5f+.5f*(float)Math.sin(time*Math.PI/2+phase),
                low | 0xFF000000, high | 0xFF000000);
    }

    private void lit(float x,float y,float width,float height,int layer,int rgb) {
        box(x,y,width,height,layer,rgb,fx ? LightTexture.FULL_BRIGHT : light);
    }

    private void rect(float x,float y,float width,float height,int layer,int rgb) {
        box(x,y,width,height,layer,rgb,light);
    }

    private void box(float x,float y,float width,float height,int layer,int rgb,int packed) {
        float dx = width*.5f, dy = height*.5f;
        quad(x-dx,y+dy,x-dx,y-dy,x+dx,y-dy,x+dx,y+dy,layer,rgb,packed);
    }

    private void quad(float x0,float y0,float x1,float y1,float x2,float y2,float x3,float y3,
                      int layer,int rgb,int packed) {
        float z = front + .0018f*layer;
        vertex(x0,y0,z,rgb,packed);
        vertex(x1,y1,z,rgb,packed);
        vertex(x2,y2,z,rgb,packed);
        vertex(x3,y3,z,rgb,packed);
    }

    private void vertex(float x,float y,float z,int rgb,int packed) {
        out.addVertex(pose.pose(),x,y,z).setColor(rgb | 0xFF000000).setUv(.5f,.5f)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(packed).setNormal(pose,0,0,1);
    }
}
