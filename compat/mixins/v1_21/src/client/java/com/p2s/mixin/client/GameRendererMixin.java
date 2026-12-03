package com.p2s.mixin.client;

import com.p2s.P2SWorkbenchScreen;
import com.p2s.preview.BuildViewCaptureManager;
import com.p2s.preview.OrbitCamera;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Configures Studio's detached preview camera cleanly:
 * 1. Suppresses first-person held hand/item overlays.
 * 2. Switches to a telephoto architectural FOV (36 deg) to eliminate wide-angle edge shear.
 * 3. Translates the projection in 2D clip-space directly into the right preview rectangle so the
 *    camera optical axis looks straight at the region center with zero off-axis trapezoidal skew.
 */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    @Inject(method = "renderItemInHand", at = @At("HEAD"), cancellable = true)
    private void p2s$hideHandInRegionPreview(
            Camera camera, float partialTicks, Matrix4f projectionMatrix, CallbackInfo ci) {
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
    private void p2s$shiftProjectionToPreviewCard(double fov, CallbackInfoReturnable<Matrix4f> cir) {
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
        Matrix4f shifted = new Matrix4f()
                .translation((float) vp[0], (float) vp[1], 0f)
                .mul(base);
        cir.setReturnValue(shifted);
    }

    @Inject(method = "renderLevel", at = @At("TAIL"))
    private void p2s$postLevelRenderCapture(DeltaTracker deltaTracker, CallbackInfo ci) {
        BuildViewCaptureManager.onPostLevelRender();
    }
}
