package com.p2s.mixin.client;

import com.p2s.compat.P2SWorldRenderCompat;
import net.minecraft.client.render.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Dispatches world-space translucent overlay rendering after translucent terrain in MC 1.13.2. */
@Mixin(GameRenderer.class)
public abstract class GameRendererRenderMixin {
    @Inject(
            method = "renderCenter(FJ)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/GlStateManager;method_4371()V",
                    shift = At.Shift.AFTER
            )
    )
    private void p2s$afterTranslucent(float partialTick, long finishNanoTime, CallbackInfo info) {
        P2SWorldRenderCompat.fireAfterTranslucent(partialTick);
    }
}
