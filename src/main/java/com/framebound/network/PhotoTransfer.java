package com.framebound.network;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.function.BiConsumer;

/** Ordered chunks for a single connection. The existing photo packet carries the last bytes. */
public final class PhotoTransfer {
    public static final int CHUNK = 128 * 1024;
    public static final int MAX_BYTES = 9 * 1024 * 1024;
    private final List<byte[]> parts = new ArrayList<>();
    private UUID current;
    private int total;

    public static int frameUnits(int width, int height) {
        return Math.clamp(Math.min(width / 16, height / 9), 1, 120);
    }

    public static byte[] split(byte[] png, BiConsumer<Integer, byte[]> send) {
        if (png.length == 0 || png.length > MAX_BYTES) throw new IllegalArgumentException("Photo size");
        int offset = 0;
        while (png.length - offset > CHUNK) {
            send.accept(offset, Arrays.copyOfRange(png, offset, offset + CHUNK));
            offset += CHUNK;
        }
        return offset == 0 ? png : Arrays.copyOfRange(png, offset, png.length);
    }

    public void append(UUID id, int offset, int length, byte[] bytes) {
        if (offset == 0) {
            reset();
            current = id;
            total = length;
        }
        if (!id.equals(current) || offset != parts.size() * CHUNK || total != length
                || length > MAX_BYTES || length <= offset + CHUNK || bytes.length != CHUNK) {
            reset();
            return;
        }
        parts.add(bytes);
    }

    public byte[] finish(UUID id, byte[] tail) {
        try {
            if (current == null) return tail;
            if (!current.equals(id) || tail.length == 0 || tail.length > CHUNK
                    || parts.size() * CHUNK + tail.length != total) return null;
            byte[] result = new byte[total];
            int offset = 0;
            for (byte[] part : parts) {
                System.arraycopy(part, 0, result, offset, CHUNK);
                offset += CHUNK;
            }
            System.arraycopy(tail, 0, result, offset, tail.length);
            return result;
        } finally {
            reset();
        }
    }

    public void reset() {
        current = null;
        total = 0;
        parts.clear();
    }
}
