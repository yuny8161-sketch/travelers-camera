package com.framebound.client;

import com.framebound.*;
import com.framebound.entity.*;
import com.framebound.network.*;
import com.framebound.world.Passage.Source;
import com.framebound.world.PhotoEntryTransitionMath.*;
import static com.framebound.world.PhotoEntryTransitionMath.*;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.ClipContext;
import java.util.List;
import java.util.UUID;

public final class PhotoEntryTransitionClient {
    private static PhotoEntryTransitionClient current;
    private static int cooldown;
    private static boolean latch;
    private static long suppressUntil;
    private static boolean suppressBack;
    private final UUID id;
    private final Rect start;
    private final int duration;
    private final Runnable send;
    private final InteractionHand hand;
    private final boolean back;
    private final long began = Util.getMillis();
    private long sent, revealAt, lowered;
    private float raised;
    private int stable;
    private boolean arrived, chimed;
    private record WallPath(Vec3 origin, Vec3 delta, Vec3 lateral) {}
    private WallPath wall;
    private Phase phase = Phase.APPROACH;

    private PhotoEntryTransitionClient(UUID id, Rect start, int duration, InteractionHand hand, Runnable send) {
        this.id=id;
        this.start=start==null && id!=null ? new Rect(0,0,1,1) : start;
        this.duration=duration;
        this.hand=hand;
        this.send=send;
        back=id==null;
        if (!back) ClientPhotoTextureManager.getOrRequest(id);
    }

    public static boolean active() { return current!=null; }
    public static boolean busy() { return active() || latch || TravelClient.playing(); }
    public static boolean lockMovement() {
        return active() && (current.wall!=null || current.phase!=Phase.APPROACH) && hideHands();
    }
    public static boolean hideHands() {
        return active() && !PassageOptions.mode.equals("OFF") && (current.phase!=Phase.REVEAL_FADE_OUT || current.opacity()>.5f);
    }
    public static void disconnect() {
        current=null;
        latch=false;
        cooldown=0;
        suppressUntil=0;
    }

    public static void fromPage(PhotoMetadata photo, Source source, List<PhotoMetadata> album, Rect rect, Runnable action) {
        if (active()) return;
        if (!PassageOptions.mode.equals("AUTO") || !PassageOptions.albumEnabled()) {
            TravelClient.enter(photo,source,FrameStyle.WOOD,false,album,action);
            return;
        }
        current=new PhotoEntryTransitionClient(photo.photoId(),rect,500,null,action);
        Minecraft.getInstance().setScreen(null);
    }

    public static void beginFromWallFrame(PhotoFrameEntity frame, boolean walk) {
        var photo=frame.getPhotoMetadata();
        if (busy() || photo==null || frame.isBridgePortal() || CameraViewfinderClient.isPanoramaCapturing()) return;
        int entityId=frame.getId();
        Runnable action=()->ClientPlayNetworking.send(new ModPayloads.EnterFramePhotoPayload(entityId,photo.photoId(),walk));
        if (!PassageOptions.mode.equals("AUTO")) {
            TravelClient.enter(photo,Source.FRAME,frame.getFrameStyle(),frame.isPortalView(),List.of(),action);
            return;
        }
        var mc=Minecraft.getInstance();
        var camera=mc.gameRenderer.getMainCamera();
        Vec3 origin=camera.getPosition();
        Vec3 normal=Vec3.atLowerCornerOf(frame.getDirection().getNormal());
        Vec3 center=frame.getBoundingBox().getCenter();
        Vec3 aim=Vec3.directionFromRotation(camera.getXRot(),camera.getYRot());
        double distance=origin.subtract(center).dot(normal);
        double depth=cameraTravel(distance);
        // Keep the crosshair's point on the canvas, with a gentle correction towards its centre.
        Vec3 target=origin.add(aim.scale(depth/Math.max(.35,-aim.dot(normal))));
        Vec3 correction=center.subtract(target);
        target=target.add(correction.subtract(normal.scale(correction.dot(normal))).scale(.18));
        Vec3 delta=target.subtract(origin);
        if (delta.length()>1.55) delta=delta.normalize().scale(1.55);
        var hit=mc.level.clip(new ClipContext(origin,origin.add(delta),ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE,mc.player));
        if (hit.getType()==net.minecraft.world.phys.HitResult.Type.BLOCK)
            delta=delta.normalize().scale(Math.max(0,origin.distanceTo(hit.getLocation())-.16));
        current=new PhotoEntryTransitionClient(photo.photoId(),null,960,null,action);
        current.wall=new WallPath(origin,delta,new Vec3(normal.z,0,-normal.x));
    }

    public static Vec3 wallCamera() {
        var a=current;
        if (a==null || a.wall==null || a.sent!=0 || CameraViewfinderClient.isPanoramaCapturing()) return null;
        var stride=steps(a.progress(Util.getMillis()));
        return a.wall.origin.add(a.wall.delta.scale(stride.forward()))
                .add(a.wall.lateral.scale(stride.sway())).add(0,stride.lift(),0);
    }

