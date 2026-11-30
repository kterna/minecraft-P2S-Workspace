package com.p2s.compat;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** Client connection, tick, and block interaction lifecycle hooks for MC 1.13.2 (pure Mixin, no fabric-api). */
public final class P2SClientLifecycleCompat {
    private static final List<Consumer<Minecraft>> JOIN_LISTENERS = new CopyOnWriteArrayList<>();
    private static final List<Consumer<Minecraft>> DISCONNECT_LISTENERS = new CopyOnWriteArrayList<>();
    private static final List<Consumer<Minecraft>> END_TICK_LISTENERS = new CopyOnWriteArrayList<>();
    private static final List<SelectionHandler> SELECTION_HANDLERS = new CopyOnWriteArrayList<>();

    private static final class SelectionHandler {
        final Predicate<Player> selectionToolHeld;
        final Consumer<BlockPos> onLeftClick;
        final Consumer<BlockPos> onRightClick;

        SelectionHandler(Predicate<Player> selectionToolHeld, Consumer<BlockPos> onLeftClick, Consumer<BlockPos> onRightClick) {
            this.selectionToolHeld = selectionToolHeld;
            this.onLeftClick = onLeftClick;
            this.onRightClick = onRightClick;
        }
    }

    private P2SClientLifecycleCompat() {
    }

    public static void registerJoin(Consumer<Minecraft> listener) {
        if (listener != null) {
            JOIN_LISTENERS.add(listener);
        }
    }

    public static void registerDisconnect(Consumer<Minecraft> listener) {
        if (listener != null) {
            DISCONNECT_LISTENERS.add(listener);
        }
    }

    public static void registerEndClientTick(Consumer<Minecraft> listener) {
        if (listener != null) {
            END_TICK_LISTENERS.add(listener);
        }
    }

    public static void fireJoin(Minecraft client) {
        if (client == null || JOIN_LISTENERS.isEmpty()) {
            return;
        }
        execute(client, () -> {
            for (Consumer<Minecraft> listener : JOIN_LISTENERS) {
                listener.accept(client);
            }
        });
    }

    public static void fireDisconnect(Minecraft client) {
        if (client == null || DISCONNECT_LISTENERS.isEmpty()) {
            return;
        }
        execute(client, () -> {
            for (Consumer<Minecraft> listener : DISCONNECT_LISTENERS) {
                listener.accept(client);
            }
        });
    }

    public static void fireEndClientTick(Minecraft client) {
        if (client == null || END_TICK_LISTENERS.isEmpty()) {
            return;
        }
        for (Consumer<Minecraft> listener : END_TICK_LISTENERS) {
            listener.accept(client);
        }
    }

    public static Screen currentScreen(Minecraft client) {
        return client == null ? null : client.screen;
    }

    public static void setScreen(Minecraft client, Screen screen) {
        if (client != null) {
            client.setScreen(screen);
        }
    }

    public static boolean isHideGui(Minecraft client) {
        return client != null && client.options != null && client.options.hudHidden;
    }

    public static void setHideGui(Minecraft client, boolean hidden) {
        if (client != null && client.options != null) {
            client.options.hudHidden = hidden;
        }
    }

    public static double fovDegrees(Minecraft client) {
        return client == null || client.options == null ? 70.0 : client.options.fov;
    }

    public static BlockPos crosshairBlockPos(Minecraft client) {
        net.minecraft.util.hit.HitResult hit = client == null ? null : client.crosshairTarget;
        return hit != null && hit.type == net.minecraft.util.hit.HitResult.Type.BLOCK ? hit.getBlockPos() : null;
    }

    public static void addChatMessage(Minecraft client, Component message) {
        if (client != null && client.inGameHud != null && message != null) {
            client.inGameHud.getChatHud().addMessage(message);
        }
    }

    public static void execute(Minecraft client, Runnable task) {
        if (client != null && task != null) {
            client.submit(task);
        }
    }

    public static <T> T submitAndJoin(Minecraft client, Supplier<T> action) {
        if (action == null) {
            return null;
        }
        if (client == null || client.isOnThread()) {
            return action.get();
        }
        try {
            return client.submit((java.util.concurrent.Callable<T>) action::get).get();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while running client action", ex);
        } catch (java.util.concurrent.ExecutionException ex) {
            Throwable cause = ex.getCause();
            if (cause instanceof RuntimeException) {
                throw (RuntimeException) cause;
            }
            throw new IllegalStateException("Client action failed", cause);
        }
    }

    public static void registerSelectionCallbacks(
            Predicate<Player> selectionToolHeld,
            Consumer<BlockPos> onLeftClick,
            Consumer<BlockPos> onRightClick
    ) {
        if (selectionToolHeld != null) {
            SELECTION_HANDLERS.add(new SelectionHandler(selectionToolHeld, onLeftClick, onRightClick));
        }
    }

    public static boolean fireAttackBlock(Player player, BlockPos pos) {
        if (player == null || pos == null) {
            return false;
        }
        boolean handled = false;
        for (SelectionHandler handler : SELECTION_HANDLERS) {
            if (handler.selectionToolHeld.test(player)) {
                if (handler.onLeftClick != null) {
                    handler.onLeftClick.accept(pos);
                }
                handled = true;
            }
        }
        return handled;
    }

    public static boolean fireUseBlock(Player player, BlockPos pos) {
        if (player == null || pos == null) {
            return false;
        }
        boolean handled = false;
        for (SelectionHandler handler : SELECTION_HANDLERS) {
            if (handler.selectionToolHeld.test(player)) {
                if (handler.onRightClick != null) {
                    handler.onRightClick.accept(pos);
                }
                handled = true;
            }
        }
        return handled;
    }
}
