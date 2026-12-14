package com.framebound.client;

import com.framebound.world.Passage.Effect;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import java.util.List;
import java.util.UUID;

final class PassageArt {
    private final GuiGraphics g;
    private final int w,h,cx,cy;
    private final float t,seconds,opacity;
    private final ResourceLocation image;

    private PassageArt(GuiGraphics gui,float progress,boolean reverse,ResourceLocation photo,float seconds) {
        g=gui;
        w=g.guiWidth();
        h=g.guiHeight();
        cx=w/2;
        cy=h/2;
        t=reverse ? 1-progress : progress;
        image=photo;
        this.seconds=seconds;
        opacity=ease(progress/.23f)*ease((1-progress)/.28f);
    }

    static void draw(GuiGraphics gui, Effect effect, float progress, boolean reverse,
                     ResourceLocation photo,List<UUID> album,float seconds) {
        var art=new PassageArt(gui,progress,reverse,photo,seconds);
        if (art.opacity < .002f) return;
        gui.pose().pushPose();
        try {
            gui.pose().translate(0,0,120);
            art.scene(effect,album);
        } finally {
            gui.setColor(1,1,1,1);
            gui.pose().popPose();
        }
    }

    private static float ease(float x) {
        x=Mth.clamp(x,0,1);
        return x*x*(3-2*x);
    }

    private int color(int rgb,float a) {
        return (Math.round(Mth.clamp(a*opacity,0,1)*255)<<24) | rgb;
    }

    private void scene(Effect effect,List<UUID> album) {
        boolean paper=effect==Effect.INK;
        g.fillGradient(0,0,w,h,color(paper?0xF8ECD0:0x090F25,1),color(paper?0xE7C591:0x281733,1));
        switch (effect) {
            case MIRROR -> mirror();
            case SHARDS -> shards();
            case INK -> ink();
            case STARS -> stars(album);
            case CLOCK -> clock();
            case FRAMES -> frames();
        }
        float flash=1-Math.abs(t-.74f)/.12f;
        if (flash>0) g.fill(0,0,w,h,color(paper?0xFFF5CE:0xFFEABC,.58f*flash*flash));
    }

    private void blit(ResourceLocation tex,int left,int top,int width,int height,int u,int v,int du,int dv,int tw,int th) {
        if (width<1 || height<1) return;
        if (tex==null) {
            g.fill(left,top,left+width,top+height,color(0x326064,1));
            return;
        }
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        g.setColor(1,1,1,opacity);
        g.blit(tex,left,top,width,height,(float)u,(float)v,du,dv,tw,th);
        g.setColor(1,1,1,1);
        RenderSystem.disableBlend();
    }

    private int cover() { return Math.max(w,(h*16+8)/9)+4; }

    private void picture(ResourceLocation tex,int x,int y,float width,int trim) {
        int a=Math.max(1,(int)(width*.5f)), b=Math.max(1,Math.round(a*9f/16));
        if (trim!=0) border(x,y,a,b,trim);
        blit(tex,x-a,y-b,2*a,2*b,0,0,1,1,1,1);
    }

    private void border(int x,int y,int a,int b,int trim) {
        int n=Math.max(2,Math.min(10,a/20));
        g.renderOutline(x-a-n,y-b-n,2*(a+n),2*(b+n),color(trim,.95f));
        g.renderOutline(x-a-1,y-b-1,2*a+2,2*b+2,color(trim,1));
        for (int i=-1;i<=1;i+=2) for (int j=-1;j<=1;j+=2) {
            int px=x+i*(a+n/2),py=y+j*(b+n/2);
            g.fill(px-n/2,py-n/2,px+n/2+1,py+n/2+1,color(trim,1));
        }
    }

    private void mirror() {
        float push=ease((t-.08f)/.74f);
        int a=(int)(cover()*(.32f+.92f*push*push));
        int b=Math.max(18,a*9/16);
        border(cx,cy,a/2,b/2,0xF4C46D);
        for (int row=0;row<48;row++) {
            int y0=b*row/48,y1=b*(row+1)/48;
            float dist=Math.abs(row-24)/24f;
            float ripple=(float)Math.sin(14*dist-10*seconds)*ease(t*4)*ease((.78f-t)*4);
            int offset=Math.round(ripple*(1-dist)*a*.018f);
            blit(image,cx-a/2+offset,cy-b/2+y0,a,y1-y0,0,row,1,1,1,48);
        }
    }

