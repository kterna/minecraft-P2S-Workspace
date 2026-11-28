package com.p2s.mixin.client;

import com.p2s.compat.P2SHudCompat;
import net.minecraft.client.gui.Gui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Dispatches HUD overlay rendering at the end of vanilla Gui.render in MC 1.14.4 (no fabric-rendering-v1 HudRenderCallback). */
@Mixin(Gui.class)
public abstract class GuiMixin {
    @Inject(method = "render(F)V", at = @At("RETURN"))
    private void p2s$afterGuiRender(float partialTick, CallbackInfo info) {
        P2SHudCompat.fireHudRender();
    }
}