    public static void home() {
        if (active() || TravelClient.playing()) return;
        Runnable action=()->ClientPlayNetworking.send(new ModPayloads.ReturnOriginPayload());
        if (!PassageOptions.reverse || PassageOptions.mode.equals("OFF")) action.run();
        else current=new PhotoEntryTransitionClient(null,null,250,null,action);
        Minecraft.getInstance().setScreen(null);
    }

    public static void raise(InteractionHand hand, PhotoMetadata photo) {
        if (busy() || CameraViewfinderClient.isPanoramaCapturing()) return;
        var win=Minecraft.getInstance().getWindow();
        float w=win.getGuiScaledWidth(),h=win.getGuiScaledHeight();
        current=new PhotoEntryTransitionClient(photo.photoId(),new Rect(hand==InteractionHand.MAIN_HAND?w*.65f:w*.05f,
                h*.94f,w*.3f,w*.3f*9/16),850,hand,
                ()->ClientPlayNetworking.send(new ModPayloads.EnterPhotoPayload(false,hand.ordinal(),photo.photoId())));
    }

    public static void lower() {
        var a=current;
        if (a==null || a.hand==null || a.sent!=0 || a.lowered!=0) return;
        long now=Util.getMillis();
        if (now-a.began>=850) return;
        if (now-a.began<250) {
            current=null;
            var mc=Minecraft.getInstance();
            if (mc.screen==null && mc.player!=null && mc.player.isAlive() && !CameraViewfinderClient.isPanoramaCapturing())
                ClientBridge.get().openSinglePhoto(a.hand);
        } else {
            a.raised=a.progress(now);
            a.lowered=now;
        }
    }

    private float progress(long now) {
        if (lowered!=0) return raised*(1-ease((now-lowered)/240f));
        return Math.clamp((now-began)/(float)duration,0f,1f);
    }

    private float opacity() {
        if (phase==Phase.REVEAL_FADE_OUT) return alpha(Util.getMillis()-revealAt,back);
        float t=progress(Util.getMillis());
        if (wall!=null) return steps(t).dissolve();
        return back ? ease(t) : hand==null ? 1 : ease(t*3);
    }

    public static float fov() {
        var a=current;
        if (a==null || a.back || PassageOptions.mode.equals("OFF")) return 1;
        if (a.phase==Phase.APPROACH) return zoom(a.progress(Util.getMillis()),a.hand!=null);
        if (a.phase==Phase.REVEAL_FADE_OUT) return 1-.08f*a.opacity();
        float min=zoom(1,a.hand!=null);
        if (a.sent==0) return min;
        return min+(.92f-min)*ease((Util.getMillis()-a.sent)/200f);
    }

    public static void atmosphere(MemoryAtmospherePayload payload) {
        var a=current;
        if (a!=null && a.sent!=0 && (a.back ? !payload.active() : a.id.equals(payload.photoId())
                || (!payload.active() && payload.showBanner()))) a.arrived=true;
    }

    public static boolean confirm(boolean back) {
        if (back) cooldown=50;
        var a=current;
        if (a!=null && a.back==back && a.sent!=0) {
            a.arrived=true;
            return true;
        }
        return suppressBack==back && Util.getMillis()<suppressUntil;
    }

    public static void tick(Minecraft mc) {
        if (cooldown>0) cooldown--;
        if (!mc.options.keyUse.isDown()) latch=false;
        var p=mc.player;
        if (p==null || mc.level==null || !p.isAlive() || CameraViewfinderClient.isPanoramaCapturing()
                || CameraViewfinderClient.isActive() || (mc.screen!=null && !(mc.screen instanceof ReceivingLevelScreen))
                || InputConstants.isKeyDown(mc.getWindow().getWindow(),256)) {
            current=null;
            return;
        }
        var a=current;
        if (a==null) {
            if (!busy() && !HeldGearClient.active() && cooldown==0 && mc.screen==null && !p.isSpectator() && !p.isShiftKeyDown() && !p.isUsingItem())
                checkWalk(mc);
            return;
        }
        long now=Util.getMillis();
        if (a.lowered!=0) {
            if (now-a.lowered>=240) current=null;
            return;
        }
        if (a.hand!=null && a.sent==0) {
            if (PassageOptions.mode.equals("OFF") && now-a.began>=850) {
                latch=true;
                current=null;
                if (p.isUsingItem()) mc.gameMode.releaseUsingItem(p);
                a.send.run();
                return;
            }
            var data=p.getItemInHand(a.hand).get(ModDataComponents.PHOTO_DATA);
            if (data==null || !a.id.equals(data.photoId())) { current=null; return; }
            if (!mc.options.keyUse.isDown() && now-a.began<850) { lower(); return; }
            if (!a.chimed && now-a.began>=300) {
                a.chimed=true;
                p.playSound(SoundEvents.BOOK_PAGE_TURN,.18f,.9f);
            }
        }
        switch (a.phase) {
            case APPROACH -> {
                // Rendering arms the send only after a fully covered frame has been submitted.
                if (now-a.began>a.duration+1800) current=null;
            }
            case HOLD_AND_TELEPORT -> {
                a.sent=now;
                a.phase=Phase.WAIT_READY;
                suppressUntil=now+6000;
                suppressBack=a.back;
                latch=mc.options.keyUse.isDown();
                if (a.hand!=null && p.isUsingItem()) mc.gameMode.releaseUsingItem(p);
                a.send.run();
            }
            case WAIT_READY -> {
                Vec3 ahead=p.getEyePosition().add(p.getLookAngle().scale(2));
                boolean loaded=a.arrived && mc.screen==null && mc.level.hasChunk(p.getBlockX()>>4,p.getBlockZ()>>4)
                        && mc.level.hasChunk(((int)Math.floor(ahead.x))>>4,((int)Math.floor(ahead.z))>>4);
                a.stable=loaded ? a.stable+1 : 0;
                if (reveal(now-a.sent,a.stable)) {
                    a.phase=Phase.REVEAL_FADE_OUT;
                    a.revealAt=now;
                    if (a.back) cooldown=50;
                }
            }
            case REVEAL_FADE_OUT -> { if (a.opacity()<=0) current=null; }
        }
    }

