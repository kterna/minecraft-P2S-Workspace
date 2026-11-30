package com.p2s.mixin.client;

import com.p2s.P2SWorkbenchScreen;
import com.p2s.preview.OrbitCamera;
import net.minecraft.client.Camera;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Replaces the rendered viewpoint while {@link OrbitCamera} is active so the camera looks dead-center
 * at the region target while {@link GameRendererMixin} shifts the projection cleanly into the preview pane.
 */
@Mixin(Camera.class)
public abstract class CameraMixin {
    @Shadow
    private boolean detached;

    @Shadow
    protected abstract void setRotation(float yaw, float pitch);

    @Shadow
    protected abstract void setPosition(net.minecraft.world.phys.Vec3 pos);

    @Inject(method = "setup", at = @At("TAIL"))
    private void p2s$orbit(BlockGetter level, Entity entity, boolean detachedView, boolean mirrored,
                           float partialTick, CallbackInfo info) {
        if (OrbitCamera.active()) {
            setRotation(OrbitCamera.yaw(), Mth.clamp(OrbitCamera.pitch(), -89f, 89f));
            setPosition(OrbitCamera.position());
            detached = true;
            return;
        }
        // Fallback only when user explicitly toggles back to Player View.
        float yawOffset = P2SWorkbenchScreen.activePreviewYawOffset();
        float pitchOffset = P2SWorkbenchScreen.activePreviewPitchOffset();
        if (yawOffset != 0f || pitchOffset != 0f) {
            Camera self = (Camera) (Object) this;
            setRotation(self.getYRot() - yawOffset, Mth.clamp(self.getXRot() + pitchOffset, -89f, 89f));
        }
    }
}
