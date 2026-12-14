package com.framebound.client;

import com.framebound.*;
import com.framebound.entity.PhotoFrameEntity;
import com.framebound.item.TravelerAlbumItem;
import com.framebound.network.ModPayloads;
import com.framebound.world.Passage;
import com.framebound.world.Passage.*;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.util.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import java.util.*;

public final class TravelClient extends Screen {
    private static TravelClient active;
    private static UUID lastPhoto;
    private static Effect lastEffect;
    private static List<UUID> lastGallery = List.of();
    private static TravelClient skipped;
    private final Passage timeline;
    private final boolean quick;
    private SimpleSoundInstance cue;
    private final UUID id;
    private final Effect effect;
    private final boolean back;
    private Screen launchScreen;
    private static long silentEntryUntil;
    private final List<UUID> photos;
    private final Runnable send;
    private final long started = Util.getMillis();
    private boolean confirmed;

    private TravelClient(UUID id, Effect effect, boolean back, List<UUID> photos, Runnable send) {
        super(Component.translatable("travel.framebound.title"));
        this.id = id;
        this.effect = effect;
        this.back = back;
        this.photos = photos;
        this.send = send;
        if (!back && effect == Effect.FLIGHT) launchScreen = Minecraft.getInstance().gui.screen();
        quick = back || PassageOptions.revisit(id);
        timeline = new Passage(started,quick,!back && effect==Effect.FLIGHT);
    }

    public static void enter(PhotoMetadata photo, Source source, FrameStyle style, boolean portal,
                             List<PhotoMetadata> album, Runnable send) {
        if (active != null) return;
        silentEntryUntil = 0;
        if (PassageOptions.mode.equals("OFF") || (source!=Source.FRAME && !PassageOptions.albumEnabled())) {
            silentEntryUntil=Util.getMillis()+6000;
            lastPhoto=photo.photoId();
            lastGallery=List.of();
            lastEffect=null;
            send.run();
            Minecraft.getInstance().gui.setScreen(null);
            return;
        }
        Effect effect = PassageOptions.choose(Passage.auto(source,photo.kind(),style,portal));
        var gallery = new LinkedHashSet<UUID>();
        if (effect == Effect.STARS || effect == Effect.FLIGHT) {
            collect(gallery,album,photo.photoId());
            var player = Minecraft.getInstance().player;
            if (player != null) for (var stack : player.getInventory().getNonEquipmentItems()) {
                if (stack.is(ModItems.TRAVELER_ALBUM)) collect(gallery,TravelerAlbumItem.getPhotos(stack),photo.photoId());
                if (gallery.size() >= 8) break;
            }
        }
        if (effect == Effect.FLIGHT) gallery = new LinkedHashSet<>(gallery.stream().limit(4).toList());
        gallery.forEach(ClientPhotoTextureManager::getOrRequest);
        ClientPhotoTextureManager.getOrRequest(photo.photoId());
        show(new TravelClient(photo.photoId(),effect,false,List.copyOf(gallery),send));
    }

    private static void collect(Set<UUID> ids, List<PhotoMetadata> photos, UUID target) {
        for (var photo : photos) {
            if (ids.size() >= 8) break;
            if (!target.equals(photo.photoId())) ids.add(photo.photoId());
        }
    }

    private static TravelClient returnTrip(Runnable send) {
        UUID photo = MemoryAtmosphereClient.getActivePhotoId();
        if (photo == null) photo = lastPhoto;
        if (photo != null) ClientPhotoTextureManager.getOrRequest(photo);
        var effect = lastEffect != null && (PassageOptions.mode.equals("AUTO") || PassageOptions.mode.equals("RANDOM")) ? lastEffect : PassageOptions.choose(Effect.MIRROR);
        return new TravelClient(photo,effect,true,lastGallery,send);
    }

    private static void show(TravelClient screen) {
        skipped = null;
        active = screen;
        var mc = Minecraft.getInstance();
        mc.gui.setScreen(screen);
        if (screen.effect == Effect.FLIGHT && !screen.quick) screen.playCue("takeoff");
        else if (mc.player != null) mc.player.playSound(SoundEvents.AMETHYST_BLOCK_CHIME,.48f,screen.back ? .8f : 1.25f);
    }

