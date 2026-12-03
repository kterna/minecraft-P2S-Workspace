package com.p2s.mixin.client;

import com.p2s.preview.BuildViewCaptureManager;
import com.p2s.preview.OrbitCamera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.joml.Matrix4fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hides the first-person held hand/item overlays while Studio's detached preview camera is active. */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    @Inject(method = "renderItemInHand", at = @At("HEAD"), cancellable = true)
    private void p2s$hideHandInRegionPreview(
            CameraRenderState cameraRenderState, float partialTicks, Matrix4fc viewMatrix, CallbackInfo ci) {
        if (OrbitCamera.active()) {
            ci.cancel();
        }
    }

    @Inject(method = "renderLevel", at = @At("TAIL"))
    private void p2s$postLevelRenderCapture(DeltaTracker deltaTracker, CallbackInfo ci) {
        BuildViewCaptureManager.onPostLevelRender();
    }
}
