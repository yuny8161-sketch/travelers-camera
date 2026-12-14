package com.framebound.client;

import com.framebound.PhotoKind;
import com.framebound.network.ModPayloads;
import com.framebound.world.PhotoPulse;
import net.minecraft.util.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

import java.lang.ref.WeakReference;
import java.util.Set;
import java.util.UUID;

public final class PhotoAfterglow {
    private static PhotoAfterglow current;
    private final WeakReference<ClientLevel> world;
    private final UUID photo;
    private final PhotoKind mode;
    private Set<UUID> subjects;
    private long opens = -1;

    PhotoAfterglow(UUID photo, PhotoKind mode, int focus) {
        var level = Minecraft.getInstance().level;
        world = new WeakReference<>(level);
        this.photo = photo;
        this.mode = mode;
        subjects = mode == PhotoKind.LIVING && level != null && level.getEntity(focus) instanceof Mob mob
                ? Set.of(mob.getUUID()) : Set.of();
        current = this;
    }

    static void tick(Minecraft mc) {
        if (current == null) return;
        if (current.world.get() != mc.level || (current.opens >= 0 && Util.getMillis() - current.opens >= 1900)) {
            clear();
        }
    }

    static void clear() {
        current = null;
    }

    static void confirm(ModPayloads.PhotoSubjectsPayload packet) {
        if (current != null && current.mode == PhotoKind.LIVING && packet.photoId().equals(current.photo)) {
            current.subjects = Set.copyOf(packet.subjects());
        }
    }

    void finish(long openingTime) {
        opens = openingTime;
        current = this;
    }

    private float strength() {
        if (opens < 0 || CameraViewfinderClient.isActive() || CameraViewfinderClient.isPanoramaCapturing()
                || world.get() != Minecraft.getInstance().level) return 0;
        return PhotoPulse.strength(Util.getMillis() - opens, switch (mode) {
            case MEMORY -> 820;
            case WARP -> 1550;
            case LIVING -> 1900;
        });
    }

    public static float warp() {
        return current != null && current.mode == PhotoKind.WARP ? current.strength() : 0;
    }

    public static int tint(LivingEntity entity) {
        var shot = current;
        if (shot == null || !entity.isAlive() || entity.isInvisible() || entity.level() != shot.world.get()) return 0;
        boolean self = shot.mode == PhotoKind.WARP && entity == Minecraft.getInstance().player;
        if (!self && !(shot.mode == PhotoKind.LIVING && entity instanceof Mob && shot.subjects.contains(entity.getUUID()))) return 0;
        int alpha = Math.round(170 * shot.strength());
        return alpha == 0 ? 0 : (alpha << 24) | (self ? 0xBD86FF : 0x62FFAE);
    }

    void renderLight(GuiGraphicsExtractor g) {
        float power = strength();
        if (power <= 0) return;
        int w = g.guiWidth(), h = g.guiHeight();
        if (mode == PhotoKind.MEMORY) {
            g.fillGradient(0, 0, w, h, (Math.round(152*power)<<24) | 0xFFF2A4,
                    (Math.round(86*power)<<24) | 0xFFB327);
        } else if (mode == PhotoKind.WARP && Minecraft.getInstance().options.getCameraType().isFirstPerson()) {
            int purple = (Math.round(148*power)<<24) | 0xB47BFF;
            g.fillGradient(0, 0, w, h/5, purple, 0x00823CCF);
            g.fillGradient(0, h*2/3, w, h, 0x00823CCF, purple);
        }
    }
}