    private static void checkWalk(Minecraft mc) {
        var p=mc.player;
        var body=p.getBoundingBox().getCenter();
        Vec3 input=new Vec3(p.input.leftImpulse,0,p.input.forwardImpulse).yRot(-p.getYRot()*(float)Math.PI/180);
        if (input.lengthSqr()<.001 && p.getDeltaMovement().horizontalDistanceSqr()<.001) return;
        for (var frame:mc.level.getEntitiesOfClass(PhotoFrameEntity.class,p.getBoundingBox().inflate(.7))) {
            Vec3 v=body.subtract(frame.getBoundingBox().getCenter());
            double width=frame.getFrameSize().widthBlocks();
            double height=frame.getFrameSize().heightBlocks();
            if (frame.isBridgePortal() || frame.getPhotoMetadata()==null
                    || (width<2 && height<2 && !frame.isPortalView())) continue;
            Vec3 n=Vec3.atLowerCornerOf(frame.getDirection().getNormal());
            double forward=Math.max(-input.dot(n),-p.getDeltaMovement().dot(n));
            if (!walk(true,p.isShiftKeyDown(),mc.screen!=null,cooldown,v.dot(n),v.x*n.z-v.z*n.x,
                    v.y,width,height,-p.getLookAngle().dot(n),forward)) continue;
            cooldown=50;
            beginFromWallFrame(frame,true);
            return;
        }
    }

    public static void render(GuiGraphics g) {
        var a=current;
        if (a==null || PassageOptions.mode.equals("OFF") || CameraViewfinderClient.isPanoramaCapturing()) return;
        int w=g.guiWidth(),h=g.guiHeight();
        float t=a.progress(Util.getMillis()),opacity=a.opacity();
        g.pose().pushPose();
        g.pose().translate(0,0,500);
        if (a.back) {
            // Successive translucent insets soften the periphery before the centre closes.
            int veil=((int)(255*opacity)<<24)|0x38291F;
            g.fill(0,0,w,h,veil);
            int edge=((int)(20*4*opacity*(1-opacity))<<24)|0x38291F;
            for (int i=1;i<=28;i++) {
                int x=w*i/80,y=h*i/80;
                g.fill(0,0,w,y,edge);
                g.fill(0,h-y,w,h,edge);
                g.fill(0,y,x,h-y,edge);
                g.fill(w-x,y,w,h-y,edge);
            }
        } else {
            var screen=new Rect(0,0,w,h);
            var rect=a.wall!=null ? screen : a.start.mix(screen,ease(t));
            var cover=rect.cover();
            if (t<1 && a.wall==null) g.fill(0,0,w,h,((int)(90*ease(t))<<24)|0x24190F);
            int x=(int)Math.floor(rect.x()),y=(int)Math.floor(rect.y());
            int right=(int)Math.ceil(rect.x()+rect.w()),bottom=(int)Math.ceil(rect.y()+rect.h());
            var tex=ClientPhotoTextureManager.getOrRequest(a.id);
            if (tex==null) g.fill(x,y,right,bottom,((int)(255*opacity)<<24)|0x665241);
            else {
                g.flush();
                g.enableScissor(x,y,right,bottom);
                g.pose().translate(cover.x(),cover.y(),0);
                g.pose().scale(cover.w(),cover.h(),1);
                RenderSystem.enableBlend();
                RenderSystem.defaultBlendFunc();
                RenderSystem.setShaderColor(1,1,1,opacity);
                g.blit(tex,0,0,1,1,0f,0f,1,1,1,1);
                RenderSystem.setShaderColor(1,1,1,1);
                RenderSystem.disableBlend();
                g.disableScissor();
            }
        }
        g.pose().popPose();
        if (a.phase==Phase.APPROACH && t>=1 && opacity>=1) a.phase=Phase.HOLD_AND_TELEPORT;
    }
}
