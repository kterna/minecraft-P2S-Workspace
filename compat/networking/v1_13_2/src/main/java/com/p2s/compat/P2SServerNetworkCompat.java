package com.p2s.compat;

import com.p2s.network.P2SNetworkPayloads;
import com.p2s.network.P2SPacket;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.network.packet.s2c.play.CustomPayloadS2CPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Identifier;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/** Server networking compat layer for MC 1.13.2 (pure Mixin CustomPayload transport). */
public final class P2SServerNetworkCompat {
    private static final List<Consumer<ServerPlayer>> DISCONNECT_LISTENERS = new CopyOnWriteArrayList<>();
    private static final Map<Identifier, HandlerBinding<?>> RECEIVERS = new ConcurrentHashMap<>();

    private static final class HandlerBinding<T extends P2SPacket> {
        final P2SNetworkPayloads.Entry<T> entry;
        final BiConsumer<T, ServerPlayer> handler;

        HandlerBinding(P2SNetworkPayloads.Entry<T> entry, BiConsumer<T, ServerPlayer> handler) {
            this.entry = entry;
            this.handler = handler;
        }

        void dispatch(PacketByteBuf buf, ServerPlayer player) {
            T packet = entry.decode(buf);
            handler.accept(packet, player);
        }
    }

    private P2SServerNetworkCompat() {
    }

    public static void registerDisconnect(Consumer<ServerPlayer> onDisconnect) {
        if (onDisconnect != null) {
            DISCONNECT_LISTENERS.add(onDisconnect);
        }
    }

    public static void fireDisconnect(ServerPlayer player) {
        if (player == null || DISCONNECT_LISTENERS.isEmpty()) {
            return;
        }
        for (Consumer<ServerPlayer> listener : DISCONNECT_LISTENERS) {
            listener.accept(player);
        }
    }

    public static <T extends P2SPacket> void registerReceiver(Class<T> type, BiConsumer<T, ServerPlayer> handler) {
        P2SNetworkPayloads.Entry<T> entry = P2SNetworkPayloads.entryFor(type);
        RECEIVERS.put(entry.channel(), new HandlerBinding<>(entry, handler));
    }

    public static boolean handleCustomPayload(ServerPlayer player, Identifier channel, PacketByteBuf buf) {
        if (player == null || channel == null || buf == null) {
            return false;
        }
        HandlerBinding<?> binding = RECEIVERS.get(channel);
        if (binding == null) {
            return false;
        }
        binding.dispatch(buf, player);
        return true;
    }

    public static void sendToClient(ServerPlayer player, P2SPacket packet) {
        if (player == null || packet == null || player.networkHandler == null) {
            return;
        }
        Identifier channel = P2SNetworkPayloads.channelFor(packet);
        player.networkHandler.sendPacket(new CustomPayloadS2CPacket(channel, P2SNetworkPayloads.encode(packet)), null);
    }
}
