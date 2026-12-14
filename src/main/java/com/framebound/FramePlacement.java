package com.framebound;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;

/** Candidate rectangles must contain the clicked cell, including for even-sized frames. */
public record FramePlacement(PhotoFrameSize size, int across, int up) {
    private static final List<FramePlacement> ALL = candidates();

    private static int area(PhotoFrameSize s) {
        return s.widthBlocks() * s.heightBlocks();
    }

    public BlockPos anchor(BlockPos clicked, Direction face) {
        return clicked.relative(face.getCounterClockWise(), across).above(up);
    }

    // Prefer the clicked cell as the lower left corner. Reverse growth at wall edges.
    private int displacement() {
        return (size.widthBlocks()-1)/2 - across + (size.heightBlocks()-1)/2 - up;
    }

    public static FramePlacement nextFit(PhotoFrameSize current, Predicate<FramePlacement> fits) {
        for (var size = current.next(); size != current; size = size.next()) {
            for (var p : ALL) if (p.size == size && fits.test(p)) return p;
        }
        return null;
    }

    private static List<FramePlacement> candidates() {
        var all = new ArrayList<FramePlacement>();
        for (PhotoFrameSize size : PhotoFrameSize.values()) {
            int w = size.widthBlocks(), h = size.heightBlocks();
            for (int x = (w - 1)/2; x >= -w/2; x--)
                for (int y = (h - 1)/2; y >= -h/2; y--)
                    all.add(new FramePlacement(size, x, y));
        }
        all.sort(Comparator.comparingInt((FramePlacement p) -> -area(p.size))
                .thenComparingInt(FramePlacement::displacement));
        return List.copyOf(all);
    }

    public static FramePlacement find(PhotoFrameSize preferred, Predicate<FramePlacement> fits) {
        if (preferred != null) {
            for (var p : ALL) if (p.size == preferred && fits.test(p)) return p;
        }
        for (var p : ALL) {
            if (preferred != null && (p.size == preferred || area(p.size) > area(preferred))) continue;
            if (fits.test(p)) return p;
        }
        return null;
    }
}
