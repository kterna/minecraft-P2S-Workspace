package com.p2s.network;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

public final class S2CSessionSyncPayload implements P2SPacket {
    private final boolean hasProject;
    private final boolean sessionActive;
    private final String sessionId;
    private final String projectId;
    private final String projectName;
    private final String projectDescription;
    private final int originX;
    private final int originY;
    private final int originZ;
    private final boolean hasSize;
    private final int sizeX;
    private final int sizeY;
    private final int sizeZ;
    private final String selectedWorkspacePath;
    private final int partCount;
    private final int totalBlocks;
    private final String partsSummary;
    private final String structureSummary;
    private final String runtimeState;
    private final String revision;
    private final boolean hasPendingPatch;
    private final String pendingPath;
    private final String pendingSummary;
    private final String pendingRisk;
    private final int pendingChangedBlocks;
    private final String checkpointsJson;
    private final String currentWorkspaceToml;
    private final String workspaceFilesJson;

    public S2CSessionSyncPayload(boolean hasProject, boolean sessionActive, String sessionId, String projectId, String projectName, String projectDescription, int originX, int originY, int originZ, boolean hasSize, int sizeX, int sizeY, int sizeZ, String selectedWorkspacePath, int partCount, int totalBlocks, String partsSummary, String structureSummary, String runtimeState, String revision, boolean hasPendingPatch, String pendingPath, String pendingSummary, String pendingRisk, int pendingChangedBlocks, String checkpointsJson, String currentWorkspaceToml, String workspaceFilesJson) {
        this.hasProject = hasProject;
        this.sessionActive = sessionActive;
        this.sessionId = sessionId;
        this.projectId = projectId;
        this.projectName = projectName;
        this.projectDescription = projectDescription;
        this.originX = originX;
        this.originY = originY;
        this.originZ = originZ;
        this.hasSize = hasSize;
        this.sizeX = sizeX;
        this.sizeY = sizeY;
        this.sizeZ = sizeZ;
        this.selectedWorkspacePath = selectedWorkspacePath;
        this.partCount = partCount;
        this.totalBlocks = totalBlocks;
        this.partsSummary = partsSummary;
        this.structureSummary = structureSummary;
        this.runtimeState = runtimeState;
        this.revision = revision;
        this.hasPendingPatch = hasPendingPatch;
        this.pendingPath = pendingPath;
        this.pendingSummary = pendingSummary;
        this.pendingRisk = pendingRisk;
        this.pendingChangedBlocks = pendingChangedBlocks;
        this.checkpointsJson = checkpointsJson;
        this.currentWorkspaceToml = currentWorkspaceToml;
        this.workspaceFilesJson = workspaceFilesJson;
    }

    @Override
    public void write(P2SPacketBuf buf) {
        buf.writeBoolean(hasProject);
        buf.writeBoolean(sessionActive);
        buf.writeUtf(PacketTextSafety.clampUtf(sessionId, 64), 64);
        buf.writeUtf(PacketTextSafety.clampUtf(projectId, 128), 128);
        buf.writeUtf(PacketTextSafety.clampUtf(projectName, 256), 256);
        buf.writeUtf(fitDisplayText(projectDescription, 1024), 1024);
        buf.writeInt(originX);
        buf.writeInt(originY);
        buf.writeInt(originZ);
        buf.writeBoolean(hasSize);
        buf.writeInt(sizeX);
        buf.writeInt(sizeY);
        buf.writeInt(sizeZ);
        buf.writeUtf(PacketTextSafety.clampUtf(selectedWorkspacePath, 256), 256);
        buf.writeVarInt(partCount);
        buf.writeVarInt(totalBlocks);
        buf.writeUtf(fitDisplayText(partsSummary, 1024), 1024);
        buf.writeUtf(fitDisplayText(structureSummary, 8192), 8192);
        buf.writeUtf(PacketTextSafety.clampUtf(runtimeState, 64), 64);
        buf.writeUtf(PacketTextSafety.clampUtf(revision, 128), 128);
        buf.writeBoolean(hasPendingPatch);
        buf.writeUtf(PacketTextSafety.clampUtf(pendingPath, 256), 256);
        buf.writeUtf(fitDisplayText(pendingSummary, 2048), 2048);
        buf.writeUtf(PacketTextSafety.clampUtf(pendingRisk, 32), 32);
        buf.writeVarInt(pendingChangedBlocks);
        buf.writeUtf(encodeLargeJson(checkpointsJson, 16384, "[]"), 16384);
        buf.writeUtf(encodeLargeJson(currentWorkspaceToml, MAX_WIRE_UTF_CHARS, ""), MAX_WIRE_UTF_CHARS);
        buf.writeUtf(encodeLargeJson(workspaceFilesJson, MAX_WIRE_UTF_CHARS, "[]"), MAX_WIRE_UTF_CHARS);
    }

