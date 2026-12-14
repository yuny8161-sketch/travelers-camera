package com.framebound.client.gui;

import com.framebound.CameraSettings;
import com.framebound.EdgeStyle;
import com.framebound.FrameboundMod;
import com.framebound.ModItems;
import com.framebound.PhotoFilter;
import com.framebound.item.CameraItem;
import com.framebound.network.ModPayloads;
import com.framebound.world.MemorySnapshotBuilder;
import com.mojang.blaze3d.platform.NativeImage;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;

public class CameraSettingsScreen extends Screen {
    private static final int PANEL_W = 368;
    private static final int PANEL_H = 252;
    private static final int PREVIEW_SIZE = 160;
    private static final double SCALE_BLOCKS = 272.0;

    private static final Identifier PREVIEW_TEX_ID =
            Identifier.fromNamespaceAndPath(FrameboundMod.MOD_ID, "camera_settings_preview");

    private final InteractionHand hand;
    private int forwardRange;
    private int coreRadius;
    private int horizontalAngle;
    private EdgeStyle edgeStyle = EdgeStyle.CLOUD_LANTERN;
    private PhotoFilter filter = PhotoFilter.NONE;
    private boolean circular = false;

    private DynamicTexture previewTexture;
    private int estimatedChunks = 0;
    private int clientRenderBlocks = 192;

    private Button shapeBtn;
    private IntSlider forwardSlider;
    private IntSlider coreSlider;
    private IntSlider angleSlider;
    private Button edgeStyleBtn;
    private Button filterBtn;

    public CameraSettingsScreen(InteractionHand hand) {
        super(Component.translatable("gui.framebound.settings.title"));
        this.hand = hand;
    }

    private int leftX() {
        return (this.width - PANEL_W) / 2;
    }

    private int topY() {
        return (this.height - PANEL_H) / 2;
    }

