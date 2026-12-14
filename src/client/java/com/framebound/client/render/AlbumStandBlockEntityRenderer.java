package com.framebound.client.render;

import com.framebound.FrameboundMod;
import com.framebound.block.AlbumStandBlock;
import com.framebound.block.AlbumStandBlockEntity;
import com.framebound.client.CameraViewfinderClient;
import com.framebound.client.ClientPhotoTextureManager;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.framebound.client.render.SceneBuffers;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.resources.Identifier;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.renderer.LevelRenderer;

/** Model units relative to the upper face of the south-facing reading desk. */
public class AlbumStandBlockEntityRenderer implements BlockEntityRenderer<AlbumStandBlockEntity,AlbumStandBlockEntityRenderer.State> {
    private static final Identifier BOOK =
            Identifier.fromNamespaceAndPath(FrameboundMod.MOD_ID, "textures/entity/open_album.png");
    private static final float[] X = {-6.125f,-5.125f,-3.125f,-1.125f,-.125f,.125f,1.125f,3.125f,5.125f,6.125f};
    private static final float[] Y = {.86f,1.01f,1.14f,1.02f,.69f,.69f,1.02f,1.14f,1.01f,.86f};

    public AlbumStandBlockEntityRenderer(BlockEntityRendererProvider.Context context) {}

    // The collision shape uses horizontal slices. Draw the selection lines in model space instead.
    public static boolean outline(LevelRenderContext context, net.minecraft.client.renderer.state.level.BlockOutlineRenderState hit) {
        var camera=context.levelState().cameraRenderState.pos;
        var state=net.minecraft.client.Minecraft.getInstance().level.getBlockState(hit.pos());
        if (!(state.getBlock() instanceof AlbumStandBlock)) return true;
        if (CameraViewfinderClient.isPanoramaCapturing() || CameraViewfinderClient.isActive()) return false;
        var stack = context.poseStack();
        var buffers = new SceneBuffers(context.submitNodeCollector());
        if (stack == null || buffers == null) return true;
        var lines = buffers.getBuffer(net.minecraft.client.renderer.rendertype.RenderTypes.lines());
        var pos = hit.pos();
        stack.pushPose();
        try {
            stack.translate(pos.getX() + .5 - camera.x, pos.getY() - camera.y,
                    pos.getZ() + .5 - camera.z);
            stack.rotate(Axis.YP.rotationDegrees(-state.getValue(AlbumStandBlock.FACING).toYRot()));
            stack.scale(1/16f, 1/16f, 1/16f);
            outlineBox(stack, lines, -6.5, 0, -6.5, 6.5, 1.5, 6.5);
            outlineBox(stack, lines, -5.75, 1.5, -5.75, 5.75, 2.25, 5.75);
            outlineBox(stack, lines, -4, 2.25, -4, 4, 3.5, 4);
            outlineBox(stack, lines, -2.75, 3.5, -2.75, 2.75, 8.5, 2.75);
            outlineBox(stack, lines, -3.5, 8.5, -3.5, 3.5, 9.25, 3.5);
            deskRotation(stack);
            outlineBox(stack, lines, -7, -1.25, -6, 7, .25, 6);
            outlineBox(stack, lines, -6.5, .25, 5, 6.5, 1, 5.75);
            if (state.getValue(AlbumStandBlock.HAS_ALBUM))
                outlineBox(stack, lines, -6.4, 0, -4.85, 6.4, 1.14, 5);
        } finally {
            stack.popPose();
        }
        return false;
    }

    private static void outlineBox(PoseStack stack, VertexConsumer lines, double x, double y, double z,
                                   double x2, double y2, double z2) {
        for(int axis=0;axis<3;axis++) for(int i=0;i<4;i++) {
            double[] low={x,y,z}, high={x2,y2,z2};
            int a=(axis+1)%3,b=(axis+2)%3;
            if((i&1)!=0) low[a]=high[a];
            if((i&2)!=0) low[b]=high[b];
            for(int j=0;j<2;j++){
                if(j==1)low[axis]=high[axis];
                lines.addVertex(stack.last(),(float)low[0],(float)low[1],(float)low[2]).setColor(0x66000000)
                     .setNormal(stack.last(),axis==0?1:0,axis==1?1:0,axis==2?1:0).setLineWidth(2);
            }
        }
    }

    private static void deskRotation(PoseStack stack) {
        stack.translate(0, AlbumStandBlock.DESK_Y, 0);
        stack.rotate(Axis.XP.rotationDegrees(AlbumStandBlock.TILT));
    }

