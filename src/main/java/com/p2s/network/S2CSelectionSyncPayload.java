package com.p2s.network;

import net.minecraft.core.BlockPos;

public final class S2CSelectionSyncPayload implements P2SPacket {
    private final boolean hasPos1;
    private final BlockPos pos1;
    private final boolean hasPos2;
    private final BlockPos pos2;

    public S2CSelectionSyncPayload(boolean hasPos1, BlockPos pos1, boolean hasPos2, BlockPos pos2) {
        this.hasPos1 = hasPos1;
        this.pos1 = pos1;
        this.hasPos2 = hasPos2;
        this.pos2 = pos2;
    }

    @Override
    public void write(P2SPacketBuf buf) {
        buf.writeBoolean(hasPos1);
        if (hasPos1) {
            buf.writeBlockPos(pos1);
        }
        buf.writeBoolean(hasPos2);
        if (hasPos2) {
            buf.writeBlockPos(pos2);
        }
    }

    public static S2CSelectionSyncPayload read(P2SPacketBuf buf) {
        boolean has1 = buf.readBoolean();
        BlockPos p1 = has1 ? buf.readBlockPos() : null;
        boolean has2 = buf.readBoolean();
        BlockPos p2 = has2 ? buf.readBlockPos() : null;
        return new S2CSelectionSyncPayload(has1, p1, has2, p2);
    }

    public boolean hasPos1() {
        return hasPos1;
    }

    public BlockPos pos1() {
        return pos1;
    }

    public boolean hasPos2() {
        return hasPos2;
    }

    public BlockPos pos2() {
        return pos2;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof S2CSelectionSyncPayload)) return false;
        S2CSelectionSyncPayload other = (S2CSelectionSyncPayload) o;
        return this.hasPos1 == other.hasPos1 && java.util.Objects.equals(this.pos1, other.pos1) && this.hasPos2 == other.hasPos2 && java.util.Objects.equals(this.pos2, other.pos2);
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(hasPos1, pos1, hasPos2, pos2);
    }

    @Override
    public String toString() {
        return "S2CSelectionSyncPayload[hasPos1=" + this.hasPos1 + ", pos1=" + this.pos1 + ", hasPos2=" + this.hasPos2 + ", pos2=" + this.pos2 + "]";
    }
}