    @Override
    protected void init() {
        Minecraft mc = Minecraft.getInstance();
        CameraSettings initial = CameraSettings.DEFAULT;
        if (mc.player != null) {
            ItemStack stack = mc.player.getItemInHand(hand);
            if (stack.is(ModItems.CAMERA)) {
                initial = CameraItem.getSettings(stack);
            }
        }
        this.forwardRange = initial.forwardRange();
        this.coreRadius = initial.coreRadius();
        this.horizontalAngle = initial.horizontalAngle();
        this.edgeStyle = initial.edgeStyle();
        this.filter = initial.filter();
        this.circular = initial.circular();
        this.clientRenderBlocks = mc.options.getEffectiveRenderDistance() * 16;

        if (this.previewTexture == null) {
            this.previewTexture = new DynamicTexture(()->"framebound photo", PREVIEW_SIZE, PREVIEW_SIZE, false);
            mc.getTextureManager().register(PREVIEW_TEX_ID, this.previewTexture);
        }

        int lx = leftX();
        int ty = topY();
        int ctrlX = lx + 184;
        int ctrlW = PANEL_W - 198;

        this.shapeBtn = Button.builder(shapeLabel(), btn -> {
                    this.circular = !this.circular;
                    updateControlStates();
                    rebuildPreviewTexture();
                })
                .bounds(ctrlX, ty + 24, ctrlW, 18)
                .build();
        this.addRenderableWidget(this.shapeBtn);

        this.forwardSlider = new IntSlider(ctrlX, ty + 46, ctrlW, 18,
                CameraSettings.MIN_FORWARD, CameraSettings.MAX_FORWARD, 8, this.forwardRange,
                val -> Component.translatable(
                        this.circular ? "gui.framebound.settings.circle_radius" : "gui.framebound.settings.forward",
                        val, Math.max(1, Math.round(val / 16.0f))),
                val -> {
                    this.forwardRange = val;
                    rebuildPreviewTexture();
                });
        this.addRenderableWidget(this.forwardSlider);

        this.coreSlider = new IntSlider(ctrlX, ty + 68, ctrlW, 18,
                CameraSettings.MIN_CORE, CameraSettings.MAX_CORE, 2, this.coreRadius,
                val -> this.circular
                        ? Component.translatable("gui.framebound.settings.core_circle")
                        : Component.translatable("gui.framebound.settings.core", val),
                val -> {
                    this.coreRadius = val;
                    rebuildPreviewTexture();
                });
        this.addRenderableWidget(this.coreSlider);

        this.angleSlider = new IntSlider(ctrlX, ty + 90, ctrlW, 18,
                CameraSettings.MIN_ANGLE, CameraSettings.MAX_ANGLE, 5, this.horizontalAngle,
                val -> this.circular
                        ? Component.translatable("gui.framebound.settings.angle_circle")
                        : Component.translatable("gui.framebound.settings.angle", val),
                val -> {
                    this.horizontalAngle = val;
                    rebuildPreviewTexture();
                });
        this.addRenderableWidget(this.angleSlider);

        this.edgeStyleBtn = Button.builder(edgeStyleLabel(), btn -> {
                    this.edgeStyle = this.edgeStyle.next();
                    btn.setMessage(edgeStyleLabel());
                    rebuildPreviewTexture();
                })
                .bounds(ctrlX, ty + 112, ctrlW, 18)
                .build();
        this.addRenderableWidget(this.edgeStyleBtn);

        this.filterBtn = Button.builder(filterLabel(), btn -> {
                    this.filter = this.filter.next();
                    btn.setMessage(filterLabel());
                })
                .bounds(ctrlX, ty + 134, ctrlW, 18)
                .build();
        this.addRenderableWidget(this.filterBtn);

        // 5 range preset buttons (including 360° circle)
        int presetW = (ctrlW - 12) / 5;
        this.addRenderableWidget(Button.builder(Component.translatable("gui.framebound.settings.preset.courtyard"),
                b -> applyPreset(CameraSettings.COURTYARD))
                .bounds(ctrlX, ty + 167, presetW, 18).build());
        this.addRenderableWidget(Button.builder(Component.translatable("gui.framebound.settings.preset.standard"),
                b -> applyPreset(CameraSettings.STANDARD))
                .bounds(ctrlX + presetW + 3, ty + 167, presetW, 18).build());
        this.addRenderableWidget(Button.builder(Component.translatable("gui.framebound.settings.preset.panorama"),
                b -> applyPreset(CameraSettings.PANORAMA))
                .bounds(ctrlX + (presetW + 3) * 2, ty + 167, presetW, 18).build());
        this.addRenderableWidget(Button.builder(Component.translatable("gui.framebound.settings.preset.island"),
                b -> applyPreset(CameraSettings.ISLAND))
                .bounds(ctrlX + (presetW + 3) * 3, ty + 167, presetW, 18).build());
        this.addRenderableWidget(Button.builder(Component.translatable("gui.framebound.settings.preset.circle"),
                b -> applyPreset(CameraSettings.CIRCLE))
                .bounds(ctrlX + (presetW + 3) * 4, ty + 167, presetW, 18).build());

        // Bottom Save & Cancel
        int halfW = (ctrlW - 4) / 2;
        this.addRenderableWidget(Button.builder(Component.translatable("gui.framebound.settings.save"), btn -> {
                    CameraSettings updated = new CameraSettings(
                            forwardRange, coreRadius, horizontalAngle, edgeStyle, filter, false, circular
                    ).sanitized();
                    ClientPlayNetworking.send(new ModPayloads.UpdateCameraSettingsPayload(hand.ordinal(), updated));
                    this.onClose();
                })
                .bounds(ctrlX, ty + PANEL_H - 30, halfW, 20)
                .build());

        this.addRenderableWidget(Button.builder(Component.translatable("gui.framebound.settings.cancel"), btn -> this.onClose())
                .bounds(ctrlX + halfW + 4, ty + PANEL_H - 30, halfW, 20)
                .build());

        updateControlStates();
        rebuildPreviewTexture();
    }

    private Component shapeLabel() {
        return Component.translatable(circular
                ? "gui.framebound.settings.shape_circle"
                : "gui.framebound.settings.shape_wedge");
    }

