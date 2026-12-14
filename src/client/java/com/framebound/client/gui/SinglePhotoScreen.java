package com.framebound.client.gui;

import com.framebound.ModDataComponents;
import com.framebound.ModItems;
import com.framebound.PhotoMetadata;
import com.framebound.client.ClientPhotoExporter;
import com.framebound.client.PhotoEntryTransitionClient;
import com.framebound.world.PhotoEntryTransitionMath.Rect;
import com.framebound.FrameStyle;
import com.framebound.world.Passage.Source;
import com.framebound.client.ClientPhotoTextureManager;
import com.framebound.client.MemoryAtmosphereClient;
import com.framebound.network.ModPayloads;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;

public class SinglePhotoScreen extends Screen {
    private Rect photoRect;
    private static final int CARD_W = 220;
    private static final int CARD_H = 216;

    private final InteractionHand hand;
    private Button zoomBtn;
    private Button enterBtn;
    private Button releaseBtn, recallBtn;
    private Button exportBtn;
    private Button returnBtn;
    private Component statusMessage = null;
    private int statusColor = 0xFFA4F09C;
    private int statusTicks = 0;

    public SinglePhotoScreen(InteractionHand hand) {
        super(Component.translatable("item.framebound.photo"));
        this.hand = hand;
    }

    private PhotoMetadata getPhoto() {
        if (this.minecraft == null || this.minecraft.player == null) {
            return null;
        }
        ItemStack stack = this.minecraft.player.getItemInHand(hand);
        if (!stack.is(ModItems.PHOTO)) {
            return null;
        }
        return stack.get(ModDataComponents.PHOTO_DATA);
    }

