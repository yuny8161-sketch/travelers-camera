package com.framebound.client.gui;

import com.framebound.client.mixin.AlbumFontAccessor;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix4f;

/** Keep vanilla EditBox measurement, selection and cursor positioning on the same font as the page. */
final class AlbumFont extends Font {
    private static final ResourceLocation ALBUM = ResourceLocation.fromNamespaceAndPath("framebound", "album");

    AlbumFont(Font original) {
        super(ignored -> ((AlbumFontAccessor) original).framebound$getFontSets().apply(ALBUM), false);
    }

    // EditBox requests shadows even on light paper. Suppress them only on this font instance.
    @Override
    public int drawInBatch(FormattedCharSequence text, float x, float y, int color, boolean shadow,
                           Matrix4f matrix, MultiBufferSource buffers, DisplayMode mode, int background, int light) {
        return super.drawInBatch(text, x, y, color, false, matrix, buffers, mode, background, light);
    }

    @Override
    public int drawInBatch(String text, float x, float y, int color, boolean shadow, Matrix4f matrix,
                           MultiBufferSource buffers, DisplayMode mode, int background, int light, boolean bidi) {
        return super.drawInBatch(text, x, y, color, false, matrix, buffers, mode, background, light, bidi);
    }
}