    private void updateControlStates() {
        if (this.shapeBtn != null) {
            this.shapeBtn.setMessage(shapeLabel());
        }
        if (this.coreSlider != null) {
            this.coreSlider.active = !this.circular;
            this.coreSlider.refreshMessage();
        }
        if (this.angleSlider != null) {
            this.angleSlider.active = !this.circular;
            this.angleSlider.refreshMessage();
        }
        if (this.forwardSlider != null) {
            this.forwardSlider.refreshMessage();
        }
    }

    private Component edgeStyleLabel() {
        return Component.translatable("gui.framebound.settings.edge_style",
                Component.translatable(edgeStyle.translationKey()));
    }

    private Component filterLabel() {
        return Component.translatable("gui.framebound.settings.filter",
                Component.translatable(filter.translationKey()));
    }

    private void applyPreset(CameraSettings preset) {
        this.forwardRange = preset.forwardRange();
        this.coreRadius = preset.coreRadius();
        this.horizontalAngle = preset.horizontalAngle();
        this.circular = preset.circular();

        this.forwardSlider.setIntValue(this.forwardRange);
        this.coreSlider.setIntValue(this.coreRadius);
        this.angleSlider.setIntValue(this.horizontalAngle);
        updateControlStates();
        rebuildPreviewTexture();
    }

    private void rebuildPreviewTexture() {
        if (this.previewTexture == null) {
            return;
        }
        NativeImage img = this.previewTexture.getPixels();
        if (img == null) {
            return;
        }

        double center = PREVIEW_SIZE / 2.0;
        double blocksPerPixel = SCALE_BLOCKS / center;
        double hHalfRad = Math.toRadians(horizontalAngle * 0.5);
        double hHalfTan = Math.tan(hHalfRad);
        int effectiveAngle = circular ? CameraSettings.CIRCLE_ANGLE : horizontalAngle;

        int terrainPixels = 0;

        for (int py = 0; py < PREVIEW_SIZE; py++) {
            double dz = (py - center) * blocksPerPixel;
            for (int px = 0; px < PREVIEW_SIZE; px++) {
                double dx = (px - center) * blocksPerPixel;
                double dist = Math.hypot(dx, dz);

                int argb = 0xFF1A1613;
                int bx = (int) Math.floor(dx);
                int bz = (int) Math.floor(dz);
                if (Math.floorMod(bx, 32) == 0 || Math.floorMod(bz, 32) == 0) {
                    argb = 0xFF26211C;
                }

                for (int ring : new int[]{64, 128, 192, 256}) {
                    if (Math.abs(dist - ring) < blocksPerPixel * 0.65) {
                        argb = 0xFF39322A;
                    }
                }

                if (Math.abs(dist - clientRenderBlocks) < blocksPerPixel * 0.85) {
                    double angle = Math.atan2(dz, dx);
                    if (((int) Math.floor(angle * 16.0) & 1) == 0) {
                        argb = 0xFF4CA8C8;
                    }
                }

                double signed = MemorySnapshotBuilder.signedDistanceInside(
                        dx, dz, 180.0, 0.0, forwardRange, coreRadius, effectiveAngle
                );

                if (signed >= 0.0) {
                    terrainPixels++;
                    boolean inCore = circular ? (dist <= forwardRange * 0.45) : (dist <= coreRadius);
                    boolean onChunkLine = Math.abs(Math.floorMod(bx, 16)) <= 0 || Math.abs(Math.floorMod(bz, 16)) <= 0;
                    if (inCore) {
                        argb = onChunkLine ? 0xFF72C675 : 0xFF5FB463;
                    } else {
                        argb = onChunkLine ? 0xFF53A35D : 0xFF438D4D;
                    }
                    if (signed < blocksPerPixel * 1.1) {
                        argb = 0xFF8BE08E;
                    }
                } else if (signed >= -MemorySnapshotBuilder.RIM_WIDTH) {
                    switch (edgeStyle) {
                        case MINIMAL_MIST -> {
                            if (signed >= -3.0) {
                                argb = 0xFF4A4E54;
                            }
                        }
                        case CLOUD_LANTERN -> {
                            if (signed >= -3.5) {
                                argb = 0xFFDCEEF8;
                            } else if (signed >= -6.5) {
                                argb = 0xFF9AC0D6;
                            } else {
                                argb = 0xFF557185;
                            }
                            if (signed >= -3.2 && signed < -1.8
                                    && (Math.abs(Math.floorMod(bx, 20)) <= 1 && Math.abs(Math.floorMod(bz, 20)) <= 1)) {
                                argb = 0xFFFFDA66;
                            }
                        }
                        case CHERRY_VEIL -> {
                            if (signed >= -3.5) {
                                argb = 0xFFF7BED5;
                            } else if (signed >= -6.5) {
                                argb = 0xFFD88AA9;
                            } else {
                                argb = 0xFF8E586F;
                            }
                            if (signed >= -3.2 && signed < -1.8
                                    && (Math.abs(Math.floorMod(bx, 20)) <= 1 && Math.abs(Math.floorMod(bz, 20)) <= 1)) {
                                argb = 0xFFFFE594;
                            }
                        }
                        case FLOATING_CLIFF -> {
                            if (signed >= -2.5) {
                                argb = 0xFF67785B;
                            } else if (signed >= -5.5) {
                                argb = 0xFF7B7770;
                            } else if (signed >= -7.5) {
                                argb = 0xFF4E4C49;
                            }
                            if (signed >= -3.2 && signed < -1.8
                                    && (Math.abs(Math.floorMod(bx, 20)) <= 1 && Math.abs(Math.floorMod(bz, 20)) <= 1)) {
                                argb = 0xFFFFCA5E;
                            }
                        }
                    }
                }

                if (!circular) {
                    double forward = -dz;
                    if (forward > 0 && forward <= Math.min(forwardRange, 250)) {
                        double side = Math.abs(dx);
                        if (Math.abs(side - forward * hHalfTan) < blocksPerPixel * 0.75) {
                            argb = 0xFFEBC978;
                        }
                    }
                }

                if (dist <= 4.2) {
                    argb = 0xFFFFD859;
                } else if (dz < -4.0 && dz > -16.0 && Math.abs(dx) < Math.max(1.8, (16.0 + dz) * 0.35)) {
                    argb = 0xFFFFF4D2;
                }

                img.setPixel(px,py,net.minecraft.util.ARGB.fromABGR(abgr(argb)));
            }
        }

        double blockArea = terrainPixels * (blocksPerPixel * blocksPerPixel);
        this.estimatedChunks = Math.max(1, (int) Math.round(blockArea / 256.0));
        this.previewTexture.upload();
    }

