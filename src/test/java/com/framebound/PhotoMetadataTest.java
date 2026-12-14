package com.framebound;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PhotoMetadataTest {
    @Test
    void withTitleAndNotePreservesIdentityAndCoordinates() {
        UUID id = UUID.randomUUID();
        ResourceLocation dim = ResourceLocation.withDefaultNamespace("overworld");
        PhotoMetadata original = new PhotoMetadata(
                id,
                PhotoKind.MEMORY,
                "Day 1 · Cherry Grove",
                "",
                "minecraft:cherry_grove",
                dim,
                120.5, 72.0, -340.25,
                45.0f, -10.0f,
                12600L,
                0.0f, 0.0f,
                123456789L,
                3
        );

        assertFalse(original.favorite());
        assertFalse(original.locked());
        PhotoMetadata updated = original.withTitleAndNote("落樱山谷", "黄昏微风正好");
        assertEquals(id, updated.photoId());
        assertEquals("落樱山谷", updated.title());
        assertEquals("黄昏微风正好", updated.note());
        assertEquals(3, updated.memorySlot());
        assertEquals(120.5, updated.x());
        assertFalse(updated.favorite());
        assertFalse(updated.locked());

        PhotoMetadata blankTitleFallback = updated.withTitleAndNote("   ", "保留原标题");
        assertEquals("落樱山谷", blankTitleFallback.title());
        assertEquals("保留原标题", blankTitleFallback.note());
    }

    @Test
    void favoriteAndLockedToggleAndPreservationAcrossEdits() {
        PhotoMetadata original = new PhotoMetadata(
                UUID.randomUUID(),
                PhotoKind.MEMORY,
                "Mountain Lake",
                "",
                "minecraft:meadow",
                ResourceLocation.withDefaultNamespace("overworld"),
                0, 64, 0,
                0f, 0f,
                1000L,
                0f, 0f,
                99999L,
                1
        );

        PhotoMetadata favoritedAndLocked = original.toggleFavorite().toggleLocked();
        assertTrue(favoritedAndLocked.favorite());
        assertTrue(favoritedAndLocked.locked());

        PhotoMetadata edited = favoritedAndLocked.withTitleAndNote("雪湖", "笔记").withMemorySlot(5);
        assertTrue(edited.favorite());
        assertTrue(edited.locked());

        assertFalse(edited.toggleFavorite().favorite());
        assertTrue(edited.toggleFavorite().locked());
        assertFalse(edited.toggleLocked().locked());
        assertTrue(edited.toggleLocked().favorite());
        assertTrue(original.withFavorite(true).withLocked(true).locked());
    }

    @Test
    void codecRoundTripsFavoriteAndLockedAndDecodesLegacyData() {
        PhotoMetadata meta = new PhotoMetadata(
                UUID.randomUUID(),
                PhotoKind.MEMORY,
                "Sunset Cliff",
                "Golden hour",
                "minecraft:stony_peaks",
                ResourceLocation.withDefaultNamespace("overworld"),
                10.5, 110.0, -22.5,
                90.0f, 5.0f,
                12500L,
                0.2f, 0.0f,
                1700000000000L,
                4,
                true,
                true,
                WeatherMode.SNOW,
                PhotoFilter.VINTAGE_WARM,
                false
        );

        DataResult<JsonElement> encoded = PhotoMetadata.CODEC.encodeStart(JsonOps.INSTANCE, meta);
        JsonElement json = encoded.getOrThrow();
        assertTrue(json.getAsJsonObject().get("favorite").getAsBoolean());
        assertTrue(json.getAsJsonObject().get("locked").getAsBoolean());
        assertEquals("snow", json.getAsJsonObject().get("weather_mode").getAsString());
        assertEquals("vintage_warm", json.getAsJsonObject().get("filter").getAsString());
        assertFalse(json.getAsJsonObject().get("apply_filter_in_world").getAsBoolean());

        PhotoMetadata decoded = PhotoMetadata.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(meta, decoded);

        // Simulate legacy saved data before new optional fields existed
        JsonObject legacyJson = json.getAsJsonObject().deepCopy();
        legacyJson.remove("favorite");
        legacyJson.remove("locked");
        legacyJson.remove("weather_mode");
        legacyJson.remove("filter");
        legacyJson.remove("apply_filter_in_world");
        PhotoMetadata legacyDecoded = PhotoMetadata.CODEC.parse(JsonOps.INSTANCE, legacyJson).getOrThrow();
        assertFalse(legacyDecoded.favorite());
        assertFalse(legacyDecoded.locked());
        assertEquals(WeatherMode.AUTO, legacyDecoded.weatherMode());
        assertEquals(PhotoFilter.NONE, legacyDecoded.filter());
        assertTrue(legacyDecoded.applyFilterInWorld());
        assertEquals(meta.photoId(), legacyDecoded.photoId());
        assertEquals(meta.memorySlot(), legacyDecoded.memorySlot());
    }

    @Test
    void photoKindTogglesAndSerializes() {
        assertEquals("memory", PhotoKind.MEMORY.getSerializedName());
        assertEquals("warp", PhotoKind.WARP.getSerializedName());
        assertEquals("living", PhotoKind.LIVING.getSerializedName());
        assertTrue(PhotoKind.MEMORY.isMemorySlice());
        assertTrue(PhotoKind.LIVING.isMemorySlice());
        assertFalse(PhotoKind.WARP.isMemorySlice());
        assertEquals(PhotoKind.WARP, PhotoKind.MEMORY.toggle());
        assertEquals(PhotoKind.LIVING, PhotoKind.WARP.toggle());
        assertEquals(PhotoKind.MEMORY, PhotoKind.LIVING.toggle());
    }

    @Test
    void livingCreatureFieldsRoundTripAndDefaultSafelyOnLegacyData() {
        PhotoMetadata living = new PhotoMetadata(
                UUID.randomUUID(),
                PhotoKind.LIVING,
                "Day 3 · Blue Axolotl",
                "Coral lagoon",
                "minecraft:warm_ocean",
                ResourceLocation.withDefaultNamespace("overworld"),
                40.0, 62.0, 90.0,
                180.0f, 0.0f,
                4200L,
                0.0f, 0.0f,
                1700000000000L,
                9,
                true,
                false,
                WeatherMode.CLEAR,
                PhotoFilter.NONE,
                true,
                7,
                "minecraft:axolotl",
                "Blue Axolotl",
                true,
                true,
                true
        );

        JsonElement json = PhotoMetadata.CODEC.encodeStart(JsonOps.INSTANCE, living).getOrThrow();
        PhotoMetadata decoded = PhotoMetadata.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(living, decoded);
        assertEquals(7, decoded.capturedMobCount());
        assertEquals("minecraft:axolotl", decoded.primaryMobType());
        assertTrue(decoded.rareSubject());
        assertTrue(decoded.hasReleasableMob());
        assertTrue(decoded.creaturesFrozen());

        assertFalse(living.toggleCreaturesFrozen().creaturesFrozen());
    }
}
