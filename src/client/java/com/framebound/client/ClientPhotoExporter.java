package com.framebound.client;

import com.framebound.PhotoExportHelper;
import com.framebound.PhotoMetadata;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.sounds.SoundEvents;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Path;

public final class ClientPhotoExporter {
    private static final Logger LOGGER = LoggerFactory.getLogger("framebound-export");

    private ClientPhotoExporter() {
    }

    public record ExportResult(boolean success, Path exportedPath, Component statusMessage) {
    }

    public static ExportResult exportPhoto(PhotoMetadata photo, String preferredTitle) {
        if (photo == null) {
            return new ExportResult(false, null, Component.translatable("gui.framebound.album.export_failed"));
        }
        byte[] pngBytes = ClientPhotoTextureManager.getPngBytes(photo.photoId());
        if (pngBytes == null) {
            ClientPhotoTextureManager.getOrRequest(photo.photoId());
            return new ExportResult(false, null, Component.translatable("gui.framebound.album.export_not_ready"));
        }

        Minecraft mc = Minecraft.getInstance();
        Path exportDir = mc.gameDirectory.toPath().resolve("screenshots").resolve("framebound");
        try {
            Path target = PhotoExportHelper.exportPng(exportDir, photo, preferredTitle, pngBytes);
            String fileName = target.getFileName().toString();

            if (mc.player != null) {
                Component fileLink = Component.literal(fileName).withStyle(style -> style
                        .withColor(ChatFormatting.GOLD)
                        .withUnderlined(true)
                        .withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_FILE, target.toAbsolutePath().toString()))
                        .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                                Component.translatable("message.framebound.export_open_hint"))));
                mc.player.displayClientMessage(
                        Component.translatable("message.framebound.exported_photo", fileLink),
                        false
                );
                mc.player.playSound(SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, 0.7f, 1.15f);
            }

            return new ExportResult(true, target, Component.translatable("gui.framebound.album.export_success", fileName));
        } catch (IOException | IllegalArgumentException e) {
            LOGGER.warn("Failed to export photo {}", photo.photoId(), e);
            return new ExportResult(false, null, Component.translatable("gui.framebound.album.export_failed"));
        }
    }
}
