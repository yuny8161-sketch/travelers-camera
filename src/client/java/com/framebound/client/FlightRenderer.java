package com.framebound.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.framebound.client.PaperFlight.Point;
import com.framebound.client.render.FrameboundWorldVfxRenderer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import java.util.List;
import java.util.UUID;

/** Batch adjacent triangles using Minecraft's standard GUI texture shader. */
final class FlightRenderer implements PaperFlight.Surface {
    private static final ResourceLocation SKY = asset("sky"), BANK = asset("bank");
    private static ResourceLocation asset(String name) {
        return ResourceLocation.fromNamespaceAndPath("framebound","textures/flight/"+name+".png");
    }

    private final Matrix4f matrix;
    private final ResourceLocation[] textures;
    private BufferBuilder batch;
    private ResourceLocation bound;

    FlightRenderer(GuiGraphics g,ResourceLocation photo,List<UUID> gallery) {
        matrix=new Matrix4f(g.pose().last().pose()).translate(0,0,130).scale(g.guiHeight()/900f);
        textures=new ResourceLocation[4+Math.min(4,gallery.size())];
        textures[0]=FrameboundWorldVfxRenderer.VFX_WHITE;
        textures[1]=SKY;
        textures[2]=BANK;
        textures[3]=photo==null?SKY:photo;
        for (int i=4;i<textures.length;i++) {
            var tex=ClientPhotoTextureManager.getLocal(gallery.get(i-4));
            textures[i]=tex;
        }
    }

    void draw(GuiGraphics g,float progress,float seconds,boolean reverse) {
        g.flush();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableDepthTest();
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        try {
            new PaperFlight(this,900.0*g.guiWidth()/g.guiHeight(),progress,seconds,reverse,textures.length-4).paint();
        } finally {
            flush();
            RenderSystem.enableCull();
            RenderSystem.enableDepthTest();
            RenderSystem.disableBlend();
        }
    }

    private void flush() {
        if (batch!=null) {
            RenderSystem.setShaderTexture(0,bound);
            BufferUploader.drawWithShader(batch.buildOrThrow());
            batch=null;
        }
    }

    public void triangle(int texture,int argb,Point a,Point b,Point c) {
        if ((argb>>>24)==0 || textures[texture]==null) return;
        if (bound!=textures[texture]) {
            flush();
            bound=textures[texture];
            batch=Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES,DefaultVertexFormat.POSITION_TEX_COLOR);
        }
        vertex(a,argb);
        vertex(b,argb);
        vertex(c,argb);
    }

    private void vertex(Point p,int argb) {
        batch.addVertex(matrix,(float)p.x(),(float)p.y(),0).setUv((float)p.u(),(float)p.v()).setColor(argb);
    }
}