    private void shards() {
        float scatter=(float)Math.pow(Math.sin(Math.PI*ease((t-.08f)/.75f)),2);
        int a=(int)(cover()*(.47f+.62f*ease(t/.8f))), b=a*9/16;
        for (int i=0;i<12;i++) for (int j=0;j<8;j++) {
            int x=a*i/12-a/2,y=b*j/8-b/2;
            int dx=a*(i+1)/12-a/2-x,dy=b*(j+1)/8-b/2-y;
            float k=((i*41+j*71)%29)/29f;
            var pose=g.pose();
            pose.pushPose();
            pose.translate(cx,cy,0);
            pose.mulPose(Axis.ZP.rotationDegrees(scatter*(28+105*k)));
            pose.translate((x+dx*.5f)*(1+scatter*k),(y+dy*.5f)*(1+scatter*k),0);
            pose.mulPose(Axis.YP.rotationDegrees(scatter*(140*k-70)));
            pose.mulPose(Axis.ZP.rotationDegrees(scatter*(100*k-50)));
            pose.translate(-dx*.5f,-dy*.5f,0);
            blit(image,0,0,dx,dy, i,j,1,1,12,8);
            if (scatter>.02f) g.fill(0,0,dx,1,color(0xFFD994,.9f*scatter));
            pose.popPose();
        }
    }

    private void ink() {
        int a=cover(),b=a*9/16;
        for (int i=0;i<64;i++) {
            int top=b*i/64, bottom=b*(i+1)/64;
            float edge=ease((t-.08f-i*.0055f-.065f*(float)Math.sin(i*.84))/.34f);
            int reach=Math.round(edge*a);
            int x=cx-a/2,y=cy-b/2+top;
            if (reach>0) blit(image,x,y,reach,bottom-top,0,i,reach,1,a,64);
            if (edge>0 && edge<1) {
                int ink=i<24?0x366C7C:i<44?0x275945:0xA55432;
                g.fill(x+reach,y,x+reach+4+i%6,y+bottom-top,color(ink,.84f));
                g.fill(x+reach+9,y,x+reach+12+i%9,y+bottom-top,color(ink,.34f));
            }
        }
    }

    private void stars(List<UUID> album) {
        for (int i=1;i<=135;i++) {
            float depth=(i*.618034f+seconds*.36f)%1;
            double angle=i*2.4;
            int x=cx+(int)(Math.cos(angle)*depth*depth*w*.73);
            int y=cy+(int)(Math.sin(angle)*depth*depth*h*.8);
            int radius=depth>.75f ? 2 : 1;
            g.fill(x,y,x+radius,y+radius,color(i%4==0?0xFFCD7B:0xCDF0FF,depth));
        }
        for (int i=0;i<8;i++) {
            int sign=i%2==0?-1:1;
            float z=(i/2*.25f+t*1.6f)%1;
            int x=cx+sign*(int)(w*(.10f+.68f*z*z));
            int y=cy+(int)(h*((i%3)-1)*(.065f+.25f*z));
            var tex=album.isEmpty()?image:ClientPhotoTextureManager.getLocal(album.get(i%album.size()));
            g.pose().pushPose();
            g.pose().translate(x,y,0);
            g.pose().mulPose(Axis.YP.rotationDegrees(sign*40));
            picture(tex==null?image:tex,0,0,w*(.05f+.34f*z*z),0xD7B366);
            g.pose().popPose();
        }
        float fly=ease((t-.38f)/.51f);
        picture(image,cx,cy,cover()*(.12f+fly*fly),0xFFE6A6);
    }

    private void clock() {
        int r=(int)(h*(.32f+.16f*ease(t)));
        picture(image,cx,cy,cover()*(.4f+.75f*ease((t-.36f)/.56f)),0);
        g.fill(0,0,w,h,color(0x2C133A,.55f));
        var pose=g.pose();
        pose.pushPose();
        pose.translate(cx,cy,0);
        pose.mulPose(Axis.ZP.rotationDegrees(-360*ease(t/.77f)));
        for (int i=0;i<60;i++) {
            int width=i%5==0?2:1;
            g.fill(-width,-r,width,-r+(i%5==0?13:5),color(0xFFE097,.95f));
            pose.mulPose(Axis.ZP.rotationDegrees(6));
        }
        g.fill(-2,-r/2,2,8,color(0xFFCB79,1));
        pose.mulPose(Axis.ZP.rotationDegrees(-1080*ease(t/.76f)));
        g.fill(-1,-r+17,1,12,color(0xFFF6DA,1));
        g.fill(-4,-4,4,4,color(0xFFF6DA,1));
        pose.popPose();
    }

    private void frames() {
        int[] colors={0xEDBD6A,0xDA9BFF,0xFFB2C8,0xFFF3CA};
        for (int i=0;i<8;i++) {
            float depth=i+1.2f-6.4f*t;
            if (depth<.13f) continue;
            int a=(int)(cover()*.54f/depth);
            if (i==7) {
                picture(image,cx,cy,2*a+cover()*ease((t-.58f)/.35f),colors[i%4]);
            } else {
                border(cx,cy,a,a*9/16,colors[i%4]);
            }
        }
    }
}
