package com.p2s.mixin.client;

import com.p2s.P2SWorkbenchScreen;
import com.p2s.preview.OrbitCamera;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Replaces the rendered viewpoint, FOV, and projection offset while {@link OrbitCamera} is active. */
@Mixin(Camera.class)
public abstract class CameraMixin {
    @Shadow
    private boolean detached;

    @Shadow
    protected abstract void setRotation(float yaw, float pitch);

    @Shadow
    protected abstract void setPosition(double x, double y, double z);

    @Inject(
            method = "update",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/Camera;alignWithEntity(F)V",
                    shift = At.Shift.AFTER
            )
    )
    private void p2s$orbit(DeltaTracker deltaTracker, CallbackInfo info) {
        if (OrbitCamera.active()) {
            setRotation(OrbitCamera.yaw(), Mth.clamp(OrbitCamera.pitch(), -89f, 89f));
            Vec3 pos = OrbitCamera.position();
            setPosition(pos.x, pos.y, pos.z);
            detached = true;
            return;
        }
        float yawOffset = P2SWorkbenchScreen.activePreviewYawOffset();
        float pitchOffset = P2SWorkbenchScreen.activePreviewPitchOffset();
        if (yawOffset != 0f || pitchOffset != 0f) {
            Camera self = (Camera) (Object) this;
            setRotation(self.yRot() - yawOffset, Mth.clamp(self.xRot() + pitchOffset, -89f, 89f));
        }
    }

    @Inject(method = "calculateFov(F)F", at = @At("HEAD"), cancellable = true)
    private void p2s$architecturalPreviewFov(float partialTick, CallbackInfoReturnable<Float> cir) {
        if (OrbitCamera.active() && P2SWorkbenchScreen.activePreviewViewportParams() != null) {
            cir.setReturnValue((float) OrbitCamera.PREVIEW_FOV_DEG);
        }
    }

    @Inject(
            method = "extractRenderState(Lnet/minecraft/client/renderer/state/level/CameraRenderState;Lnet/minecraft/client/DeltaTracker;)V",
            at = @At("TAIL")
    )
    private void p2s$shiftProjectionToPreviewCard(
            CameraRenderState cameraRenderState, DeltaTracker deltaTracker, CallbackInfo ci) {
        if (!OrbitCamera.active() || cameraRenderState == null || cameraRenderState.projectionMatrix == null) {
            return;
        }
        double[] vp = P2SWorkbenchScreen.activePreviewViewportParams();
        if (vp == null) {
            return;
        }
        Matrix4f shifted = new Matrix4f()
                .translation((float) vp[0], (float) vp[1], 0f)
                .mul(cameraRenderState.projectionMatrix);
        cameraRenderState.projectionMatrix.set(shifted);
    }
}
