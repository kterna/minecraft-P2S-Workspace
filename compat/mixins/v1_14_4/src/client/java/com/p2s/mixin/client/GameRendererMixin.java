package com.p2s.mixin.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.p2s.P2SWorkbenchScreen;
import com.p2s.compat.P2SWorldRenderCompat;
import com.p2s.preview.BuildViewCaptureManager;
import com.p2s.preview.OrbitCamera;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Dispatches world-space translucent overlay rendering and configures Studio preview camera/projection in MC 1.14.4. */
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

    @Inject(method = "render(FJ)V", at = @At("TAIL"))
    private void p2s$postLevelRenderCapture(float partialTick, long finishNanoTime, CallbackInfo info) {
        BuildViewCaptureManager.onPostLevelRender();
    }

    @Inject(method = "renderItemInHand(Lnet/minecraft/client/Camera;F)V", at = @At("HEAD"), cancellable = true)
    private void p2s$hideHandInRegionPreview(Camera camera, float partialTicks, CallbackInfo ci) {
        if (OrbitCamera.active()) {
            ci.cancel();
        }
    }

    @Inject(method = "getFov(Lnet/minecraft/client/Camera;FZ)D", at = @At("HEAD"), cancellable = true)
    private void p2s$architecturalPreviewFov(
            Camera camera, float partialTicks, boolean useFovSetting, CallbackInfoReturnable<Double> cir) {
        if (OrbitCamera.active() && useFovSetting && P2SWorkbenchScreen.activePreviewViewportParams() != null) {
            cir.setReturnValue(OrbitCamera.PREVIEW_FOV_DEG);
        }
    }

    @Inject(
            method = "setupCamera(F)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/blaze3d/platform/GlStateManager;loadIdentity()V",
                    ordinal = 0,
                    shift = At.Shift.AFTER
            )
    )
    private void p2s$shiftProjectionInSetup(float partialTicks, CallbackInfo ci) {
        applyPreviewProjectionShift();
    }

    @Inject(
            method = "render(FJ)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/blaze3d/platform/GlStateManager;loadIdentity()V",
                    shift = At.Shift.AFTER
            )
    )
    private void p2s$shiftProjectionInRender(float partialTicks, long finishNanoTime, CallbackInfo ci) {
        applyPreviewProjectionShift();
    }

    @Inject(
            method = "prepareAndRenderClouds(Lnet/minecraft/client/Camera;Lnet/minecraft/client/renderer/LevelRenderer;FDDD)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/blaze3d/platform/GlStateManager;loadIdentity()V",
                    shift = At.Shift.AFTER
            )
    )
    private void p2s$shiftProjectionInClouds(
            Camera camera,
            net.minecraft.client.renderer.LevelRenderer levelRenderer,
            float partialTicks,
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
            GlStateManager.translatef((float) vp[0], (float) vp[1], 0.0F);
        }
    }
}
