package com.p2s.mixin.client;

import net.minecraft.client.gui.components.Button;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** ClickableWidget height accessor for MC 1.13.2. */
@Mixin(Button.class)
public interface P2SButtonAccess {
    @Accessor("height")
    int p2s$height();
}