    private void playCue(String name) {
        var event = SoundEvent.createVariableRangeEvent(Identifier.fromNamespaceAndPath("framebound","flight."+name));
        cue = SimpleSoundInstance.forUI(event,1,.84f);
        Minecraft.getInstance().getSoundManager().play(cue);
    }

    public static boolean onTravel(boolean returning) {
        if (!returning && active==null && silentEntryUntil>Util.getMillis()) {
            silentEntryUntil=0;
            return true;
        }
        if (PassageOptions.mode.equals("OFF") || (returning && !PassageOptions.reverse)) return true;
        if (skipped != null && skipped.back == returning && !skipped.timeline.expired(Util.getMillis())) {
            skipped.remember();
            skipped = null;
            return true;
        }
        if (active == null && returning) {
            active = returnTrip(() -> {});
            active.timeline.send(Util.getMillis(),true);
        }
        if (active == null || active.back != returning || !active.timeline.waiting()) return false;
        active.confirmed = true;
        active.remember();
        return true;
    }

    private void remember() {
        if (!back) {
            lastPhoto = id;
            lastEffect = effect;
            lastGallery = photos;
            PassageOptions.mark(id);
        }
    }

    public static void update(Minecraft mc) {
        if (skipped != null && skipped.timeline.expired(Util.getMillis())) skipped = null;
        TravelClient a = active;
        if (a == null) return;
        if (mc.getConnection() == null || (mc.player != null && !mc.player.isAlive())) {
            stop();
            return;
        }
        long now = Util.getMillis();
        if (a.timeline.expired(now) && !a.confirmed) {
            stop();
            return;
        }
        if (mc.gui.screen() instanceof LevelLoadingScreen) return;
        if (mc.gui.screen() != null && mc.gui.screen() != a) {
            stop();
            return;
        }
        if (mc.player == null || mc.level == null) return;
        if (a.confirmed && a.timeline.waiting()) {
            if (a.effect == Effect.FLIGHT && !a.quick) a.playCue("unfold");
            a.timeline.arrive(now);
        }
        if (a.timeline.progress(now) >= 1) {
            stop();
            return;
        }
        if (mc.gui.screen() == null) mc.gui.setScreen(a);
        if (a.timeline.send(now,false)) a.send.run();
    }

    private static void stop() {
        var previous = active;
        active = null;
        var mc = Minecraft.getInstance();
        if (previous != null && previous.cue != null) mc.getSoundManager().stop(previous.cue);
        if (previous != null && mc.gui.screen() == previous) mc.gui.setScreen(null);
    }

    public static void disconnect() {
        active = null;
        silentEntryUntil = 0;
        lastPhoto = null;
        lastEffect = null;
        lastGallery = List.of();
        skipped = null;
    }

    @Override public void onClose() {
        if (active != this) return;
        if (timeline.send(Util.getMillis(),true)) send.run();
        if (active == this && timeline.waiting() && !confirmed) skipped = this;
        stop();
    }

    @Override public boolean isPauseScreen() { return false; }

    public static float fov() {
        if (active == null) return 1;
        float p = active.timeline.progress(Util.getMillis());
        return 1f - (active.back ? -.09f : .16f) * (float)Math.sin(p*Math.PI);
    }

    public static boolean playing() { return active != null; }

    public static void loading(GuiGraphicsExtractor g) {
        if (active != null) active.paint(g,true);
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g,int mx,int my,float partial) {
        paint(g,false);
    }

    private void paint(GuiGraphicsExtractor g, boolean loading) {
        long now = Util.getMillis();
        var texture = id == null ? null : ClientPhotoTextureManager.getLocal(id);
        float p = timeline.progress(now);
        if (effect == Effect.FLIGHT) {
            if (p >= .09f) launchScreen = null;
            if (launchScreen != null && !loading && launchScreen.width == g.guiWidth() && launchScreen.height == g.guiHeight()) {
                launchScreen.extractRenderState(g,-2000,-2000,0);
            }
            new FlightRenderer(g,texture,photos).draw(g,p,(now-started)*.001f,back);
        } else {
            PassageArt.draw(g,effect,p,back,texture,photos,(now-started)*.001f);
        }
        if (!loading && (effect != Effect.FLIGHT || now-started > 6500) && now-started > 450 && timeline.progress(now) < .76f) {
            g.centeredText(Minecraft.getInstance().font,Component.translatable("travel.framebound.skip"),
                    g.guiWidth()/2,g.guiHeight()-19,0xDDFBE8BB);
        }
    }
}
