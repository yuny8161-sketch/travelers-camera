package com.framebound.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.framebound.client.PaperFlight.Point;
import com.framebound.client.render.FrameboundWorldVfxRenderer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import java.util.List;
import java.util.UUID;

/** Batch adjacent triangles using Minecraft's standard GUI texture shader. */
final class FlightRenderer implements PaperFlight.Surface {
    private static final Identifier SKY = asset("sky"), BANK = asset("bank");
    private static Identifier asset(String name) {
        return Identifier.fromNamespaceAndPath("framebound","textures/flight/"+name+".png");
    }

    private final float scale;
    private final Identifier[] textures;
    

    FlightRenderer(GuiGraphicsExtractor g,Identifier photo,List<UUID> gallery) {
        scale=g.guiHeight()/900f;
        textures=new Identifier[4+Math.min(4,gallery.size())];
        textures[0]=FrameboundWorldVfxRenderer.VFX_WHITE;
        textures[1]=SKY;
        textures[2]=BANK;
        textures[3]=photo==null?SKY:photo;
        for (int i=4;i<textures.length;i++) {
            var tex=ClientPhotoTextureManager.getLocal(gallery.get(i-4));
            textures[i]=tex;
        }
    }

    void draw(GuiGraphicsExtractor g,float progress,float seconds,boolean reverse) {
        g.nextStratum();
        new PaperFlight(this,900.0*g.guiWidth()/g.guiHeight(),progress,seconds,reverse,textures.length-4).paint();
    }
    public void triangle(int texture,int argb,Point a,Point b,Point c){
        if ((argb>>>24)==0 || textures[texture]==null)return;
        var mc=net.minecraft.client.Minecraft.getInstance();
        var tex=mc.getTextureManager().getTexture(textures[texture]);
        var setup=net.minecraft.client.gui.render.TextureSetup.singleTexture(tex.getTextureView(),tex.getSampler());
        mc.gameRenderer.gameRenderState().guiRenderState.addGuiElement(new Triangle(a,b,c,argb,scale,setup));
    }
    record Triangle(Point a,Point b,Point c,int color,float scale,net.minecraft.client.gui.render.TextureSetup textureSetup)
            implements net.minecraft.client.renderer.state.gui.GuiElementRenderState {
        public com.mojang.renderpearl.api.pipeline.RenderPipeline pipeline(){return net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED;}
        public net.minecraft.client.gui.navigation.ScreenRectangle scissorArea(){return null;}
        public net.minecraft.client.gui.navigation.ScreenRectangle bounds(){
            int x=(int)Math.floor(Math.min(a.x(),Math.min(b.x(),c.x()))*scale),y=(int)Math.floor(Math.min(a.y(),Math.min(b.y(),c.y()))*scale);
            return new net.minecraft.client.gui.navigation.ScreenRectangle(x,y,1+(int)Math.ceil(Math.max(a.x(),Math.max(b.x(),c.x()))*scale)-x,1+(int)Math.ceil(Math.max(a.y(),Math.max(b.y(),c.y()))*scale)-y);
        }
        public void buildVertices(VertexConsumer out){
            for(Point p:new Point[]{a,b,c,c})out.addVertex((float)p.x()*scale,(float)p.y()*scale,0).setUv((float)p.u(),(float)p.v()).setColor(color);
        }
    }
}