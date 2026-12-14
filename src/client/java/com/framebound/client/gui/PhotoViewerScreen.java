package com.framebound.client.gui;

import com.framebound.AlbumFilter;
import com.framebound.ModDataComponents;
import com.framebound.ModItems;
import com.framebound.PhotoFilter;
import com.framebound.PhotoMetadata;
import com.framebound.TimePreset;
import com.framebound.WeatherMode;
import com.framebound.block.AlbumStandBlockEntity;
import com.framebound.client.ClientPhotoExporter;
import com.framebound.client.ClientPhotoTextureManager;
import com.framebound.item.TravelerAlbumItem;
import com.framebound.network.ModPayloads;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;


import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Full-screen distraction-free lightbox gallery viewer for captured photos.
 */
public class PhotoViewerScreen extends Screen {
    private final Screen parent;
    private final InteractionHand hand;
    private final BlockPos standPos;
    private final boolean albumMode;
    private final AlbumFilter activeFilter;
    private final PhotoMetadata singlePhotoFallback;
    private final Consumer<UUID> onSelectionChanged;

    private UUID selectedPhotoId;
    private int currentIndex = 0;
    private boolean hudHidden = false;
    private Component statusMessage = null;
    private int statusColor = 0xFFA4F09C;
    private int statusTicks = 0;

    private Button prevBtn;
    private Button nextBtn;
    private Button favoriteBtn;
    private Button exportBtn;
    private Button toggleHudBtn;
    private Button backBtn;

    public PhotoViewerScreen(
            Screen parent,
            InteractionHand hand,
            AlbumFilter activeFilter,
            UUID initialPhotoId,
            Consumer<UUID> onSelectionChanged
    ) {
        super(Component.translatable("gui.framebound.viewer.title"));
        this.parent = parent;
        this.hand = hand;
        this.standPos = null;
        this.albumMode = true;
        this.activeFilter = activeFilter != null ? activeFilter : AlbumFilter.ALL;
        this.singlePhotoFallback = null;
        this.selectedPhotoId = initialPhotoId;
        this.onSelectionChanged = onSelectionChanged;
    }

    public PhotoViewerScreen(
            Screen parent,
            BlockPos standPos,
            AlbumFilter activeFilter,
            UUID initialPhotoId,
            Consumer<UUID> onSelectionChanged
    ) {
        super(Component.translatable("gui.framebound.viewer.title"));
        this.parent = parent;
        this.hand = InteractionHand.MAIN_HAND;
        this.standPos = standPos;
        this.albumMode = true;
        this.activeFilter = activeFilter != null ? activeFilter : AlbumFilter.ALL;
        this.singlePhotoFallback = null;
        this.selectedPhotoId = initialPhotoId;
        this.onSelectionChanged = onSelectionChanged;
    }

    public PhotoViewerScreen(Screen parent, InteractionHand hand, PhotoMetadata singlePhoto) {
        super(Component.translatable("gui.framebound.viewer.title"));
        this.parent = parent;
        this.hand = hand;
        this.standPos = null;
        this.albumMode = false;
        this.activeFilter = AlbumFilter.ALL;
        this.singlePhotoFallback = singlePhoto;
        this.selectedPhotoId = singlePhoto != null ? singlePhoto.photoId() : null;
        this.onSelectionChanged = null;
    }

    private List<PhotoMetadata> getPhotos() {
        if (this.minecraft == null || this.minecraft.player == null) {
            return singlePhotoFallback != null ? List.of(singlePhotoFallback) : List.of();
        }
        if (standPos != null) {
            if (this.minecraft.level != null
                    && this.minecraft.level.getBlockEntity(standPos) instanceof AlbumStandBlockEntity stand
                    && stand.hasAlbum()) {
                return AlbumFilter.filterAndSort(stand.getPhotos(), activeFilter);
            }
            return List.of();
        }
        ItemStack stack = this.minecraft.player.getItemInHand(hand);
        if (albumMode) {
            if (!stack.is(ModItems.TRAVELER_ALBUM)) {
                return List.of();
            }
            return AlbumFilter.filterAndSort(TravelerAlbumItem.getPhotos(stack), activeFilter);
        }
        if (stack.is(ModItems.PHOTO)) {
            PhotoMetadata data = stack.get(ModDataComponents.PHOTO_DATA);
            if (data != null) {
                return List.of(data);
            }
        }
        return singlePhotoFallback != null ? List.of(singlePhotoFallback) : List.of();
    }

