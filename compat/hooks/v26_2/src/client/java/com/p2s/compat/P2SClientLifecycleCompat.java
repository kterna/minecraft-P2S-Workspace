package com.p2s.compat;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;

import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** Client connection, tick, screen/HUD state, chat message, and block interaction hooks for MC 26.2+. */
public final class P2SClientLifecycleCompat {
    private P2SClientLifecycleCompat() {
    }

    public static void registerJoin(Consumer<Minecraft> listener) {
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> client.execute(() -> listener.accept(client)));
    }

    public static void registerDisconnect(Consumer<Minecraft> listener) {
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(() -> listener.accept(client)));
    }

    public static void registerEndClientTick(Consumer<Minecraft> listener) {
        ClientTickEvents.END_CLIENT_TICK.register(listener::accept);
    }

    public static Screen currentScreen(Minecraft client) {
        return client == null || client.gui == null ? null : client.gui.screen();
    }

    public static void setScreen(Minecraft client, Screen screen) {
        if (client != null && client.gui != null) {
            client.gui.setScreen(screen);
        }
    }

    public static boolean isHideGui(Minecraft client) {
        return client != null && client.gui != null && client.gui.hud != null && client.gui.hud.isHidden();
    }

    public static void setHideGui(Minecraft client, boolean hidden) {
        if (client != null && client.gui != null && client.gui.hud != null && client.gui.hud.isHidden() != hidden) {
            client.gui.hud.toggle();
        }
    }

    public static double fovDegrees(Minecraft client) {
        return client == null || client.options == null ? 70.0 : client.options.fov().get();
    }

    public static BlockPos crosshairBlockPos(Minecraft client) {
        net.minecraft.world.phys.HitResult hit = client == null ? null : client.hitResult;
        if (hit instanceof net.minecraft.world.phys.BlockHitResult
                && hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK) {
            return ((net.minecraft.world.phys.BlockHitResult) hit).getBlockPos();
        }
        return null;
    }

    public static void addChatMessage(Minecraft client, Component message) {
        if (client != null && client.gui != null && client.gui.hud != null && message != null) {
            client.gui.hud.getChat().addClientSystemMessage(message);
        }
    }

    public static void registerSelectionCallbacks(
            Predicate<Player> selectionToolHeld,
            Consumer<BlockPos> onLeftClick,
            Consumer<BlockPos> onRightClick
    ) {
        AttackBlockCallback.EVENT.register((player, world, hand, pos, direction) -> {
            if (!selectionToolHeld.test(player)) {
                return InteractionResult.PASS;
            }
            onLeftClick.accept(pos);
            return InteractionResult.SUCCESS;
        });

        UseBlockCallback.EVENT.register((player, world, hand, hitResult) -> {
            if (!selectionToolHeld.test(player)) {
                return InteractionResult.PASS;
            }
            onRightClick.accept(hitResult.getBlockPos());
            return InteractionResult.SUCCESS;
        });
    }
    public static void execute(Minecraft client, Runnable task) {
        if (client != null && task != null) {
            client.execute(task);
        }
    }

    public static <T> T submitAndJoin(Minecraft client, Supplier<T> action) {
        if (action == null) {
            return null;
        }
        return client == null ? action.get() : client.submit(action).join();
    }
}
