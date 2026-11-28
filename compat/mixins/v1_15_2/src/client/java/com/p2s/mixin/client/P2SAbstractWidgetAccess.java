package com.p2s.mixin.client;

import net.minecraft.client.gui.components.AbstractWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** AbstractWidget accessor for MC <= 1.15.2 (before public getHeight() existed). */
@Mixin(AbstractWidget.class)
public interface P2SAbstractWidgetAccess {
    @Accessor("height")
    int p2s$height();
}