    private PhotoMetadata resolveCurrent(List<PhotoMetadata> photos) {
        if (photos.isEmpty()) {
            currentIndex = 0;
            return null;
        }
        if (selectedPhotoId != null) {
            for (int i = 0; i < photos.size(); i++) {
                if (photos.get(i).photoId().equals(selectedPhotoId)) {
                    currentIndex = i;
                    return photos.get(i);
                }
            }
        }
        currentIndex = Math.max(0, Math.min(currentIndex, photos.size() - 1));
        PhotoMetadata chosen = photos.get(currentIndex);
        selectedPhotoId = chosen.photoId();
        return chosen;
    }

    @Override
    protected void init() {
        int barY = this.height - 26;
        int btnH = 18;
        if (albumMode) {
            int totalW = 32 + 32 + 64 + 66 + 88 + 50 + 5 * 4;
            int x = (this.width - totalW) / 2;

            this.prevBtn = Button.builder(Component.literal("◀"), b -> step(-1)).bounds(x, barY, 32, btnH).build();
            this.addRenderableWidget(prevBtn);
            x += 36;

            this.nextBtn = Button.builder(Component.literal("▶"), b -> step(1)).bounds(x, barY, 32, btnH).build();
            this.addRenderableWidget(nextBtn);
            x += 36;

            this.favoriteBtn = Button.builder(Component.translatable("gui.framebound.album.favorite"), b -> toggleFavorite())
                    .bounds(x, barY, 64, btnH).build();
            this.addRenderableWidget(favoriteBtn);
            x += 68;

            this.exportBtn = Button.builder(Component.translatable("gui.framebound.album.export"), b -> exportCurrent())
                    .bounds(x, barY, 66, btnH).build();
            this.addRenderableWidget(exportBtn);
            x += 70;

            this.toggleHudBtn = Button.builder(Component.translatable("gui.framebound.viewer.hide_hud"), b -> toggleHud())
                    .bounds(x, barY, 88, btnH).build();
            this.addRenderableWidget(toggleHudBtn);
            x += 92;

            this.backBtn = Button.builder(Component.translatable("gui.framebound.viewer.back"), b -> returnToParent())
                    .bounds(x, barY, 50, btnH).build();
            this.addRenderableWidget(backBtn);
        } else {
            int totalW = 68 + 90 + 54 + 2 * 4;
            int x = (this.width - totalW) / 2;

            this.exportBtn = Button.builder(Component.translatable("gui.framebound.album.export"), b -> exportCurrent())
                    .bounds(x, barY, 68, btnH).build();
            this.addRenderableWidget(exportBtn);
            x += 72;

            this.toggleHudBtn = Button.builder(Component.translatable("gui.framebound.viewer.hide_hud"), b -> toggleHud())
                    .bounds(x, barY, 90, btnH).build();
            this.addRenderableWidget(toggleHudBtn);
            x += 94;

            this.backBtn = Button.builder(Component.translatable("gui.framebound.viewer.back"), b -> returnToParent())
                    .bounds(x, barY, 54, btnH).build();
            this.addRenderableWidget(backBtn);
        }
        updateWidgets();
    }

    private void step(int delta) {
        List<PhotoMetadata> photos = getPhotos();
        if (photos.size() <= 1) {
            return;
        }
        currentIndex = Math.floorMod(currentIndex + delta, photos.size());
        selectedPhotoId = photos.get(currentIndex).photoId();
        if (onSelectionChanged != null) {
            onSelectionChanged.accept(selectedPhotoId);
        }
        updateWidgets();
    }

