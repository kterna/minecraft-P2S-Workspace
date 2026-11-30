package com.p2s.network;

public final class S2CPatchPreviewPayload implements P2SPacket {
    private final boolean hasPreview;
    private final String summary;
    private final String detail;
    private final int changedBlocks;
    private final String riskLevel;

    public S2CPatchPreviewPayload(boolean hasPreview, String summary, String detail, int changedBlocks, String riskLevel) {
        this.hasPreview = hasPreview;
        this.summary = summary;
        this.detail = detail;
        this.changedBlocks = changedBlocks;
        this.riskLevel = riskLevel;
    }

    @Override
    public void write(P2SPacketBuf buf) {
        buf.writeBoolean(hasPreview);
        buf.writeUtf(PacketTextSafety.clampUtf(summary, 2048), 2048);
        buf.writeUtf(PacketTextSafety.clampUtf(detail, 32767), 32767);
        buf.writeVarInt(changedBlocks);
        buf.writeUtf(PacketTextSafety.clampUtf(riskLevel, 32), 32);
    }

    public static S2CPatchPreviewPayload read(P2SPacketBuf buf) {
        return new S2CPatchPreviewPayload(
                buf.readBoolean(),
                buf.readUtf(2048),
                buf.readUtf(32767),
                buf.readVarInt(),
                buf.readUtf(32)
        );
    }

    public boolean hasPreview() {
        return hasPreview;
    }

    public String summary() {
        return summary;
    }

    public String detail() {
        return detail;
    }

    public int changedBlocks() {
        return changedBlocks;
    }

    public String riskLevel() {
        return riskLevel;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof S2CPatchPreviewPayload)) return false;
        S2CPatchPreviewPayload other = (S2CPatchPreviewPayload) o;
        return this.hasPreview == other.hasPreview && java.util.Objects.equals(this.summary, other.summary) && java.util.Objects.equals(this.detail, other.detail) && this.changedBlocks == other.changedBlocks && java.util.Objects.equals(this.riskLevel, other.riskLevel);
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(hasPreview, summary, detail, changedBlocks, riskLevel);
    }

    @Override
    public String toString() {
        return "S2CPatchPreviewPayload[hasPreview=" + this.hasPreview + ", summary=" + this.summary + ", detail=" + this.detail + ", changedBlocks=" + this.changedBlocks + ", riskLevel=" + this.riskLevel + "]";
    }
}
