package com.framebound;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AlbumFilterTest {
    private static PhotoMetadata makePhoto(String title, PhotoKind kind, boolean favorite) {
        return new PhotoMetadata(
                UUID.randomUUID(),
                kind,
                title,
                "",
                "minecraft:plains",
                ResourceLocation.withDefaultNamespace("overworld"),
                0, 64, 0,
                0f, 0f,
                1000L,
                0f, 0f,
                1700000000000L,
                kind == PhotoKind.MEMORY ? 0 : -1,
                favorite
        );
    }

    @Test
    void filterAndSortPinsFavoritesFirstAndPreservesRelativeOrder() {
        PhotoMetadata m1 = makePhoto("Mem-1", PhotoKind.MEMORY, false);
        PhotoMetadata wFav = makePhoto("Warp-Fav", PhotoKind.WARP, true);
        PhotoMetadata w1 = makePhoto("Warp-1", PhotoKind.WARP, false);
        PhotoMetadata mFav = makePhoto("Mem-Fav", PhotoKind.MEMORY, true);
        List<PhotoMetadata> raw = List.of(m1, wFav, w1, mFav);

        List<PhotoMetadata> all = AlbumFilter.filterAndSort(raw, AlbumFilter.ALL);
        assertEquals(List.of(wFav, mFav, m1, w1), all);

        List<PhotoMetadata> favs = AlbumFilter.filterAndSort(raw, AlbumFilter.FAVORITES);
        assertEquals(List.of(wFav, mFav), favs);

        List<PhotoMetadata> mems = AlbumFilter.filterAndSort(raw, AlbumFilter.MEMORY);
        assertEquals(List.of(mFav, m1), mems);

        List<PhotoMetadata> warps = AlbumFilter.filterAndSort(raw, AlbumFilter.WARP);
        assertEquals(List.of(wFav, w1), warps);
    }

    @Test
    void creaturesFilterMatchesLivingOrMobPhotosAndCountsUniqueSpecies() {
        PhotoMetadata plain = makePhoto("Plain", PhotoKind.MEMORY, false);
        PhotoMetadata livingFox = new PhotoMetadata(
                UUID.randomUUID(), PhotoKind.LIVING, "Snow Fox", "",
                "minecraft:snowy_taiga", ResourceLocation.withDefaultNamespace("overworld"),
                0, 70, 0, 0f, 0f, 6000L, 0f, 0f, 100L, 1,
                false, false, WeatherMode.AUTO, PhotoFilter.NONE, true,
                3, "minecraft:fox", "Fox", true, true, false
        );
        PhotoMetadata livingFox2 = new PhotoMetadata(
                UUID.randomUUID(), PhotoKind.LIVING, "Another Fox", "",
                "minecraft:taiga", ResourceLocation.withDefaultNamespace("overworld"),
                10, 70, 0, 0f, 0f, 6000L, 0f, 0f, 200L, 2,
                true, false, WeatherMode.AUTO, PhotoFilter.NONE, true,
                1, "minecraft:fox", "Fox", false, true, false
        );
        PhotoMetadata livingPanda = new PhotoMetadata(
                UUID.randomUUID(), PhotoKind.LIVING, "Panda", "",
                "minecraft:bamboo_jungle", ResourceLocation.withDefaultNamespace("overworld"),
                20, 70, 0, 0f, 0f, 6000L, 0f, 0f, 300L, 3,
                false, false, WeatherMode.AUTO, PhotoFilter.NONE, true,
                1, "minecraft:panda", "Panda", false, true, false
        );

        List<PhotoMetadata> list = List.of(plain, livingFox, livingFox2, livingPanda);
        List<PhotoMetadata> creatures = AlbumFilter.filterAndSort(list, AlbumFilter.CREATURES);
        assertEquals(List.of(livingFox2, livingFox, livingPanda), creatures);
        assertEquals(2, AlbumFilter.countUniqueSpecies(list));
    }
}
