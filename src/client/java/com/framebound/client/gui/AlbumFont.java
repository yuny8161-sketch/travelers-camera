package com.framebound.client.gui;

import com.framebound.client.mixin.AlbumFontAccessor;
import net.minecraft.client.gui.Font;

import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix4f;

/** Keep vanilla EditBox measurement, selection and cursor positioning on the same font as the page. */
final class AlbumFont extends Font {
    private static final Identifier ALBUM = Identifier.fromNamespaceAndPath("framebound", "album");

    AlbumFont(Font original) {
        super(new Font.Provider() {
            final Font.Provider parent=((AlbumFontAccessor)original).framebound$provider();
            public net.minecraft.client.gui.GlyphSource glyphs(net.minecraft.network.chat.FontDescription desc) { return parent.glyphs(new net.minecraft.network.chat.FontDescription.Resource(ALBUM)); }
            public net.minecraft.client.gui.font.glyphs.EffectGlyph effect(){return parent.effect();}
        });
    }
}
