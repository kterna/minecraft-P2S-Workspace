package com.p2s.agent.core;

import com.google.gson.JsonObject;

import java.util.List;

/**
 * Result of one tool execution.
 *
 * <p>{@link Control#PAUSE} means the tool handed control to the user (an approval or a
 * choice). Remaining calls of the batch are closed with "not executed" results and the run
 * ends with {@link AgentEvent.EndReason#PAUSED}; the user's answer starts the next run.
 *
 * <p>{@link Control#TERMINATE} keeps pi semantics: the run stops after the batch only when
 * every result in the batch asks for it.
 */
public final class AgentToolResult {
    private final JsonObject content;
    private final boolean isError;
    private final Control control;
    private final List<AgentMessage.ImageRef> images;

    public AgentToolResult(JsonObject content, boolean isError, Control control) {
        this(content, isError, control, com.p2s.P2SBackport.listOf());
    }

    public AgentToolResult(JsonObject content, boolean isError, Control control, List<AgentMessage.ImageRef> images) {
        content = content == null ? new JsonObject() : content.deepCopy();
        control = control == null ? Control.NONE : control;
        this.content = content;
        this.isError = isError;
        this.control = control;
        this.images = images == null ? com.p2s.P2SBackport.listOf() : com.p2s.P2SBackport.listCopyOf(images);
    }

    public JsonObject content() {
        return content.deepCopy();
    }

    public List<AgentMessage.ImageRef> images() {
        return images;
    }

    public static AgentToolResult of(JsonObject content) {
        return new AgentToolResult(content, isErrorPayload(content), Control.NONE);
    }

    public static AgentToolResult error(String toolName, String code, String message) {
        JsonObject payload = new JsonObject();
        payload.addProperty("ok", false);
        payload.addProperty("tool", toolName == null ? "" : toolName);
        payload.addProperty("error", message == null ? "" : message);
        if (code != null && !com.p2s.P2SBackport.isBlank(code)) {
            payload.addProperty("error_code", code);
        }
        return new AgentToolResult(payload, true, Control.NONE);
    }

    public AgentToolResult withControl(Control next) {
        return new AgentToolResult(content, isError, next, images);
    }

    public AgentToolResult withImages(List<AgentMessage.ImageRef> nextImages) {
        return new AgentToolResult(content, isError, control, nextImages);
    }

    public static boolean isErrorPayload(JsonObject payload) {
        if (payload == null) {
            return true;
        }
        try {
            return payload.has("ok") && !payload.get("ok").getAsBoolean();
        } catch (RuntimeException ex) {
            return false;
        }
    }

    public enum Control {
        NONE,
        PAUSE,
        TERMINATE
    }

    public boolean isError() {
        return isError;
    }

    public Control control() {
        return control;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof AgentToolResult)) return false;
        AgentToolResult other = (AgentToolResult) o;
        return java.util.Objects.equals(this.content, other.content) && this.isError == other.isError && java.util.Objects.equals(this.control, other.control);
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(content, isError, control);
    }

    @Override
    public String toString() {
        return "AgentToolResult[content=" + this.content + ", isError=" + this.isError + ", control=" + this.control + "]";
    }
}
