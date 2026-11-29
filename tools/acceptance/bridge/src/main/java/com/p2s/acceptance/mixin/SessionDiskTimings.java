package com.p2s.acceptance.mixin;

import com.p2s.FrameProbe;
import com.p2s.store.SessionPersistence;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value=SessionPersistence.class, remap=false)
abstract class SessionDiskTimings {
    @Inject(method="saveSession", at=@At("HEAD"), require=0)
    private static void before(SessionPersistence.SavedSession session, CallbackInfo callback) {
        FrameProbe.mark("write.begin", session);
    }
    @Inject(method="saveSession", at=@At("RETURN"), require=0)
    private static void after(SessionPersistence.SavedSession session, CallbackInfo callback) {
        FrameProbe.mark("write.end", session);
    }
}
