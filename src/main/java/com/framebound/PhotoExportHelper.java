package com.framebound;

import com.framebound.world.PhotoImageStorage;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Pure Java utility for naming and exporting photo PNG files locally.
 */
public final class PhotoExportHelper {
    private static final DateTimeFormatter FILENAME_TIME_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss");

    private static final int MAX_TITLE_LENGTH = 48;

    private static final Set<String> WINDOWS_RESERVED_NAMES = Set.of(
            "CON", "PRN", "AUX", "NUL",
            "COM1", "COM2", "COM3", "COM4", "COM5", "COM6", "COM7", "COM8", "COM9",
            "LPT1", "LPT2", "LPT3", "LPT4", "LPT5", "LPT6", "LPT7", "LPT8", "LPT9"
    );

    private PhotoExportHelper() {
    }

    public static String sanitizeFilename(String rawTitle) {
        if (rawTitle == null || rawTitle.isBlank()) {
            return "photo";
        }
        StringBuilder sb = new StringBuilder(rawTitle.length());
        boolean lastWasUnderscore = false;
        for (int i = 0; i < rawTitle.length(); i++) {
            char c = rawTitle.charAt(i);
            boolean forbidden = c < 32
                    || c == '\\' || c == '/' || c == ':' || c == '*'
                    || c == '?' || c == '"' || c == '<' || c == '>'
                    || c == '|' || Character.isWhitespace(c);
            if (forbidden) {
                if (!lastWasUnderscore) {
                    sb.append('_');
                    lastWasUnderscore = true;
                }
            } else {
                sb.append(c);
                lastWasUnderscore = (c == '_');
            }
        }

        int start = 0;
        int end = sb.length();
        while (start < end && (sb.charAt(start) == '_' || sb.charAt(start) == '.')) {
            start++;
        }
        while (end > start && (sb.charAt(end - 1) == '_' || sb.charAt(end - 1) == '.')) {
            end--;
        }

        String cleaned = sb.substring(start, end);
        if (cleaned.length() > MAX_TITLE_LENGTH) {
            cleaned = cleaned.substring(0, MAX_TITLE_LENGTH);
            while (cleaned.endsWith("_") || cleaned.endsWith(".")) {
                cleaned = cleaned.substring(0, cleaned.length() - 1);
            }
        }
        if (cleaned.isEmpty()) {
            return "photo";
        }
        int dotIdx = cleaned.indexOf('.');
        String stem = dotIdx >= 0 ? cleaned.substring(0, dotIdx) : cleaned;
        if (WINDOWS_RESERVED_NAMES.contains(stem.toUpperCase(Locale.ROOT))) {
            return "photo_" + cleaned;
        }
        return cleaned;
    }

    public static String buildBaseFilename(PhotoMetadata photo, String preferredTitle) {
        long epochMillis = (photo != null && photo.capturedEpochMillis() > 0L)
                ? photo.capturedEpochMillis()
                : System.currentTimeMillis();
        String timestamp = FILENAME_TIME_FORMAT.format(
                Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault())
        );
        String chosenTitle = (preferredTitle != null && !preferredTitle.isBlank())
                ? preferredTitle
                : (photo != null ? photo.title() : "");
        return timestamp + "_" + sanitizeFilename(chosenTitle);
    }

    public static Path resolveUniquePath(Path exportDir, String baseName, UUID photoId) {
        Path direct = exportDir.resolve(baseName + ".png");
        if (!Files.exists(direct)) {
            return direct;
        }
        for (int suffix = 2; suffix <= 999; suffix++) {
            Path candidate = exportDir.resolve(baseName + "_" + suffix + ".png");
            if (!Files.exists(candidate)) {
                return candidate;
            }
        }
        String shortUuid = photoId != null
                ? photoId.toString().replace("-", "").substring(0, 8)
                : Long.toHexString(System.nanoTime());
        return exportDir.resolve(baseName + "_" + shortUuid + ".png");
    }

    public static Path exportPng(Path exportDir, PhotoMetadata photo, String preferredTitle, byte[] pngBytes)
            throws IOException {
        if (!PhotoImageStorage.isValidPng(pngBytes)) {
            throw new IllegalArgumentException("Invalid PNG bytes");
        }
        Files.createDirectories(exportDir);
        String baseName = buildBaseFilename(photo, preferredTitle);
        UUID photoId = photo != null ? photo.photoId() : null;
        Path target = resolveUniquePath(exportDir, baseName, photoId);
        Files.write(target, pngBytes);
        return target;
    }
}
