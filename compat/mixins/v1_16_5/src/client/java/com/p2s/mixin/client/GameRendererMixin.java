package com.p2s.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Matrix4f;
import com.p2s.P2SWorkbenchScreen;
import com.p2s.preview.BuildViewCaptureManager;
import com.p2s.preview.OrbitCamera;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Configures Studio's detached preview camera, FOV, and projection offset in MC 1.16.5. */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    @Inject(method = "renderItemInHand", at = @At("HEAD"), cancellable = true)
    private void p2s$hideHandInRegionPreview(
            PoseStack poseStack, Camera camera, float partialTicks, CallbackInfo ci) {
        if (OrbitCamera.active()) {
            ci.cancel();
        }
    }

    @Inject(method = "getFov", at = @At("HEAD"), cancellable = true)
    private void p2s$architecturalPreviewFov(
            Camera camera, float partialTicks, boolean useFovSetting, CallbackInfoReturnable<Double> cir) {
        if (OrbitCamera.active() && useFovSetting && P2SWorkbenchScreen.activePreviewViewportParams() != null) {
            cir.setReturnValue(OrbitCamera.PREVIEW_FOV_DEG);
        }
    }

    @Inject(method = "getProjectionMatrix", at = @At("RETURN"), cancellable = true)
    private void p2s$shiftProjectionToPreviewCard(
            Camera camera, float partialTicks, boolean useFovSetting, CallbackInfoReturnable<Matrix4f> cir) {
        if (!OrbitCamera.active()) {
            return;
        }
        double[] vp = P2SWorkbenchScreen.activePreviewViewportParams();
        if (vp == null) {
            return;
        }
        Matrix4f base = cir.getReturnValue();
        if (base == null) {
            return;
        }
        Matrix4f shifted = Matrix4f.createTranslateMatrix((float) vp[0], (float) vp[1], 0f);
        shifted.multiply(base);
        cir.setReturnValue(shifted);
    }

    @Inject(method = "renderLevel", at = @At("TAIL"))
    private void p2s$postLevelRenderCapture(float partialTicks, long finishTimeNano, PoseStack poseStack, CallbackInfo ci) {
        BuildViewCaptureManager.onPostLevelRender();
    }
}