    public static S2CSessionSyncPayload read(P2SPacketBuf buf) {
        return new S2CSessionSyncPayload(
                buf.readBoolean(),
                buf.readBoolean(),
                buf.readUtf(64),
                buf.readUtf(128),
                buf.readUtf(256),
                buf.readUtf(1024),
                buf.readInt(),
                buf.readInt(),
                buf.readInt(),
                buf.readBoolean(),
                buf.readInt(),
                buf.readInt(),
                buf.readInt(),
                buf.readUtf(256),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readUtf(1024),
                buf.readUtf(8192),
                buf.readUtf(64),
                buf.readUtf(128),
                buf.readBoolean(),
                buf.readUtf(256),
                buf.readUtf(2048),
                buf.readUtf(32),
                buf.readVarInt(),
                decodeLargeJson(buf.readUtf(16384), "[]"),
                decodeLargeJson(buf.readUtf(MAX_WIRE_UTF_CHARS), ""),
                decodeLargeJson(buf.readUtf(MAX_WIRE_UTF_CHARS), "[]")
        );
    }

    static final int MAX_WIRE_UTF_CHARS = 32767;
    private static final String COMPRESSED_PREFIX = "@p2s-gzip@";

    private static String fitDisplayText(String value, int maxLength) {
        if (value == null || value.isEmpty() || maxLength <= 0) {
            return "";
        }
        int effectiveMax = Math.min(maxLength, MAX_WIRE_UTF_CHARS);
        int maxBytes = effectiveMax > Integer.MAX_VALUE / 3 ? Integer.MAX_VALUE : effectiveMax * 3;
        if (value.length() <= effectiveMax && PacketTextSafety.utf8Length(value) <= maxBytes) {
            return value;
        }
        if (effectiveMax <= 3) {
            return PacketTextSafety.clampUtf(value, effectiveMax);
        }
        return PacketTextSafety.clampUtf(value, effectiveMax - 3) + "...";
    }

    private static String encodeLargeJson(String value, int maxLength, String fallback) {
        String safeFallback = fallback == null ? "" : fallback;
        int effectiveMax = Math.max(0, Math.min(maxLength, MAX_WIRE_UTF_CHARS));
        String normalized = value == null ? safeFallback : value;
        if (normalized == null || normalized.isEmpty()) {
            return PacketTextSafety.clampUtf(safeFallback, effectiveMax);
        }
        int maxBytes = effectiveMax > Integer.MAX_VALUE / 3 ? Integer.MAX_VALUE : effectiveMax * 3;
        if (normalized.length() <= effectiveMax && PacketTextSafety.utf8Length(normalized) <= maxBytes) {
            return normalized;
        }
        String compressed = compressToTaggedBase64(normalized);
        if (compressed != null && compressed.length() <= effectiveMax) {
            return compressed;
        }
        return PacketTextSafety.clampUtf(safeFallback, effectiveMax);
    }

    private static String decodeLargeJson(String value, String fallback) {
        if (value == null || value.isEmpty()) {
            return fallback == null ? "" : fallback;
        }
        if (!value.startsWith(COMPRESSED_PREFIX)) {
            return value;
        }
        String decoded = decompressTaggedBase64(value);
        if (decoded == null) {
            return fallback == null ? "" : fallback;
        }
        return decoded;
    }

