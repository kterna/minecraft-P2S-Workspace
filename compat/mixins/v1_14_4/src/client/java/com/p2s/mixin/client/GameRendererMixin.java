package com.p2s.mixin.client;

import com.p2s.compat.P2SWorldRenderCompat;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Dispatches world-space translucent overlay rendering after translucent terrain in MC 1.14.4 GameRenderer.render. */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    @Shadow
    @Final
    private Camera mainCamera;

    @Inject(
            method = "render(FJ)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/blaze3d/platform/GlStateManager;disableFog()V",
                    shift = At.Shift.AFTER
            )
    )
    private void p2s$afterTranslucent(float partialTick, long finishNanoTime, CallbackInfo info) {
        P2SWorldRenderCompat.fireAfterTranslucent(this.mainCamera);
    }
}
