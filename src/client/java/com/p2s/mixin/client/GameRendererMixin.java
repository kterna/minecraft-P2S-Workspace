package com.p2s.mixin.client;

import com.p2s.preview.OrbitCamera;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Suppresses first-person held hand/item rendering (and screen overlays) while Studio's detached
 * region camera is active, because {@code GameRenderer.renderItemInHand} checks {@code CameraType}
 * rather than {@code Camera.isDetached()}.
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
}
