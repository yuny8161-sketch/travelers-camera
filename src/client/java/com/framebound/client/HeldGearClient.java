package com.framebound.client;

import com.framebound.AlbumFilter;
import com.framebound.ModItems;
import com.framebound.client.gui.AlbumScreen;
import com.framebound.item.TravelerAlbumItem;
import com.framebound.world.HandMotion;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

import java.util.UUID;

public final class HeldGearClient {
    private static final ResourceLocation BODY = asset("item/album_body");
    private static final ResourceLocation COVER = asset("item/album_cover");
    private static final ResourceLocation CLASP = asset("item/album_clasp");
    private static final ResourceLocation PAPER = asset("textures/entity/open_album.png");
    private static HeldGearClient action;
    private static boolean waitRelease;
    private static long finderOpened;
    private final InteractionHand hand;
    private final boolean camera;
    private final long start = Util.getMillis();
    private UUID photo;
    private boolean clicked, turned, queuedShot;

    private static ResourceLocation asset(String path) {
        return ResourceLocation.fromNamespaceAndPath("framebound", path);
    }

    public static void register() {
        ModelLoadingPlugin.register(context -> context.addModels(BODY,COVER,CLASP));
    }

    private HeldGearClient(InteractionHand hand, boolean camera, ItemStack stack) {
        this.hand=hand;
        this.camera=camera;
        if (!camera) {
            var photos=AlbumFilter.filterAndSort(TravelerAlbumItem.getPhotos(stack),AlbumFilter.ALL);
            if (!photos.isEmpty()) {
                photo=photos.getFirst().photoId();
                ClientPhotoTextureManager.getOrRequest(photo);
            }
        }
    }

    public static void begin(InteractionHand hand, boolean camera) {
        var mc=Minecraft.getInstance();
        if (mc.player==null || mc.screen!=null || action!=null || CameraViewfinderClient.isPanoramaCapturing()
                || PhotoEntryTransitionClient.busy()) return;
        if (camera && CameraViewfinderClient.isActive()) {
            CameraViewfinderClient.onCameraRightClick(hand);
            return;
        }
        if (!mc.options.getCameraType().isFirstPerson() || mc.options.hideGui) {
            if (camera) { waitRelease=true; CameraViewfinderClient.onCameraRightClick(hand); }
            else mc.setScreen(new AlbumScreen(hand));
            return;
        }
        action=new HeldGearClient(hand,camera,mc.player.getItemInHand(hand));
        waitRelease=true;
    }

    public static boolean active() { return action!=null; }

    public static boolean interceptUse() {
        if (action!=null && action.camera && !waitRelease) {
            action.queuedShot=true;
            waitRelease=true;
        }
        if (action!=null || waitRelease || CameraViewfinderClient.isPanoramaCapturing()) return true;
        if (!CameraViewfinderClient.isActive()) return false;
        waitRelease=true;
        CameraViewfinderClient.shutter();
        return true;
    }

    public static void reset() {
        action=null;
        waitRelease=false;
        finderOpened=0;
    }

    public static void tick(Minecraft mc) {
        if (!mc.options.keyUse.isDown()) waitRelease=false;
        var a=action;
        if (a==null) return;
        var p=mc.player;
        if (p==null || !p.isAlive() || mc.screen!=null || mc.level==null || CameraViewfinderClient.isPanoramaCapturing()
                || PhotoEntryTransitionClient.active() || TravelClient.playing() || !mc.options.getCameraType().isFirstPerson()
                || !p.getItemInHand(a.hand).is(a.camera?ModItems.CAMERA:ModItems.TRAVELER_ALBUM)
                || (a.camera && (p.isShiftKeyDown() || MemoryAtmosphereClient.isInMemoryWorld(mc.level)))) {
            reset();
            return;
        }
        long now=Util.getMillis(), elapsed=now-a.start;
        if (!a.clicked && elapsed>=185) {
            a.clicked=true;
            p.playSound(SoundEvents.TRIPWIRE_CLICK_ON,.16f,a.camera?1.3f:1.65f);
        }
        if (!a.camera && !a.turned && elapsed>=360) {
            a.turned=true;
            p.playSound(SoundEvents.BOOK_PAGE_TURN,.42f,1.08f);
        }
        if (elapsed<(a.camera?HandMotion.AIM_MS:HandMotion.READ_MS)) return;
        action=null;
        if (a.camera) {
            finderOpened=now;
            CameraViewfinderClient.onCameraRightClick(a.hand);
            if (a.queuedShot && CameraViewfinderClient.isActive()) CameraViewfinderClient.onCameraRightClick(a.hand);
        } else mc.setScreen(AlbumScreen.alreadyOpen(a.hand));
    }

