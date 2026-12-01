package com.p2s.network;

public final class C2SToolBridgePayload implements P2SPacket {
    private final String requestId;
    private final String toolName;
    private final String argumentsJson;

    public C2SToolBridgePayload(String requestId, String toolName, String argumentsJson) {
        this.requestId = requestId;
        this.toolName = toolName;
        this.argumentsJson = argumentsJson;
    }

    @Override
    public void write(P2SPacketBuf buf) {
        buf.writeUtf(PacketTextSafety.clampUtf(requestId, 128), 128);
        buf.writeUtf(PacketTextSafety.clampUtf(toolName, 128), 128);
        buf.writeUtf(PacketTextSafety.clampUtf(argumentsJson, 32767), 32767);
    }

    public static C2SToolBridgePayload read(P2SPacketBuf buf) {
        return new C2SToolBridgePayload(
                buf.readUtf(128),
                buf.readUtf(128),
                buf.readUtf(32767)
        );
    }

    public String requestId() {
        return requestId;
    }

    public String toolName() {
        return toolName;
    }

    public String argumentsJson() {
        return argumentsJson;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof C2SToolBridgePayload)) return false;
        C2SToolBridgePayload other = (C2SToolBridgePayload) o;
        return java.util.Objects.equals(this.requestId, other.requestId) && java.util.Objects.equals(this.toolName, other.toolName) && java.util.Objects.equals(this.argumentsJson, other.argumentsJson);
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(requestId, toolName, argumentsJson);
    }

    @Override
    public String toString() {
        return "C2SToolBridgePayload[requestId=" + this.requestId + ", toolName=" + this.toolName + ", argumentsJson=" + this.argumentsJson + "]";
    }
}