    private static int abgr(int argb) {
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        return (a << 24) | (b << 16) | (g << 8) | r;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(graphics, mouseX, mouseY, partialTick);
        int lx = leftX();
        int ty = topY();

        graphics.fill(lx - 4, ty - 4, lx + PANEL_W + 4, ty + PANEL_H + 4, 0xFF4B2B1E);
        graphics.outline(lx - 4, ty - 4, PANEL_W + 8, PANEL_H + 8, 0xFFD9AE62);
        graphics.fill(lx, ty, lx + PANEL_W, ty + PANEL_H, 0xFFF3E7D0);

        graphics.text(this.font, Component.translatable("gui.framebound.settings.title"), lx + 14, ty + 10, 0xFF4A2E1B, false);
        graphics.text(this.font, Component.translatable("gui.framebound.settings.presets"), lx + 184, ty + 156, 0xFF5A4430, false);

        // Film filter palette strip
        int ctrlX = lx + 184;
        int ctrlW = PANEL_W - 198;
        int paletteY = ty + 190;
        graphics.fill(ctrlX, paletteY, ctrlX + ctrlW, paletteY + 26, 0xFFE5D4B7);
        graphics.outline(ctrlX, paletteY, ctrlW, 26, 0xFFB89E7A);
        int[] swatches = filter.swatchColors();
        int swatchW = 14;
        for (int i = 0; i < swatches.length; i++) {
            int sx = ctrlX + 5 + i * (swatchW + 2);
            graphics.fill(sx, paletteY + 6, sx + swatchW, paletteY + 20, swatches[i]);
            graphics.outline(sx, paletteY + 6, swatchW, 14, 0xFF4A2E1B);
        }
        Component filterDesc = Component.translatable("gui.framebound.settings.filter_strip",
                Component.translatable(filter.translationKey()));
        graphics.text(this.font, filterDesc, ctrlX + 74, paletteY + 9, 0xFF4A2E1B, false);

        // Preview diagram frame
        int px = lx + 14;
        int py = ty + 24;
        graphics.fill(px - 2, py - 2, px + PREVIEW_SIZE + 2, py + PREVIEW_SIZE + 2, 0xFF2B231D);
        graphics.outline(px - 2, py - 2, PREVIEW_SIZE + 4, PREVIEW_SIZE + 4, 0xFFB89E7A);
        if (this.previewTexture != null) {
            graphics.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, PREVIEW_TEX_ID,px,py,0.0f,0.0f,PREVIEW_SIZE,PREVIEW_SIZE,1, 1, 1, 1);
        }

