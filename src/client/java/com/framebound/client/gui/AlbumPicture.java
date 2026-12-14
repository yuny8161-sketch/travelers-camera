package com.framebound.client.gui;

import com.framebound.client.HeldGearClient;
import com.framebound.client.render.SceneBuffers;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import net.minecraft.world.item.ItemStack;
import java.util.UUID;

public final class AlbumPicture extends PictureInPictureRenderer<AlbumPicture.State> {
    public record State(int x0,int y0,int x1,int y1,float scale,ItemStack item,UUID photo,float latch,float open) implements PictureInPictureRenderState {
        public ScreenRectangle scissorArea(){return null;}
        public ScreenRectangle bounds(){return new ScreenRectangle(x0,y0,x1-x0,y1-y0);}
    }
    public Class<State> getRenderStateClass(){return State.class;}
    protected String getTextureLabel(){return "Traveler album";}
    @Override
    protected float getTranslateY(int height, int guiScale) { return height * .5f; }

    protected void renderToTexture(State s,PoseStack pose, SubmitNodeCollector nodes){
        float tilt=1-s.open;
        // Map the book’s +Z cover toward the GUI camera while keeping the spine on the left.
        pose.scale(1,-1,-1);
        pose.rotate(Axis.XP.rotationDegrees(13*tilt));
        pose.rotate(Axis.YP.rotationDegrees(19*tilt));
        pose.rotate(Axis.ZP.rotationDegrees(-6*tilt));
        pose.translate(5.5f/16*s.open,.4375f/16,0);
        HeldGearClient.drawBook(s.item,pose,new SceneBuffers(nodes),net.minecraft.util.LightCoordsUtil.FULL_BRIGHT,s.latch,s.open,s.photo);
    }
}
