package com.p2s.compat;

import com.mojang.blaze3d.vertex.PoseStack;
import com.p2s.mixin.client.P2SEditBoxAccess;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/** Base EditBox adapter for MC <= 1.16.5 (PoseStack renderButton, public x/y, no hint field). */
public class P2SEditBoxBase extends EditBox {
    public P2SEditBoxBase(Font font, int x, int y, int width, int height, Component message) {
        super(font, x, y, width, height, message);
    }

    @Override
    public void renderButton(PoseStack pose, int mouseX, int mouseY, float partialTick) {
        p2sRenderWidget(new P2SGfx(pose), mouseX, mouseY, partialTick);
    }

    protected void p2sRenderWidget(P2SGfx gfx, int mouseX, int mouseY, float partialTick) {
        super.renderButton(gfx.unwrap(), mouseX, mouseY, partialTick);
    }

    protected int p2sX() {
        return this.x;
    }

    protected int p2sY() {
        return this.y;
    }

    protected boolean p2sIsHovered() {
        return this.isHovered;
    }

    protected Component p2sHint() {
        return null;
    }

    protected boolean p2sIsBordered() {
        return ((P2SEditBoxAccess) this).p2s$bordered();
    }

    protected boolean p2sCursorVisible() {
        return ((P2SEditBoxAccess) this).p2s$frame() / 6 % 2 == 0;
    }

    protected FormattedCharSequence p2sFormat(String text, int offset) {
        return ((P2SEditBoxAccess) this).p2s$formatter().apply(text, offset);
    }
}
