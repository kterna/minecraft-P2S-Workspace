package com.p2s.mixin.client;

import com.p2s.P2SWorkbenchScreen;
import com.p2s.compat.P2SWorldRenderCompat;
import com.p2s.preview.BuildViewCaptureManager;
import com.p2s.preview.OrbitCamera;
import net.minecraft.client.GlStateManager;
import net.minecraft.client.render.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Dispatches world-space translucent overlay rendering and configures Studio preview camera/projection in MC 1.13.2. */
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

    @Inject(method = "renderCenter(FJ)V", at = @At("TAIL"))
    private void p2s$postLevelRenderCapture(float partialTick, long finishNanoTime, CallbackInfo info) {
        BuildViewCaptureManager.onPostLevelRender();
    }

    @Inject(method = "method_3172(F)V", at = @At("HEAD"), cancellable = true)
    private void p2s$hideHandInRegionPreview(float partialTick, CallbackInfo ci) {
        if (OrbitCamera.active()) {
            ci.cancel();
        }
    }

    @Inject(method = "method_3196(FZ)D", at = @At("HEAD"), cancellable = true)
    private void p2s$architecturalPreviewFov(float partialTick, boolean useFovSetting, CallbackInfoReturnable<Double> cir) {
        if (OrbitCamera.active() && useFovSetting && P2SWorkbenchScreen.activePreviewViewportParams() != null) {
            cir.setReturnValue(OrbitCamera.PREVIEW_FOV_DEG);
        }
    }

    @Inject(
            method = "applyCameraTransformations(F)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/GlStateManager;loadIdentitiy()V",
                    ordinal = 0,
                    shift = At.Shift.AFTER
            )
    )
    private void p2s$shiftProjectionInCamera(float partialTick, CallbackInfo ci) {
        applyPreviewProjectionShift();
    }

    @Inject(
            method = "renderCenter(FJ)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/GlStateManager;loadIdentitiy()V",
                    shift = At.Shift.AFTER
            )
    )
    private void p2s$shiftProjectionInRenderCenter(float partialTick, long finishNanoTime, CallbackInfo ci) {
        applyPreviewProjectionShift();
    }

    @Inject(
            method = "method_3206(Lnet/minecraft/client/render/WorldRenderer;FDDD)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/GlStateManager;loadIdentitiy()V",
                    shift = At.Shift.AFTER
            )
    )
    private void p2s$shiftProjectionInClouds(
            net.minecraft.client.render.WorldRenderer worldRenderer,
            float partialTick,
            double x,
            double y,
            double z,
            CallbackInfo ci) {
        applyPreviewProjectionShift();
    }

    private static void applyPreviewProjectionShift() {
        if (!OrbitCamera.active()) {
            return;
        }
        double[] vp = P2SWorkbenchScreen.activePreviewViewportParams();
        if (vp != null) {
            GlStateManager.method_4348((float) vp[0], (float) vp[1], 0.0F);
        }
    }
}