    private static String compressToTaggedBase64(String value) {
        if (value == null || value.isEmpty()) {
            return null;
        }
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (GZIPOutputStream gzip = new GZIPOutputStream(bytes)) {
                gzip.write(value.getBytes(StandardCharsets.UTF_8));
            }
            return COMPRESSED_PREFIX + Base64.getEncoder().encodeToString(bytes.toByteArray());
        } catch (Exception ignored) {
            return null;
        }
    }

    private static String decompressTaggedBase64(String value) {
        if (value == null || !value.startsWith(COMPRESSED_PREFIX)) {
            return null;
        }
        try {
            byte[] compressed = Base64.getDecoder().decode(value.substring(COMPRESSED_PREFIX.length()));
            try (GZIPInputStream gzip = new GZIPInputStream(new ByteArrayInputStream(compressed))) {
                return new String(com.p2s.P2SBackport.readAllBytes(gzip), StandardCharsets.UTF_8);
            }
        } catch (Exception ignored) {
            return null;
        }
    }

    public boolean hasProject() {
        return hasProject;
    }

    public boolean sessionActive() {
        return sessionActive;
    }

    public String sessionId() {
        return sessionId;
    }

    public String projectId() {
        return projectId;
    }

    public String projectName() {
        return projectName;
    }

    public String projectDescription() {
        return projectDescription;
    }

    public int originX() {
        return originX;
    }

    public int originY() {
        return originY;
    }

    public int originZ() {
        return originZ;
    }

    public boolean hasSize() {
        return hasSize;
    }

    public int sizeX() {
        return sizeX;
    }

    public int sizeY() {
        return sizeY;
    }

    public int sizeZ() {
        return sizeZ;
    }

    public String selectedWorkspacePath() {
        return selectedWorkspacePath;
    }

    public int partCount() {
        return partCount;
    }

    public int totalBlocks() {
        return totalBlocks;
    }

    public String partsSummary() {
        return partsSummary;
    }

    public String structureSummary() {
        return structureSummary;
    }

    public String runtimeState() {
        return runtimeState;
    }

    public String revision() {
        return revision;
    }

    public boolean hasPendingPatch() {
        return hasPendingPatch;
    }

    public String pendingPath() {
        return pendingPath;
    }

    public String pendingSummary() {
        return pendingSummary;
    }

    public String pendingRisk() {
        return pendingRisk;
    }

    public int pendingChangedBlocks() {
        return pendingChangedBlocks;
    }

    public String checkpointsJson() {
        return checkpointsJson;
    }

    public String currentWorkspaceToml() {
        return currentWorkspaceToml;
    }

    public String workspaceFilesJson() {
        return workspaceFilesJson;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof S2CSessionSyncPayload)) return false;
        S2CSessionSyncPayload other = (S2CSessionSyncPayload) o;
        return this.hasProject == other.hasProject && this.sessionActive == other.sessionActive && java.util.Objects.equals(this.sessionId, other.sessionId) && java.util.Objects.equals(this.projectId, other.projectId) && java.util.Objects.equals(this.projectName, other.projectName) && java.util.Objects.equals(this.projectDescription, other.projectDescription) && this.originX == other.originX && this.originY == other.originY && this.originZ == other.originZ && this.hasSize == other.hasSize && this.sizeX == other.sizeX && this.sizeY == other.sizeY && this.sizeZ == other.sizeZ && java.util.Objects.equals(this.selectedWorkspacePath, other.selectedWorkspacePath) && this.partCount == other.partCount && this.totalBlocks == other.totalBlocks && java.util.Objects.equals(this.partsSummary, other.partsSummary) && java.util.Objects.equals(this.structureSummary, other.structureSummary) && java.util.Objects.equals(this.runtimeState, other.runtimeState) && java.util.Objects.equals(this.revision, other.revision) && this.hasPendingPatch == other.hasPendingPatch && java.util.Objects.equals(this.pendingPath, other.pendingPath) && java.util.Objects.equals(this.pendingSummary, other.pendingSummary) && java.util.Objects.equals(this.pendingRisk, other.pendingRisk) && this.pendingChangedBlocks == other.pendingChangedBlocks && java.util.Objects.equals(this.checkpointsJson, other.checkpointsJson) && java.util.Objects.equals(this.currentWorkspaceToml, other.currentWorkspaceToml) && java.util.Objects.equals(this.workspaceFilesJson, other.workspaceFilesJson);
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(hasProject, sessionActive, sessionId, projectId, projectName, projectDescription, originX, originY, originZ, hasSize, sizeX, sizeY, sizeZ, selectedWorkspacePath, partCount, totalBlocks, partsSummary, structureSummary, runtimeState, revision, hasPendingPatch, pendingPath, pendingSummary, pendingRisk, pendingChangedBlocks, checkpointsJson, currentWorkspaceToml, workspaceFilesJson);
    }

    @Override
    public String toString() {
        return "S2CSessionSyncPayload[hasProject=" + this.hasProject + ", sessionActive=" + this.sessionActive + ", sessionId=" + this.sessionId + ", projectId=" + this.projectId + ", projectName=" + this.projectName + ", projectDescription=" + this.projectDescription + ", originX=" + this.originX + ", originY=" + this.originY + ", originZ=" + this.originZ + ", hasSize=" + this.hasSize + ", sizeX=" + this.sizeX + ", sizeY=" + this.sizeY + ", sizeZ=" + this.sizeZ + ", selectedWorkspacePath=" + this.selectedWorkspacePath + ", partCount=" + this.partCount + ", totalBlocks=" + this.totalBlocks + ", partsSummary=" + this.partsSummary + ", structureSummary=" + this.structureSummary + ", runtimeState=" + this.runtimeState + ", revision=" + this.revision + ", hasPendingPatch=" + this.hasPendingPatch + ", pendingPath=" + this.pendingPath + ", pendingSummary=" + this.pendingSummary + ", pendingRisk=" + this.pendingRisk + ", pendingChangedBlocks=" + this.pendingChangedBlocks + ", checkpointsJson=" + this.checkpointsJson + ", currentWorkspaceToml=" + this.currentWorkspaceToml + ", workspaceFilesJson=" + this.workspaceFilesJson + "]";
    }
}
