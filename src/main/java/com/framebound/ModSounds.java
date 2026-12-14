package com.framebound;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;

public final class ModSounds {
    public static final SoundEvent AMBIENT_BEACH = registerSound("ambient.beach");
    public static final SoundEvent AMBIENT_ARCTIC_WIND = registerSound("ambient.arctic_wind");
    public static final SoundEvent AMBIENT_WIND = registerSound("ambient.wind");
    public static final SoundEvent AMBIENT_DESERT_WIND = registerSound("ambient.desert_wind");
    public static final SoundEvent AMBIENT_JUNGLE = registerSound("ambient.jungle");
    public static final SoundEvent AMBIENT_FOREST = registerSound("ambient.forest");
    public static final SoundEvent AMBIENT_CRICKETS = registerSound("ambient.crickets");
    public static final SoundEvent AMBIENT_RAIN_CALM = registerSound("ambient.rain_calm");

    private ModSounds() {
    }

    private static SoundEvent registerSound(String name) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(FrameboundMod.MOD_ID, name);
        return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
    }

    public static SoundEvent resolveAmbient(MemoryAmbientProfile profile) {
        return switch (profile) {
            case BEACH -> AMBIENT_BEACH;
            case SNOW_MOUNTAIN -> AMBIENT_ARCTIC_WIND;
            case MOUNTAIN_WIND -> AMBIENT_WIND;
            case DESERT -> AMBIENT_DESERT_WIND;
            case JUNGLE -> AMBIENT_JUNGLE;
            case FOREST -> AMBIENT_FOREST;
            case NIGHT_CRICKETS -> AMBIENT_CRICKETS;
            case RAIN_CALM -> AMBIENT_RAIN_CALM;
        };
    }

    public static void register() {
        // Static initialization triggers registration
    }
}
