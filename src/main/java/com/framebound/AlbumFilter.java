package com.framebound;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Filter tabs and favorite-first sorting for the Traveler's Album.
 */
public enum AlbumFilter {
    ALL("gui.framebound.album.filter.all"),
    FAVORITES("gui.framebound.album.filter.favorites"),
    MEMORY("gui.framebound.album.filter.memory"),
    WARP("gui.framebound.album.filter.warp"),
    CREATURES("gui.framebound.album.filter.creatures");

    private final String translationKey;

    AlbumFilter(String translationKey) {
        this.translationKey = translationKey;
    }

    public String translationKey() {
        return translationKey;
    }

    public boolean matches(PhotoMetadata photo) {
        if (photo == null) {
            return false;
        }
        return switch (this) {
            case ALL -> true;
            case FAVORITES -> photo.favorite();
            case MEMORY -> photo.kind().isMemorySlice();
            case WARP -> photo.kind() == PhotoKind.WARP;
            case CREATURES -> photo.kind() == PhotoKind.LIVING
                    || photo.capturedMobCount() > 0
                    || photo.hasReleasableMob();
        };
    }

    public static int countUniqueSpecies(List<PhotoMetadata> photos) {
        if (photos == null || photos.isEmpty()) {
            return 0;
        }
        Set<String> species = new HashSet<>();
        for (PhotoMetadata photo : photos) {
            if (photo != null && photo.primaryMobType() != null && !photo.primaryMobType().isBlank()) {
                species.add(photo.primaryMobType());
            }
        }
        return species.size();
    }

    /**
     * Filters photos by category and stably pins favorited photos ahead of non-favorited ones.
     */
    public static List<PhotoMetadata> filterAndSort(List<PhotoMetadata> photos, AlbumFilter filter) {
        if (photos == null || photos.isEmpty()) {
            return List.of();
        }
        AlbumFilter effective = filter == null ? ALL : filter;
        List<PhotoMetadata> favorites = new ArrayList<>();
        List<PhotoMetadata> regular = new ArrayList<>();
        for (PhotoMetadata photo : photos) {
            if (!effective.matches(photo)) {
                continue;
            }
            if (photo.favorite()) {
                favorites.add(photo);
            } else {
                regular.add(photo);
            }
        }
        if (regular.isEmpty()) {
            return List.copyOf(favorites);
        }
        favorites.addAll(regular);
        return List.copyOf(favorites);
    }
}
