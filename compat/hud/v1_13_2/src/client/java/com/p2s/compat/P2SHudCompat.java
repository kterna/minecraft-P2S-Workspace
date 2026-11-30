package com.p2s.compat;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/** HUD render registration compat for MC 1.13.2 (Mixin-dispatched after vanilla InGameHud.render). */
public final class P2SHudCompat {
    private static final List<Consumer<P2SGfx>> LISTENERS = new CopyOnWriteArrayList<>();

    private P2SHudCompat() {
    }

    public static void register(Consumer<P2SGfx> renderer) {
        if (renderer != null) {
            LISTENERS.add(renderer);
        }
    }

    public static void fireHudRender() {
        if (LISTENERS.isEmpty()) {
            return;
        }
        P2SGfx gfx = new P2SGfx();
        for (Consumer<P2SGfx> listener : LISTENERS) {
            listener.accept(gfx);
        }
    }
}
