package com.framebound.client.gui;

import com.framebound.client.PassageOptions;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public final class TravelSettingsScreen extends Screen {
    public TravelSettingsScreen() {
        super(Component.translatable("travel.framebound.title"));
    }

    private Component mode() {
        return Component.translatable("travel.framebound."+PassageOptions.mode);
    }

    private Component toggle(String option,boolean enabled) {
        return Component.translatable("travel.framebound."+option,
                Component.translatable(enabled ? "options.on" : "options.off"));
    }

    @Override protected void init() {
        int x=width/2-110,y=height/2-42;
        addRenderableWidget(Button.builder(mode(),button -> {
            PassageOptions.cycle(minecraft.hasShiftDown()?-1:1);
            button.setMessage(mode());
        }).bounds(x,y,220,20).build());
        addRenderableWidget(Button.builder(toggle("quick",PassageOptions.quick),button -> {
            PassageOptions.quick=!PassageOptions.quick;
            button.setMessage(toggle("quick",PassageOptions.quick));
        }).bounds(x,y+44,220,20).build());
        addRenderableWidget(Button.builder(toggle("reverse",PassageOptions.reverse),button -> {
            PassageOptions.reverse=!PassageOptions.reverse;
            button.setMessage(toggle("reverse",PassageOptions.reverse));
        }).bounds(x,y+68,220,20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.done"),button -> onClose())
                .bounds(x+45,y+98,130,20).build());
    }

    @Override public void extractBackground(GuiGraphicsExtractor g,int mx,int my,float partial) {
        int x=width/2,y=height/2;
        g.fill(0,0,width,height,0x99090411);
        g.fillGradient(x-126,y-81,x+126,y+88,0xFA183533,0xFA101F26);
        g.outline(x-126,y-81,252,169,0xFFDBB478);
        g.centeredText(font,title,x,y-66,0xFFFFDB87);
        g.centeredText(font,Component.translatable("travel.framebound.hint"),x,y-15,0xFFF4E4C6);
    }

    @Override public void removed() { PassageOptions.save(); }
}
