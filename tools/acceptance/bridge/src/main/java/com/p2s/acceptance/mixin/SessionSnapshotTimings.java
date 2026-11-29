package com.p2s.acceptance.mixin;

import com.p2s.ClientAgentManager;
import com.p2s.FrameProbe;
import com.p2s.store.SessionPersistence;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value=ClientAgentManager.class, remap=false)
abstract class SessionSnapshotTimings {
    @Inject(method="snapshotSessionLocked", at=@At("HEAD"), require=0)
    private static void before(CallbackInfoReturnable<SessionPersistence.SavedSession> result) {
        FrameProbe.mark("snapshot.begin", null);
    }
    @Inject(method="snapshotSessionLocked", at=@At("RETURN"), require=0)
    private static void after(CallbackInfoReturnable<SessionPersistence.SavedSession> result) {
        FrameProbe.mark("snapshot.end", result.getReturnValue());
    }
}
