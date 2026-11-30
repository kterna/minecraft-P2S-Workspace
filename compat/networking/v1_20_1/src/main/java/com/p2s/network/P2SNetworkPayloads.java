package com.p2s.network;

import com.p2s.P2SMod;
import com.p2s.P2SNetworkConstants;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/** Channel registry and buffer adapter for Fabric Networking v1 (MC <= 1.20.4). */
public final class P2SNetworkPayloads {
    private static final Map<Class<?>, Entry<?>> BY_CLASS = new ConcurrentHashMap<>();

    public static final class Entry<T extends P2SPacket> {
        private final Class<T> packetClass;
        private final ResourceLocation channel;
        private final Function<P2SPacketBuf, T> reader;

        public Entry(Class<T> packetClass, ResourceLocation channel, Function<P2SPacketBuf, T> reader) {
            this.packetClass = packetClass;
            this.channel = channel;
            this.reader = reader;
        }

        public Class<T> packetClass() {
            return packetClass;
        }

        public ResourceLocation channel() {
            return channel;
        }

        public Function<P2SPacketBuf, T> reader() {
            return reader;
        }

        public T decode(FriendlyByteBuf buf) {
            return reader.apply(adapt(buf));
        }
    }

    public static final Entry<C2SSetSelectionPayload> C2S_SET_SELECTION = create(
            C2SSetSelectionPayload.class, P2SNetworkConstants.C2S_SET_SELECTION_PATH, C2SSetSelectionPayload::read);
    public static final Entry<C2SSessionActionPayload> C2S_SESSION_ACTION = create(
            C2SSessionActionPayload.class, P2SNetworkConstants.C2S_SESSION_ACTION_PATH, C2SSessionActionPayload::read);
    public static final Entry<C2SToolBridgePayload> C2S_TOOL_BRIDGE = create(
            C2SToolBridgePayload.class, P2SNetworkConstants.C2S_TOOL_BRIDGE_PATH, C2SToolBridgePayload::read);

    public static final Entry<S2CSelectionSyncPayload> S2C_SELECTION_SYNC = create(
            S2CSelectionSyncPayload.class, P2SNetworkConstants.S2C_SELECTION_SYNC_PATH, S2CSelectionSyncPayload::read);
    public static final Entry<S2CChatResponsePayload> S2C_CHAT_RESPONSE = create(
            S2CChatResponsePayload.class, P2SNetworkConstants.S2C_CHAT_RESPONSE_PATH, S2CChatResponsePayload::read);
    public static final Entry<S2CSessionSyncPayload> S2C_SESSION_SYNC = create(
            S2CSessionSyncPayload.class, P2SNetworkConstants.S2C_SESSION_SYNC_PATH, S2CSessionSyncPayload::read);
    public static final Entry<S2CBuildProgressPayload> S2C_BUILD_PROGRESS = create(
            S2CBuildProgressPayload.class, P2SNetworkConstants.S2C_BUILD_PROGRESS_PATH, S2CBuildProgressPayload::read);
    public static final Entry<S2CPatchPreviewPayload> S2C_PATCH_PREVIEW = create(
            S2CPatchPreviewPayload.class, P2SNetworkConstants.S2C_PATCH_PREVIEW_PATH, S2CPatchPreviewPayload::read);
    public static final Entry<S2CToolBridgePayload> S2C_TOOL_BRIDGE = create(
            S2CToolBridgePayload.class, P2SNetworkConstants.S2C_TOOL_BRIDGE_PATH, S2CToolBridgePayload::read);

    private P2SNetworkPayloads() {
    }

    private static <T extends P2SPacket> Entry<T> create(
            Class<T> packetClass,
            String path,
            Function<P2SPacketBuf, T> reader
    ) {
        ResourceLocation id = new ResourceLocation(P2SMod.MOD_ID, path);
        Entry<T> entry = new Entry<>(packetClass, id, reader);
        BY_CLASS.put(packetClass, entry);
        return entry;
    }

    public static void register() {
        // Legacy play networking binds receivers directly by channel ResourceLocation.
    }

    @SuppressWarnings("unchecked")
    public static <T extends P2SPacket> Entry<T> entryFor(Class<T> packetClass) {
        Entry<T> entry = (Entry<T>) BY_CLASS.get(packetClass);
        if (entry == null) {
            throw new IllegalArgumentException("Unregistered packet type: " + packetClass.getName());
        }
        return entry;
    }

    public static ResourceLocation channelFor(P2SPacket packet) {
        return entryFor(packet.getClass()).channel();
    }

    public static FriendlyByteBuf encode(P2SPacket packet) {
        FriendlyByteBuf buf = PacketByteBufs.create();
        packet.write(adapt(buf));
        return buf;
    }

    private static P2SPacketBuf adapt(FriendlyByteBuf buf) {
        return new P2SPacketBuf() {
            @Override
            public void writeBoolean(boolean value) {
                buf.writeBoolean(value);
            }

            @Override
            public boolean readBoolean() {
                return buf.readBoolean();
            }

            @Override
            public void writeInt(int value) {
                buf.writeInt(value);
            }

            @Override
            public int readInt() {
                return buf.readInt();
            }

            @Override
            public void writeVarInt(int value) {
                buf.writeVarInt(value);
            }

            @Override
            public int readVarInt() {
                return buf.readVarInt();
            }

            @Override
            public void writeUtf(String value, int maxLength) {
                buf.writeUtf(value, maxLength);
            }

            @Override
            public String readUtf(int maxLength) {
                return buf.readUtf(maxLength);
            }

            @Override
            public void writeBlockPos(BlockPos pos) {
                buf.writeBlockPos(pos);
            }

            @Override
            public BlockPos readBlockPos() {
                return buf.readBlockPos();
            }
        };
    }
}
