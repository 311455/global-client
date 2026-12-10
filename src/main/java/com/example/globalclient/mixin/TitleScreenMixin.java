package com.example.globalclient.mixin;

import com.example.globalclient.GlobalClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.screen.multiplayer.MultiplayerScreen;
import net.minecraft.client.gui.screen.option.OptionsScreen;
import net.minecraft.client.gui.screen.world.SelectWorldScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Podmienia panel przycisków ekranu startowego na pionowy pasek po lewej,
 * w stylu "Temple.nz", i dorysowuje własny napis zamiast logo Minecrafta.
 * Tło (wirujący panoram) zostaje bez zmian, bo rysuje je oryginalny render().
 */
@Mixin(TitleScreen.class)
public abstract class TitleScreenMixin extends Screen {

    protected TitleScreenMixin(Text title) { super(title); }

    @Inject(method = "init", at = @At("TAIL"))
    private void globalclient$rebuildMenu(CallbackInfo ci) {
        this.clearChildren();

        int bw = 150, bh = 20, gap = 4;
        int cx = 16;
        int cy = this.height / 2 - (bh + gap) * 2;

        this.addDrawableChild(ButtonWidget.builder(Text.literal("Singleplayer"),
                b -> this.client.setScreen(new SelectWorldScreen(this)))
                .dimensions(cx, cy, bw, bh).build());
        cy += bh + gap;

        this.addDrawableChild(ButtonWidget.builder(Text.literal("Multiplayer"),
                b -> this.client.setScreen(new MultiplayerScreen(this)))
                .dimensions(cx, cy, bw, bh).build());
        cy += bh + gap;

        this.addDrawableChild(ButtonWidget.builder(Text.literal("Global Client"),
                b -> this.client.setScreen(new GlobalClient.Gui()))
                .dimensions(cx, cy, bw, bh).build());
        cy += bh + gap;

        this.addDrawableChild(ButtonWidget.builder(Text.literal("Options"),
                b -> this.client.setScreen(new OptionsScreen(this, this.client.options)))
                .dimensions(cx, cy, bw, bh).build());
        cy += bh + gap;

        this.addDrawableChild(ButtonWidget.builder(Text.literal("Quit Game"),
                b -> this.client.scheduleStop())
                .dimensions(cx, cy, bw, bh).build());
    }

    @Inject(method = "render", at = @At("TAIL"))
    private void globalclient$drawLogo(DrawContext context, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        context.drawCenteredTextWithShadow(this.textRenderer, "§6§lGLOBAL CLIENT",
                this.width / 2 + 90, this.height / 2 - 10, 0xFFFFFFFF);
    }
}
