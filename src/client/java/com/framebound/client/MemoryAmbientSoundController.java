package com.framebound.client;

import com.framebound.MemoryAmbientProfile;
import com.framebound.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Smoothly fades and loops gentle CC0 biome/weather ambient soundscapes
 * while the player is inside a memory painting.
 */
public final class MemoryAmbientSoundController {
    private static AmbientLoopSoundInstance primaryTrack = null;
    private static AmbientLoopSoundInstance overlayTrack = null;
    private static final List<AmbientLoopSoundInstance> FADING_TRACKS = new ArrayList<>();

    private MemoryAmbientSoundController() {
    }

    public static void tick(Minecraft mc) {
        if (mc == null) {
            return;
        }
        SoundManager soundManager = mc.getSoundManager();
        cleanFinishedFading(soundManager);

        if (mc.player == null || mc.level == null || !MemoryAtmosphereClient.shouldFreezeAtmosphere(mc.level)) {
            fadeOutTrack(primaryTrack);
            primaryTrack = null;
            fadeOutTrack(overlayTrack);
            overlayTrack = null;
            return;
        }

        MemoryAmbientProfile.AmbientSelection selection = MemoryAmbientProfile.selectFor(
                MemoryAtmosphereClient.getBiomeId(),
                MemoryAtmosphereClient.getFixedDayTime(),
                MemoryAtmosphereClient.getRainLevel(),
                MemoryAtmosphereClient.getWeatherMode()
        );
        float edgeScale = 1.0f - MemoryAtmosphereClient.getEdgeProximity(mc.player) * 0.45f;
        if (mc.isPaused()) {
            edgeScale = 0.0f;
        }

        primaryTrack = syncTrack(soundManager, primaryTrack, selection.primary(), selection.primaryVolume() * edgeScale);
        if (selection.overlay() != null && selection.overlayVolume() > 0.005f) {
            overlayTrack = syncTrack(soundManager, overlayTrack, selection.overlay(), selection.overlayVolume() * edgeScale);
        } else {
            fadeOutTrack(overlayTrack);
            overlayTrack = null;
        }
    }

    private static AmbientLoopSoundInstance syncTrack(
            SoundManager soundManager,
            AmbientLoopSoundInstance current,
            MemoryAmbientProfile desiredProfile,
            float targetVolume
    ) {
        if (desiredProfile == null) {
            fadeOutTrack(current);
            return null;
        }
        if (current != null && current.profile == desiredProfile && !current.isStopped() && soundManager.isActive(current)) {
            current.setTargetVolume(targetVolume);
            return current;
        }

        if (current != null && !current.isStopped()) {
            fadeOutTrack(current);
        }

        AmbientLoopSoundInstance created = new AmbientLoopSoundInstance(desiredProfile, targetVolume);
        soundManager.play(created);
        return created;
    }

    private static void fadeOutTrack(AmbientLoopSoundInstance track) {
        if (track == null || track.isStopped()) {
            return;
        }
        track.beginFadeOut();
        if (!FADING_TRACKS.contains(track)) {
            FADING_TRACKS.add(track);
        }
    }

    private static void cleanFinishedFading(SoundManager soundManager) {
        Iterator<AmbientLoopSoundInstance> it = FADING_TRACKS.iterator();
        while (it.hasNext()) {
            AmbientLoopSoundInstance track = it.next();
            if (track.isStopped() || !soundManager.isActive(track)) {
                it.remove();
            }
        }
    }

    public static void stopAll() {
        Minecraft mc = Minecraft.getInstance();
        SoundManager soundManager = mc.getSoundManager();
        if (primaryTrack != null) {
            soundManager.stop(primaryTrack);
            primaryTrack = null;
        }
        if (overlayTrack != null) {
            soundManager.stop(overlayTrack);
            overlayTrack = null;
        }
        for (AmbientLoopSoundInstance track : FADING_TRACKS) {
            soundManager.stop(track);
        }
        FADING_TRACKS.clear();
    }

    private static final class AmbientLoopSoundInstance extends AbstractTickableSoundInstance {
        private static final float FADE_STEP = 0.008f;

        private final MemoryAmbientProfile profile;
        private float targetVolume;
        private boolean fadingOut = false;

        AmbientLoopSoundInstance(MemoryAmbientProfile profile, float initialTargetVolume) {
            super(ModSounds.resolveAmbient(profile), SoundSource.AMBIENT, RandomSource.create());
            this.profile = profile;
            this.targetVolume = initialTargetVolume;
            this.volume = 0.001f;
            this.looping = true;
            this.attenuation = SoundInstance.Attenuation.NONE;
            this.relative = true;
        }

        void setTargetVolume(float targetVolume) {
            this.targetVolume = Math.max(0.001f, Math.min(1.0f, targetVolume));
            this.fadingOut = false;
        }

        void beginFadeOut() {
            this.fadingOut = true;
            this.targetVolume = 0.0f;
        }

        @Override
        public boolean canStartSilent() {
            return true;
        }

        @Override
        public void tick() {
            if (this.fadingOut) {
                this.volume -= FADE_STEP;
                if (this.volume <= 0.002f) {
                    this.volume = 0.0f;
                    this.stop();
                }
                return;
            }

            if (this.volume < this.targetVolume) {
                this.volume = Math.min(this.targetVolume, this.volume + FADE_STEP);
            } else if (this.volume > this.targetVolume) {
                this.volume = Math.max(this.targetVolume, this.volume - FADE_STEP);
            }
        }
    }
}