    @Override
    protected void init() {
        int lx = (this.width - CARD_W) / 2;
        int ty = (this.height - CARD_H) / 2;
        int fullW = CARD_W - 28;
        int halfW = (fullW - 4) / 2;

        this.zoomBtn = Button.builder(Component.literal("🔍"), btn -> openLightbox())
                .bounds(lx + CARD_W - 32, ty + 125, 18, 16)
                .build();
        this.addRenderableWidget(this.zoomBtn);

        this.enterBtn = Button.builder(Component.translatable("gui.framebound.album.enter"), btn -> {
                    PhotoMetadata p = getPhoto();
                    if (p != null) {
                        PhotoEntryTransitionClient.fromPage(p, Source.PRINT, java.util.List.of(), photoRect,
                                () -> ClientPlayNetworking.send(new ModPayloads.EnterPhotoPayload(false, hand.ordinal(), p.photoId())));
                    }
                })
                .bounds(lx + 14, ty + 164, fullW, 20)
                .build();
        this.addRenderableWidget(this.enterBtn);

        this.releaseBtn = Button.builder(Component.translatable("gui.framebound.album.release_creature"), btn -> {
                    PhotoMetadata p = getPhoto();
                    if (p != null && p.hasReleasableMob()) {
                        ClientPlayNetworking.send(new ModPayloads.ReleasePhotoCreaturePayload(false, hand.ordinal(), p.photoId()));
                        this.onClose();
                    }
                })
                .bounds(lx + 14 + 82, ty + 164, 53, 20)
                .build();
        this.addRenderableWidget(this.releaseBtn);
        this.recallBtn = Button.builder(Component.translatable("gui.framebound.album.recall_creature"), btn -> {
            var photo = getPhoto();
            if (photo != null && photo.hasReleasableMob()) {
                ClientPlayNetworking.send(new ModPayloads.RecallPhotoCreaturePayload(false, hand.ordinal(), photo.photoId()));
                this.onClose();
            }
        }).bounds(lx + 14 + 139, ty + 164, 53, 20).build();
        recallBtn.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("gui.framebound.album.recall_hint")));
        this.addRenderableWidget(recallBtn);

        this.exportBtn = Button.builder(Component.translatable("gui.framebound.album.export"), btn -> {
                    PhotoMetadata p = getPhoto();
                    if (p != null) {
                        ClientPhotoExporter.ExportResult res = ClientPhotoExporter.exportPhoto(p, p.title());
                        this.statusMessage = res.statusMessage();
                        this.statusColor = res.success() ? 0xFFA4F09C : 0xFFFFB28A;
                        this.statusTicks = 80;
                    }
                })
                .bounds(lx + 14, ty + 188, halfW, 18)
                .build();
        this.addRenderableWidget(this.exportBtn);

        this.returnBtn = Button.builder(Component.translatable("gui.framebound.album.return"), btn -> {
                    PhotoEntryTransitionClient.home();
                })
                .bounds(lx + 14 + halfW + 4, ty + 188, halfW, 18)
                .build();
        this.addRenderableWidget(this.returnBtn);

        updateButtons();
    }

    private void openLightbox() {
        PhotoMetadata p = getPhoto();
        if (p != null && this.minecraft != null) {
            this.minecraft.gui.setScreen(new PhotoViewerScreen(this, hand, p));
        }
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        double mouseX=event.x(),mouseY=event.y(); int button=event.button();
        if (button == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT) {
            int imgX = (this.width - CARD_W) / 2 + 14;
            int imgY = (this.height - CARD_H) / 2 + 12;
            if (mouseX >= imgX && mouseX <= imgX + 192 && mouseY >= imgY && mouseY <= imgY + 108) {
                if (getPhoto() != null) {
                    openLightbox();
                    return true;
                }
            }
        }
        return super.mouseClicked(new net.minecraft.client.input.MouseButtonEvent(mouseX,mouseY,event.buttonInfo()),doubleClick);
    }

    @Override
    public void tick() {
        super.tick();
        if (statusTicks > 0) {
            statusTicks--;
        }
        updateButtons();
    }

    private void updateButtons() {
        PhotoMetadata photo = getPhoto();
        int fullW = CARD_W - 28;
        int halfW = (fullW - 4) / 2;
        boolean canRelease = photo != null && photo.hasReleasableMob();
        if (zoomBtn != null) {
            zoomBtn.visible = photo != null;
        }
        if (enterBtn != null) {
            enterBtn.active = photo != null;
            enterBtn.setWidth(canRelease ? 78 : fullW);
        }
        if (releaseBtn != null) {
            recallBtn.visible = canRelease;
            releaseBtn.visible = canRelease;
            releaseBtn.active = canRelease;
        }
        if (exportBtn != null) {
            exportBtn.active = photo != null && ClientPhotoTextureManager.hasPngBytes(photo.photoId());
        }
        if (returnBtn != null) {
            returnBtn.active = MemoryAtmosphereClient.hasReturnAnchor();
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(graphics, mouseX, mouseY, partialTick);
        int lx = (this.width - CARD_W) / 2;
        int ty = (this.height - CARD_H) / 2;

        graphics.fill(lx, ty, lx + CARD_W, ty + CARD_H, 0xFFFBF6EA);
        graphics.outline(lx, ty, CARD_W, CARD_H, 0xFFB89E7A);

        PhotoMetadata photo = getPhoto();
        if (photo == null) {
            graphics.centeredText(this.font, Component.translatable("tooltip.framebound.photo.empty"),
                    lx + CARD_W / 2, ty + 70, 0xFF5A4632);
        } else {
            int imgX = lx + 14;
            int imgY = ty + 12;
            int imgW = 192;
            int imgH = 108;
            boolean hovered = mouseX >= imgX && mouseX <= imgX + imgW && mouseY >= imgY && mouseY <= imgY + imgH;
            photoRect = new Rect(imgX,imgY,imgW,imgH);
            Identifier tex = ClientPhotoTextureManager.getOrRequest(photo.photoId());
            if (tex != null) {
                graphics.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, tex,imgX,imgY,0f,0f,imgW,imgH,1, 1, 1, 1);
                if (hovered) {
                    graphics.outline(imgX - 1, imgY - 1, imgW + 2, imgH + 2, 0xFFD9AE62);
                    Component hint = Component.translatable("gui.framebound.album.click_zoom");
                    int hw = this.font.width(hint) + 10;
                    int hx = imgX + (imgW - hw) / 2;
                    int hy = imgY + imgH - 16;
                    graphics.fill(hx, hy, hx + hw, hy + 13, 0xCC1E140E);
                    graphics.centeredText(this.font, hint, imgX + imgW / 2, hy + 2, 0xFFFFE59A);
                }
            } else {
                graphics.fill(imgX, imgY, imgX + imgW, imgY + imgH, 0xFF2B2420);
                graphics.centeredText(this.font, Component.translatable("gui.framebound.album.loading"),
                        imgX + imgW / 2, imgY + imgH / 2 - 4, 0xFFE6D6B8);
            }
            if (photo.favorite()) {
                graphics.text(this.font, "★ ", imgX, ty + 126, 0xFFD4921C, false);
                graphics.text(this.font, photo.title(), imgX + this.font.width("★ "), ty + 126, 0xFF3E2818, false);
            } else {
                graphics.text(this.font, photo.title(), imgX, ty + 126, 0xFF3E2818, false);
            }
            graphics.text(this.font, Component.translatable(photo.kind().translationKey()),
                    imgX, ty + 138, 0xFF000000 | photo.kind().accentColor(), false);
            if (photo.hasReleasableMob() || photo.capturedMobCount() > 0) {
                String name = (photo.primaryMobName() != null && !photo.primaryMobName().isBlank())
                        ? photo.primaryMobName() : photo.primaryMobType();
                String rareMark = photo.rareSubject() ? " ★" : "";
                String mobStr = "🐾 " + name + rareMark
                        + (photo.capturedMobCount() > 1 ? " ×" + photo.capturedMobCount() : "");
                graphics.text(this.font, mobStr, imgX, ty + 150,
                        photo.rareSubject() ? 0xFFC27B12 : 0xFF287A4B, false);
            }
        }

        if (statusTicks > 0 && statusMessage != null) {
            int msgW = Math.min(CARD_W + 40, this.font.width(statusMessage) + 16);
            int msgX = lx + (CARD_W - msgW) / 2;
            int msgY = Math.min(this.height - 16, ty + CARD_H + 6);
            graphics.fill(msgX, msgY, msgX + msgW, msgY + 14, 0xDD251812);
            graphics.outline(msgX, msgY, msgW, 14, 0xFFD9AE62);
            graphics.centeredText(this.font, statusMessage, lx + CARD_W / 2, msgY + 3, statusColor);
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
