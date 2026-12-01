package com.p2s;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.server.level.ServerPlayer;
import com.p2s.network.S2CSelectionSyncPayload;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class SelectionManager {
    private static final Map<UUID, Selection> serverSelections = new ConcurrentHashMap<>();

    private SelectionManager() {
    }

    public static void setPos1(ServerPlayer player, BlockPos pos) {
        if (player == null || pos == null) {
            return;
        }
        UUID id = player.getUUID();
        Selection current = serverSelections.getOrDefault(id, new Selection(null, null));
        serverSelections.put(id, current.withPos1(pos));
        syncToClient(player);
    }

    public static void setPos2(ServerPlayer player, BlockPos pos) {
        if (player == null || pos == null) {
            return;
        }
        UUID id = player.getUUID();
        Selection current = serverSelections.getOrDefault(id, new Selection(null, null));
        serverSelections.put(id, current.withPos2(pos));
        syncToClient(player);
    }

    public static void clear(ServerPlayer player) {
        if (player == null) {
            return;
        }
        serverSelections.remove(player.getUUID());
        syncToClient(player);
    }

    public static void clearServerSelection(UUID playerId) {
        if (playerId != null) {
            serverSelections.remove(playerId);
        }
    }

    public static Selection get(UUID playerId) {
        return serverSelections.get(playerId);
    }

    public static void handleClientSelection(ServerPlayer player, int point, BlockPos pos) {
        if (player == null) {
            return;
        }
        if (!com.p2s.compat.P2SGameCompat.canUseP2S(player)) {
            com.p2s.compat.P2SGameCompat.displayClientMessage(
                    player,
                    com.p2s.compat.P2SGameCompat.literal("Permission denied: Prompt2Structure requires operator permissions."),
                    false
            );
            return;
        }
        if (point == 0) {
            setPos1(player, pos);
        } else if (point == 1) {
            setPos2(player, pos);
        } else if (point < 0) {
            clear(player);
        }
    }

    private static void syncToClient(ServerPlayer player) {
        Selection selection = serverSelections.get(player.getUUID());
        boolean hasPos1 = selection != null && selection.hasPos1();
        boolean hasPos2 = selection != null && selection.hasPos2();
        ServerNetworkHandler.sendToClient(player, new S2CSelectionSyncPayload(
                hasPos1,
                hasPos1 ? selection.pos1() : null,
                hasPos2,
                hasPos2 ? selection.pos2() : null
        ));
    }

    public static final class Selection {
        private final BlockPos pos1;
        private final BlockPos pos2;

        public Selection(BlockPos pos1, BlockPos pos2) {
            this.pos1 = pos1;
            this.pos2 = pos2;
        }

        public Selection withPos1(BlockPos pos) {
            return new Selection(pos, pos2);
        }

        public Selection withPos2(BlockPos pos) {
            return new Selection(pos1, pos);
        }

        public boolean hasPos1() {
            return pos1 != null;
        }

        public boolean hasPos2() {
            return pos2 != null;
        }

        public boolean isComplete() {
            return pos1 != null && pos2 != null;
        }

        public BlockPos min() {
            if (!isComplete()) {
                return null;
            }
            return new BlockPos(
                    Math.min(pos1.getX(), pos2.getX()),
                    Math.min(pos1.getY(), pos2.getY()),
                    Math.min(pos1.getZ(), pos2.getZ())
            );
        }

        public BlockPos max() {
            if (!isComplete()) {
                return null;
            }
            return new BlockPos(
                    Math.max(pos1.getX(), pos2.getX()),
                    Math.max(pos1.getY(), pos2.getY()),
                    Math.max(pos1.getZ(), pos2.getZ())
            );
        }

        public Vec3i size() {
            if (!isComplete()) {
                return null;
            }
            BlockPos min = min();
            BlockPos max = max();
            return new Vec3i(
                    max.getX() - min.getX() + 1,
                    max.getY() - min.getY() + 1,
                    max.getZ() - min.getZ() + 1
            );
        }

        public BlockPos pos1() {
            return pos1;
        }

        public BlockPos pos2() {
            return pos2;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Selection)) return false;
            Selection other = (Selection) o;
            return java.util.Objects.equals(this.pos1, other.pos1) && java.util.Objects.equals(this.pos2, other.pos2);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(pos1, pos2);
        }

        @Override
        public String toString() {
            return "Selection[pos1=" + this.pos1 + ", pos2=" + this.pos2 + "]";
        }
    }
}
