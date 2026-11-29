package com.p2s.mixin.client;

import com.p2s.P2SWorkbenchScreen;
import com.p2s.preview.OrbitCamera;
import net.minecraft.client.Camera;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Replaces the rendered viewpoint while {@link OrbitCamera} is active so the right-hand preview
 * viewport behaves as a detached 3D region camera without moving the player.
 */
@Mixin(Camera.class)
public abstract class CameraMixin {
    @Shadow
    private boolean detached;

    @Shadow
    protected abstract void setRotation(float yaw, float pitch);

    @Shadow
    protected abstract void setPosition(Vec3 pos);

    @Inject(method = "setup", at = @At("TAIL"))
    private void p2s$orbit(BlockGetter level, Entity entity, boolean detachedView, boolean mirrored,
                           float partialTick, CallbackInfo info) {
        if (OrbitCamera.active()) {
            setRotation(OrbitCamera.yaw(), Mth.clamp(OrbitCamera.pitch(), -89f, 89f));
            Camera self = (Camera) (Object) this;
            Vec3 camPos = OrbitCamera.position();
            double[] vp = P2SWorkbenchScreen.activePreviewViewportParams();
            if (vp != null) {
                double ndcX = vp[0];
                double ndcY = vp[1];
                double aspect = vp[2];
                double fovY = vp[3];
                double halfTanV = Math.tan(Math.toRadians(fovY * 0.5));
                double halfTanH = halfTanV * aspect;
                double d = OrbitCamera.distance();
                Vector3f left = self.getLeftVector();
                Vector3f up = self.getUpVector();
                double shiftLeft = d * ndcX * halfTanH;
                double shiftUp = d * ndcY * halfTanV;
                camPos = camPos.add(
                        left.x() * shiftLeft - up.x() * shiftUp,
                        left.y() * shiftLeft - up.y() * shiftUp,
                        left.z() * shiftLeft - up.z() * shiftUp
                );
            }
            setPosition(camPos);
            // Hide first-person hand; EntityRenderDispatcherMixin hides the player model.
            detached = true;
            return;
        }
        float yawOffset = P2SWorkbenchScreen.activePreviewYawOffset();
        float pitchOffset = P2SWorkbenchScreen.activePreviewPitchOffset();
        if (yawOffset != 0f || pitchOffset != 0f) {
            Camera self = (Camera) (Object) this;
            setRotation(self.getYRot() - yawOffset, Mth.clamp(self.getXRot() + pitchOffset, -89f, 89f));
        }
    }
}