    private void toggleFavorite() {
        PhotoMetadata photo = resolveCurrent(getPhotos());
        if (!albumMode || photo == null) {
            return;
        }
        ClientPlayNetworking.send(new ModPayloads.AlbumManagePayload(
                hand.ordinal(),
                ModPayloads.AlbumAction.TOGGLE_FAVORITE,
                photo.photoId()
        ));
        if (this.minecraft != null && this.minecraft.player != null) {
            this.minecraft.player.playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 0.45f, photo.favorite() ? 0.9f : 1.35f);
        }
    }

    private void exportCurrent() {
        PhotoMetadata photo = resolveCurrent(getPhotos());
        if (photo == null) {
            return;
        }
        ClientPhotoExporter.ExportResult res = ClientPhotoExporter.exportPhoto(photo, photo.title());
        this.statusMessage = res.statusMessage();
        this.statusColor = res.success() ? 0xFFA4F09C : 0xFFFFB28A;
        this.statusTicks = 80;
    }

    private void toggleHud() {
        hudHidden = !hudHidden;
        updateWidgets();
    }

    private void returnToParent() {
        if (this.minecraft != null) {
            this.minecraft.gui.setScreen(parent);
        }
    }

    @Override
    public void onClose() {
        returnToParent();
    }

    @Override
    public void tick() {
        super.tick();
        if (statusTicks > 0) {
            statusTicks--;
        }
        updateWidgets();
    }

    private void updateWidgets() {
        List<PhotoMetadata> photos = getPhotos();
        PhotoMetadata photo = resolveCurrent(photos);
        boolean hasPhoto = photo != null;

        if (prevBtn != null) {
            prevBtn.visible = !hudHidden;
            prevBtn.active = hasPhoto && photos.size() > 1;
        }
        if (nextBtn != null) {
            nextBtn.visible = !hudHidden;
            nextBtn.active = hasPhoto && photos.size() > 1;
        }
        if (favoriteBtn != null) {
            favoriteBtn.visible = standPos == null && !hudHidden && hasPhoto;
            if (hasPhoto && standPos == null) {
                favoriteBtn.setMessage(photo.favorite()
                        ? Component.translatable("gui.framebound.album.favorited").withStyle(ChatFormatting.GOLD)
                        : Component.translatable("gui.framebound.album.favorite"));
            }
        }
        if (exportBtn != null) {
            exportBtn.visible = !hudHidden;
            exportBtn.active = hasPhoto && ClientPhotoTextureManager.hasPngBytes(photo.photoId());
        }
        if (toggleHudBtn != null) {
            toggleHudBtn.visible = !hudHidden;
        }
        if (backBtn != null) {
            backBtn.visible = !hudHidden;
        }
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        int keyCode=event.key(), scanCode=event.keycode(), modifiers=event.modifiers();
        if (keyCode == com.mojang.blaze3d.platform.InputConstants.KEY_LEFT || keyCode == com.mojang.blaze3d.platform.InputConstants.KEY_A) {
            step(-1);
            return true;
        }
        if (keyCode == com.mojang.blaze3d.platform.InputConstants.KEY_RIGHT || keyCode == com.mojang.blaze3d.platform.InputConstants.KEY_D) {
            step(1);
            return true;
        }
        if (keyCode == com.mojang.blaze3d.platform.InputConstants.KEY_H) {
            toggleHud();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (albumMode && scrollY != 0) {
            step(scrollY > 0 ? -1 : 1);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(graphics, mouseX, mouseY, partialTick);
        // Deep gallery backdrop
        graphics.fill(0, 0, this.width, this.height, 0xD8110D0A);

        List<PhotoMetadata> photos = getPhotos();
        PhotoMetadata photo = resolveCurrent(photos);
        if (photo == null) {
            graphics.centeredText(this.font, Component.translatable("tooltip.framebound.photo.empty"),
                    this.width / 2, this.height / 2, 0xFFE6D6B8);
            return;
        }

        int topReserve = hudHidden ? 16 : 36;
        int bottomReserve = hudHidden ? 16 : 56;
        int availW = Math.max(160, this.width - 48);
        int availH = Math.max(90, this.height - topReserve - bottomReserve);
        int imgW = Math.min(availW, (int) Math.floor(availH * (16.0 / 9.0)));
        int imgH = (int) Math.round(imgW * (9.0 / 16.0));
        int imgX = (this.width - imgW) / 2;
        int imgY = topReserve + (availH - imgH) / 2;

        // Gallery frame
        graphics.fill(imgX - 6, imgY - 6, imgX + imgW + 6, imgY + imgH + 6, 0xFFFCF8EE);
        graphics.outline(imgX - 6, imgY - 6, imgW + 12, imgH + 12,
                photo.favorite() ? 0xFFD9AE62 : 0xFF8C7458);

        Identifier tex = ClientPhotoTextureManager.getOrRequest(photo.photoId());
        if (tex != null) {
            graphics.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, tex,imgX,imgY,0.0f,0.0f,imgW,imgH,1, 1, 1, 1);
        } else {
            graphics.fill(imgX, imgY, imgX + imgW, imgY + imgH, 0xFF2B2420);
            graphics.centeredText(this.font, Component.translatable("gui.framebound.album.loading"),
                    imgX + imgW / 2, imgY + imgH / 2 - 4, 0xFFE6D6B8);
        }

        if (hudHidden) {
            graphics.centeredText(this.font, Component.translatable("gui.framebound.viewer.hidden_hint"),
                    this.width / 2, this.height - 12, 0x88E5DAC3);
            return;
        }

        // Top info bar: Title, Mode, Filter, Page
        String titleDisplay = (photo.favorite() ? "★ " : "") + photo.title();
        graphics.text(this.font, titleDisplay, imgX, Math.max(8, imgY - 22), 0xFFF5E6C8, true);

        Component kindComp = Component.translatable(photo.kind().translationKey());
        int rightMetaX = imgX + imgW - this.font.width(kindComp);
        graphics.text(this.font, kindComp, rightMetaX, Math.max(8, imgY - 22), 0xFF000000 | photo.kind().accentColor(), true);

        if (photo.filter() != null && photo.filter() != PhotoFilter.NONE) {
            Component filterComp = Component.translatable(photo.filter().translationKey());
            graphics.text(this.font, filterComp,
                    rightMetaX - this.font.width(filterComp) - 10, Math.max(8, imgY - 22), 0xFFE8C882, true);
        }

        // Bottom caption: Note + Time / Weather / Coordinates / Index
        int captionY = imgY + imgH + 10;
        if (!photo.note().isBlank()) {
            graphics.text(this.font, photo.note(), imgX, captionY, 0xFFD9C7A8, true);
        }
        String biomeShort = photo.biomeId().contains(":")
                ? photo.biomeId().substring(photo.biomeId().indexOf(':') + 1)
                : photo.biomeId();
        TimePreset timePreset = TimePreset.fromDayTime(photo.capturedDayTime());
        WeatherMode effectiveWeather = (photo.weatherMode() != null && photo.weatherMode() != WeatherMode.AUTO)
                ? photo.weatherMode()
                : (photo.rainLevel() > 0.15f ? WeatherMode.RAIN : WeatherMode.CLEAR);
        String metaSummary = biomeShort + " · "
                + Component.translatable(timePreset.translationKey()).getString() + " · "
                + Component.translatable(effectiveWeather.translationKey()).getString()
                + String.format(" · (%d, %d, %d)", (int) Math.floor(photo.x()), (int) Math.floor(photo.y()), (int) Math.floor(photo.z()));
        if (albumMode && photos.size() > 0) {
            metaSummary = (currentIndex + 1) + "/" + photos.size() + " · " + metaSummary;
        }
        graphics.text(this.font, metaSummary, imgX + imgW - this.font.width(metaSummary), captionY, 0xFFAFA292, true);

        if (statusTicks > 0 && statusMessage != null) {
            int msgW = Math.min(this.width - 20, this.font.width(statusMessage) + 18);
            int msgX = (this.width - msgW) / 2;
            int msgY = Math.max(6, imgY - 38);
            graphics.fill(msgX, msgY, msgX + msgW, msgY + 14, 0xDD251812);
            graphics.outline(msgX, msgY, msgW, 14, 0xFFD9AE62);
            graphics.centeredText(this.font, statusMessage, this.width / 2, msgY + 3, statusColor);
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
