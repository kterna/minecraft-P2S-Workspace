package com.p2s.compat;

import com.p2s.mixin.client.P2SEditBoxAccess;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/** Base EditBox adapter for MC 26.1+ (extractWidgetRenderState + GuiGraphicsExtractor). */
public class P2SEditBoxBase extends EditBox {
    public P2SEditBoxBase(Font font, int x, int y, int width, int height, Component message) {
        super(font, x, y, width, height, message);
    }

    @Override
    public void extractWidgetRenderState(GuiGraphicsExtractor gfx, int mouseX, int mouseY, float partialTick) {
        p2sRenderWidget(new P2SGfx(gfx), mouseX, mouseY, partialTick);
    }

    protected void p2sRenderWidget(P2SGfx gfx, int mouseX, int mouseY, float partialTick) {
        super.extractWidgetRenderState(gfx.unwrap(), mouseX, mouseY, partialTick);
    }

    protected int p2sX() {
        return getX();
    }

    protected int p2sY() {
        return getY();
    }

    protected boolean p2sIsHovered() {
        return super.isHovered();
    }

    protected Component p2sHint() {
        return ((P2SEditBoxAccess) this).p2s$hint();
    }

    protected boolean p2sIsBordered() {
        return super.isBordered();
    }

    protected boolean p2sCursorVisible() {
        return (P2SGameCompat.millis() - ((P2SEditBoxAccess) this).p2s$focusedTime()) / 300 % 2 == 0;
    }

    protected FormattedCharSequence p2sFormat(String text, int offset) {
        return ((P2SEditBoxAccess) this).p2s$applyFormat(text, offset);
    }
}