    public static void finderVeil(GuiGraphics g) {
        long now=Util.getMillis();
        float strength;
        if (action!=null && action.camera) strength=(now-action.start-HandMotion.AIM_MS+95)/95f;
        else if (finderOpened!=0 && CameraViewfinderClient.isActive()) strength=1-(now-finderOpened)/125f;
        else return;
        if (strength>0) g.fill(0,0,g.guiWidth(),g.guiHeight(),(Math.round(Math.min(1,strength)*236)<<24)|0x101821);
    }

    public static boolean draw(PoseStack pose, MultiBufferSource.BufferSource buffers, int light) {
        var a=action;
        var mc=Minecraft.getInstance();
        if (a==null || mc.player==null || mc.screen!=null || CameraViewfinderClient.isPanoramaCapturing()
                || !mc.options.getCameraType().isFirstPerson()) return false;
        var stack=mc.player.getItemInHand(a.hand);
        if (!stack.is(a.camera?ModItems.CAMERA:ModItems.TRAVELER_ALBUM)) return false;
        int side=(a.hand==InteractionHand.MAIN_HAND)==(mc.player.getMainArm()==HumanoidArm.RIGHT)?1:-1;
        long time=Util.getMillis()-a.start;
        var m=a.camera?HandMotion.aim(time,side):HandMotion.read(time,side);
        pose.pushPose();
        pose.translate(m.x(),m.y(),m.z());
        pose.mulPose(Axis.XP.rotationDegrees(m.pitch()));
        pose.mulPose(Axis.YP.rotationDegrees(m.yaw()));
        pose.mulPose(Axis.ZP.rotationDegrees(m.roll()));
        pose.scale(m.scale(),m.scale(),m.scale());
        if (a.camera) {
            mc.getItemRenderer().renderStatic(stack,ItemDisplayContext.NONE,light,OverlayTexture.NO_OVERLAY,
                    pose,buffers,mc.level,0);
        } else drawBook(stack,pose,buffers,light,m.latch(),m.opening(),a.photo);
        pose.popPose();
        buffers.endBatch();
        return true;
    }

    private static void part(ResourceLocation model,ItemStack stack,PoseStack pose,MultiBufferSource buffers,int light) {
        var mc=Minecraft.getInstance();
        mc.getItemRenderer().render(stack,ItemDisplayContext.NONE,false,pose,buffers,light,
                OverlayTexture.NO_OVERLAY,mc.getModelManager().getModel(model));
    }

    public static void drawBook(ItemStack stack,PoseStack pose,MultiBufferSource buffers,int light,
                                float latch,float opening,UUID photo) {
        part(BODY,stack,pose,buffers,light);
        pose.pushPose();
        // Fold the released clasp behind the back board so it clears the reading area.
        hinge(pose,13.5f,6,208*latch);
        part(CLASP,stack,pose,buffers,light);
        pose.popPose();
        if (opening>.01f)
            sheet(pose,buffers,light,PAPER,3.25f,13,2.25f,14.25f,9.27f,48,0,96,72);
        pose.pushPose();
        pose.translate(0,0,.065f*opening);
        hinge(pose,2.5f,9.25f,-180*opening);
        part(COVER,stack,pose,buffers,light);
        if (opening>.01f) {
            sheet(pose,buffers,light,PAPER,12.75f,3,2.25f,14.25f,9.22f,0,0,48,72);
            var tex=photo==null?null:ClientPhotoTextureManager.getOrRequest(photo);
            if (tex!=null) sheet(pose,buffers,light,tex,11.125f,4.625f,8.421875f,12.078125f,9.18f,0,0,128,128);
        }
        pose.popPose();
    }

    private static void hinge(PoseStack pose,float x,float z,float degrees) {
        pose.translate((x-8)/16,0,(z-8)/16);
        pose.mulPose(Axis.YP.rotationDegrees(degrees));
        pose.translate((8-x)/16,0,(8-z)/16);
    }

    private static void sheet(PoseStack pose,MultiBufferSource buffers,int light,ResourceLocation tex,
                              float left,float right,float bottom,float top,float z,int u,int v,int endU,int endV) {
        var vc=buffers.getBuffer(RenderType.entityTranslucent(tex));
        for (int i=0;i<4;i++) {
            boolean first=i<2, high=i==0 || i==3;
            vc.addVertex(pose.last().pose(),((first?left:right)-8)/16,((high?top:bottom)-8)/16,(z-8)/16)
                    .setColor(255,255,255,255).setUv((first?u:endU)/128f,(high?v:endV)/128f)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose.last(),0,0,left<right?1:-1);
        }
    }
}