        graphics.centeredText(this.font, Component.translatable("gui.framebound.settings.front_dir"),
                px + PREVIEW_SIZE / 2, py + 4, 0xFFDCE6EE);

        int infoY = py + PREVIEW_SIZE + 6;
        String speedKey = estimatedChunks <= 35 ? "gui.framebound.settings.speed_fast"
                : (estimatedChunks <= 120 ? "gui.framebound.settings.speed_medium" : "gui.framebound.settings.speed_large");
        graphics.text(this.font,
                Component.translatable("gui.framebound.settings.stats", estimatedChunks, Component.translatable(speedKey)),
                px, infoY, 0xFF4A2E1B, false);

        if (forwardRange > clientRenderBlocks) {
            graphics.text(this.font,
                    Component.translatable("gui.framebound.settings.render_warn", clientRenderBlocks),
                    px, infoY + 11, 0xFFB84A1E, false);
        } else {
            graphics.text(this.font,
                    Component.translatable("gui.framebound.settings.legend"),
                    px, infoY + 11, 0xFF6B5640, false);
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public void removed() {
        super.removed();
        if (this.previewTexture != null) {
            Minecraft.getInstance().getTextureManager().release(PREVIEW_TEX_ID);
            this.previewTexture.close();
            this.previewTexture = null;
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @FunctionalInterface
    private interface IntLabelProvider {
        Component label(int value);
    }

    @FunctionalInterface
    private interface IntConsumer {
        void accept(int value);
    }

    private static final class IntSlider extends AbstractSliderButton {
        private final int min;
        private final int max;
        private final int step;
        private final IntLabelProvider labelProvider;
        private final IntConsumer onChange;
        private int current;

        IntSlider(
                int x, int y, int width, int height,
                int min, int max, int step, int initial,
                IntLabelProvider labelProvider, IntConsumer onChange
        ) {
            super(x, y, width, height, labelProvider.label(initial),
                    (double) (Mth.clamp(initial, min, max) - min) / (max - min));
            this.min = min;
            this.max = max;
            this.step = step;
            this.current = Mth.clamp(initial, min, max);
            this.labelProvider = labelProvider;
            this.onChange = onChange;
            updateMessage();
        }

        void setIntValue(int val) {
            this.current = Mth.clamp(val, min, max);
            this.value = (double) (this.current - min) / (max - min);
            updateMessage();
        }

        void refreshMessage() {
            updateMessage();
        }

        private int snappedValue() {
            int raw = min + (int) Math.round(this.value * (max - min));
            int snapped = min + ((raw - min + step / 2) / step) * step;
            return Mth.clamp(snapped, min, max);
        }

        @Override
        protected void updateMessage() {
            this.setMessage(labelProvider.label(snappedValue()));
        }

        @Override
        protected void applyValue() {
            int next = snappedValue();
            if (next != this.current) {
                this.current = next;
                onChange.accept(next);
            }
        }
    }
}