    public static final class State extends net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState {
        AlbumStandBlockEntity stand;
    }
    @Override public State createRenderState(){return new State();}
    @Override public void extractRenderState(AlbumStandBlockEntity stand,State state,float tick,net.minecraft.world.phys.Vec3 eye,net.minecraft.client.renderer.feature.ModelFeatureRenderer.CrumblingOverlay overlay){
        BlockEntityRenderer.super.extractRenderState(stand,state,tick,eye,overlay);
        state.stand=stand;
    }
    @Override public void submit(State state,PoseStack stack,net.minecraft.client.renderer.SubmitNodeCollector nodes,net.minecraft.client.renderer.state.level.CameraRenderState camera){
        render(state.stand,0,stack,new SceneBuffers(nodes),state.lightCoords,net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY);
    }
    private void render(AlbumStandBlockEntity stand, float tick, PoseStack stack,
                       SceneBuffers buffers, int light, int overlay) {
        if (!stand.hasAlbum() || CameraViewfinderClient.isPanoramaCapturing()) return;
        var facing=stand.getBlockState().getValue(AlbumStandBlock.FACING);
        stack.pushPose();
        stack.translate(.5,0,.5);
        stack.rotate(Axis.YP.rotationDegrees(-facing.toYRot()));
        stack.scale(1/16f,1/16f,1/16f);
        deskRotation(stack);
        var mesh=new Mesh(buffers.getBuffer(net.minecraft.client.renderer.rendertype.RenderTypes.entityTranslucent(BOOK)),stack.last(),light,overlay);
        mesh.box(-6.4f,6.4f,-4.85f,5,0,.3f,72);
        mesh.box(-.125f,.125f,-4.52f,4.52f,.3f,.67f,92);
        for (int i=0;i<9;i++) {
            if (i==4) continue;
            float u=i<4 ? (X[i]+6.125f)*8 : 48+(X[i]-.125f)*8;
            float end=u+8*(X[i+1]-X[i]);
            mesh.segment(X[i],X[i+1],-4.5f,4.5f,.3f,Y[i],Y[i+1],u,0,end,72,80,
                    i==0 || i==5,i==3 || i==8);
        }
        // Bookmark emerges from the gutter and lies across the lip.
        mesh.box(-.2f,.2f,4.52f,5,.3f,1.04f,100);
        mesh.box(-.2f,.2f,5,5.82f,1f,1.09f,100);
        mesh.box(-.2f,.2f,5.82f,5.91f,1f,1.09f,110);
        var cover=stand.getCoverPhoto();
        var photo=cover==null ? null : ClientPhotoTextureManager.getOrRequest(cover.photoId());
        if (photo!=null) {
            var image=new Mesh(buffers.getBuffer(net.minecraft.client.renderer.rendertype.RenderTypes.entityTranslucent(photo)),stack.last(),light,overlay);
            // Left-page opening is [8,18]..[40,36] in the 128px atlas.
            for (int i=1;i<=2;i++) {
                float lift=.002f*16;
                image.top(X[i],X[i+1],-2.25f,0,Y[i]+lift,Y[i+1]+lift,(i-1)*64,0,i*64,128);
            }
        }
        stack.popPose();
    }

    private record Mesh(VertexConsumer buffer, PoseStack.Pose pose, int light, int overlay) {
        void box(float l,float r,float n,float s,float b,float h,int row) {
            segment(l,r,n,s,b,h,h,0,row,80,row+6,row,true,true);
        }

        void top(float l,float r,float n,float s,float a,float b,float u,float v,float U,float V) {
            float slope=(a-b)/(r-l);
            float ny=(float)(1/Math.sqrt(1+slope*slope));
            float nx=slope*ny;
            point(l,a,n,u,v,nx,ny,0);
            point(l,a,s,u,V,nx,ny,0);
            point(r,b,s,U,V,nx,ny,0);
            point(r,b,n,U,v,nx,ny,0);
        }

        void segment(float l,float r,float n,float s,float floor,float a,float b,
                     float u,float v,float U,float V,int edge,boolean left,boolean right) {
            top(l,r,n,s,a,b,u,v,U,V);
            point(l,floor,n,u,v,0,-1,0);
            point(r,floor,n,U,v,0,-1,0);
            point(r,floor,s,U,V,0,-1,0);
            point(l,floor,s,u,V,0,-1,0);
            for (int sign=-1;sign<=1;sign+=2) {
                boolean front=sign>0;
                float z=front?s:n, x0=front?l:r, x1=front?r:l;
                point(x0,front?a:b,z,u,edge,0,0,sign);
                point(x0,floor,z,u,edge+6,0,0,sign);
                point(x1,floor,z,U,edge+6,0,0,sign);
                point(x1,front?b:a,z,U,edge,0,0,sign);
            }
            if (left) side(l,n,s,floor,a,edge,-1);
            if (right) side(r,s,n,floor,b,edge,1);
        }

        void side(float x,float z0,float z1,float bottom,float top,int edge,int sign) {
            point(x,top,z0,0,edge,sign,0,0);
            point(x,bottom,z0,0,edge+6,sign,0,0);
            point(x,bottom,z1,72,edge+6,sign,0,0);
            point(x,top,z1,72,edge,sign,0,0);
        }

        void point(float x,float y,float z,float u,float v,float nx,float ny,float nz) {
            buffer.addVertex(pose.pose(),x,y,z).setColor(255,255,255,255).setUv(u/128,v/128)
                    .setOverlay(overlay).setLight(light).setNormal(pose,nx,ny,nz);
        }
    }
}
