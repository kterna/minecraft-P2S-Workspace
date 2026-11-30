package com.p2s.network;

public final class S2CChatResponsePayload implements P2SPacket {
    private final String assistantText;
    private final boolean hasStructure;
    private final String status;
    private final String messageKey;
    private final String messageArgsJson;

    public S2CChatResponsePayload(String assistantText, boolean hasStructure, String status, String messageKey, String messageArgsJson) {
        this.assistantText = assistantText;
        this.hasStructure = hasStructure;
        this.status = status;
        this.messageKey = messageKey;
        this.messageArgsJson = messageArgsJson;
    }

    public S2CChatResponsePayload(String assistantText, boolean hasStructure, String status) {
        this(assistantText, hasStructure, status, "", "");
    }

    @Override
    public void write(P2SPacketBuf buf) {
        buf.writeUtf(PacketTextSafety.clampUtf(assistantText, 16384), 16384);
        buf.writeBoolean(hasStructure);
        buf.writeUtf(PacketTextSafety.clampUtf(status, 32), 32);
        buf.writeUtf(PacketTextSafety.clampUtf(messageKey, 256), 256);
        buf.writeUtf(PacketTextSafety.clampUtf(messageArgsJson, 4096), 4096);
    }

    public static S2CChatResponsePayload read(P2SPacketBuf buf) {
        return new S2CChatResponsePayload(
                buf.readUtf(16384),
                buf.readBoolean(),
                buf.readUtf(32),
                buf.readUtf(256),
                buf.readUtf(4096)
        );
    }

    public String assistantText() {
        return assistantText;
    }

    public boolean hasStructure() {
        return hasStructure;
    }

    public String status() {
        return status;
    }

    public String messageKey() {
        return messageKey;
    }

    public String messageArgsJson() {
        return messageArgsJson;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof S2CChatResponsePayload)) return false;
        S2CChatResponsePayload other = (S2CChatResponsePayload) o;
        return java.util.Objects.equals(this.assistantText, other.assistantText) && this.hasStructure == other.hasStructure && java.util.Objects.equals(this.status, other.status) && java.util.Objects.equals(this.messageKey, other.messageKey) && java.util.Objects.equals(this.messageArgsJson, other.messageArgsJson);
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(assistantText, hasStructure, status, messageKey, messageArgsJson);
    }

    @Override
    public String toString() {
        return "S2CChatResponsePayload[assistantText=" + this.assistantText + ", hasStructure=" + this.hasStructure + ", status=" + this.status + ", messageKey=" + this.messageKey + ", messageArgsJson=" + this.messageArgsJson + "]";
    }
}
