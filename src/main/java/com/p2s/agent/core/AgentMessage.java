package com.p2s.agent.core;

import com.google.gson.JsonObject;

import java.util.List;

/**
 * Transcript entries owned by the agent (pi: AgentMessage). They are provider-neutral;
 * the transport converts them to a wire format only at the request boundary.
 */
public interface AgentMessage {

    long timestamp();

    public final class ImageRef {
        private final String id;
        private final String mimeType;
        private final int width;
        private final int height;
        private final long sizeBytes;
        private final String source;
        private final String label;
        private final String base64;

        public ImageRef(String id, String mimeType, int width, int height, long sizeBytes, String source, String label, String base64) {
            this.id = id == null ? "" : id;
            this.mimeType = (mimeType == null || com.p2s.P2SBackport.isBlank(mimeType)) ? "image/png" : mimeType;
            this.width = Math.max(0, width);
            this.height = Math.max(0, height);
            this.sizeBytes = Math.max(0L, sizeBytes);
            this.source = source == null ? "paste" : source;
            this.label = label == null ? "" : label;
            this.base64 = base64 == null ? "" : base64;
        }

        public static ImageRef of(String id, String mimeType, int width, int height, long sizeBytes, String source, String label) {
            return new ImageRef(id, mimeType, width, height, sizeBytes, source, label, "");
        }

        public ImageRef withBase64(String nextBase64) {
            return new ImageRef(id, mimeType, width, height, sizeBytes, source, label, nextBase64);
        }

        public ImageRef withoutBase64() {
            return base64.isEmpty() ? this : new ImageRef(id, mimeType, width, height, sizeBytes, source, label, "");
        }

        public boolean hasBase64() {
            return !com.p2s.P2SBackport.isBlank(base64);
        }

        public String dataUrl() {
            return "data:" + mimeType + ";base64," + base64;
        }

        public String id() { return id; }
        public String mimeType() { return mimeType; }
        public int width() { return width; }
        public int height() { return height; }
        public long sizeBytes() { return sizeBytes; }
        public String source() { return source; }
        public String label() { return label; }
        public String base64() { return base64; }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof ImageRef)) return false;
            ImageRef other = (ImageRef) o;
            return this.width == other.width && this.height == other.height && this.sizeBytes == other.sizeBytes
                    && java.util.Objects.equals(this.id, other.id)
                    && java.util.Objects.equals(this.mimeType, other.mimeType)
                    && java.util.Objects.equals(this.source, other.source)
                    && java.util.Objects.equals(this.label, other.label)
                    && java.util.Objects.equals(this.base64, other.base64);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(id, mimeType, width, height, sizeBytes, source, label, base64);
        }

        @Override
        public String toString() {
            return "ImageRef[id=" + id + ", mimeType=" + mimeType + ", " + width + "x" + height + ", source=" + source + "]";
        }
    }

    public final class User implements AgentMessage {
        private final String content;
        private final List<ImageRef> images;
        private final long timestamp;

        public User(String content, long timestamp) {
            this(content, com.p2s.P2SBackport.listOf(), timestamp);
        }

        public User(String content, List<ImageRef> images, long timestamp) {
            this.content = content == null ? "" : content;
            this.images = images == null ? com.p2s.P2SBackport.listOf() : com.p2s.P2SBackport.listCopyOf(images);
            this.timestamp = timestamp;
        }

        public static User of(String content) {
            return new User(content, com.p2s.P2SBackport.listOf(), System.currentTimeMillis());
        }

        public static User of(String content, List<ImageRef> images) {
            return new User(content, images, System.currentTimeMillis());
        }

        public String content() {
            return content;
        }

        public List<ImageRef> images() {
            return images;
        }

        public boolean hasImages() {
            return !images.isEmpty();
        }

        public long timestamp() {
            return timestamp;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof User)) return false;
            User other = (User) o;
            return java.util.Objects.equals(this.content, other.content)
                    && java.util.Objects.equals(this.images, other.images)
                    && this.timestamp == other.timestamp;
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(content, images, timestamp);
        }

        @Override
        public String toString() {
            return "User[content=" + this.content + ", images=" + this.images.size() + ", timestamp=" + this.timestamp + "]";
        }
    }

    /**
     * A model reply. {@code replay} carries provider data that must go back verbatim on the
     * next request to the same model (thinking signatures, encrypted reasoning, Gemini
     * thought signatures); it is null for failed replies and history from older versions.
     * {@code usage} is informational and never persisted.
     */
    public final class Assistant implements AgentMessage {
        private final String text;
        private final String thinking;
        private final List<ToolCall> toolCalls;
        private final StopReason stopReason;
        private final String errorMessage;
        private final long timestamp;
        private final Replay replay;
        private final Usage usage;

        public Assistant(String text, String thinking, List<ToolCall> toolCalls, StopReason stopReason, String errorMessage, long timestamp, Replay replay, Usage usage) {
            text = text == null ? "" : text;
            thinking = thinking == null ? "" : thinking;
            toolCalls = toolCalls == null ? com.p2s.P2SBackport.listOf() : com.p2s.P2SBackport.listCopyOf(toolCalls);
            stopReason = stopReason == null ? StopReason.STOP : stopReason;
            errorMessage = errorMessage == null ? "" : errorMessage;
            usage = usage == null ? Usage.NONE : usage;
            this.text = text;
            this.thinking = thinking;
            this.toolCalls = toolCalls;
            this.stopReason = stopReason;
            this.errorMessage = errorMessage;
            this.timestamp = timestamp;
            this.replay = replay;
            this.usage = usage;
        }

        public Assistant(String text, String thinking, List<ToolCall> toolCalls, StopReason stopReason,
                         String errorMessage, long timestamp) {
            this(text, thinking, toolCalls, stopReason, errorMessage, timestamp, null, null);
        }

        public static Assistant failure(StopReason reason, String message) {
            return new Assistant("", "", com.p2s.P2SBackport.listOf(), reason, message, System.currentTimeMillis());
        }

        public boolean failed() {
            return stopReason == StopReason.ERROR || stopReason == StopReason.ABORTED;
        }

        public boolean hasToolCalls() {
            return !toolCalls.isEmpty();
        }

        public Assistant withReplay(Replay value) {
            return new Assistant(text, thinking, toolCalls, stopReason, errorMessage, timestamp, value, usage);
        }

        public Assistant withUsage(Usage value) {
            return new Assistant(text, thinking, toolCalls, stopReason, errorMessage, timestamp, replay, value);
        }

        public String text() {
            return text;
        }

        public String thinking() {
            return thinking;
        }

        public List<ToolCall> toolCalls() {
            return toolCalls;
        }

        public StopReason stopReason() {
            return stopReason;
        }

        public String errorMessage() {
            return errorMessage;
        }

        public long timestamp() {
            return timestamp;
        }

        public Replay replay() {
            return replay;
        }

        public Usage usage() {
            return usage;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Assistant)) return false;
            Assistant other = (Assistant) o;
            return java.util.Objects.equals(this.text, other.text) && java.util.Objects.equals(this.thinking, other.thinking) && java.util.Objects.equals(this.toolCalls, other.toolCalls) && java.util.Objects.equals(this.stopReason, other.stopReason) && java.util.Objects.equals(this.errorMessage, other.errorMessage) && this.timestamp == other.timestamp && java.util.Objects.equals(this.replay, other.replay) && java.util.Objects.equals(this.usage, other.usage);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(text, thinking, toolCalls, stopReason, errorMessage, timestamp, replay, usage);
        }

        @Override
        public String toString() {
            return "Assistant[text=" + this.text + ", thinking=" + this.thinking + ", toolCalls=" + this.toolCalls + ", stopReason=" + this.stopReason + ", errorMessage=" + this.errorMessage + ", timestamp=" + this.timestamp + ", replay=" + this.replay + ", usage=" + this.usage + "]";
        }
    }

    /**
     * Opaque provider data of one assistant reply (pi: thinkingSignature / thoughtSignature /
     * encrypted reasoning). Only the transport that wrote it interprets {@code data}, and only
     * when {@code api}, {@code provider} and {@code model} match the current request: signatures
     * are bound to the model that produced them.
     */
    public final class Replay {
        private final String api;
        private final String provider;
        private final String model;
        private final JsonObject data;

        public Replay(String api, String provider, String model, JsonObject data) {
            api = api == null ? "" : api;
            provider = provider == null ? "" : provider;
            model = model == null ? "" : model;
            data = data == null ? new JsonObject() : data.deepCopy();
            this.api = api;
            this.provider = provider;
            this.model = model;
            this.data = data;
        }

        public JsonObject data() {
            return data.deepCopy();
        }

        public boolean matches(String api, String provider, String model) {
            return this.api.equals(api) && this.provider.equals(provider) && this.model.equals(model);
        }

        public String api() {
            return api;
        }

        public String provider() {
            return provider;
        }

        public String model() {
            return model;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Replay)) return false;
            Replay other = (Replay) o;
            return java.util.Objects.equals(this.api, other.api) && java.util.Objects.equals(this.provider, other.provider) && java.util.Objects.equals(this.model, other.model) && java.util.Objects.equals(this.data, other.data);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(api, provider, model, data);
        }

        @Override
        public String toString() {
            return "Replay[api=" + this.api + ", provider=" + this.provider + ", model=" + this.model + ", data=" + this.data + "]";
        }
    }

    /** Token counts reported by the provider; zero when it reported none. */
    public final class Usage {
        private final long input;
        private final long output;
        private final long cacheRead;
        private final long cacheWrite;
        private final long reasoning;

        public Usage(long input, long output, long cacheRead, long cacheWrite, long reasoning) {
            this.input = input;
            this.output = output;
            this.cacheRead = cacheRead;
            this.cacheWrite = cacheWrite;
            this.reasoning = reasoning;
        }

        public static final Usage NONE = new Usage(0, 0, 0, 0, 0);

        public boolean isEmpty() {
            return input == 0 && output == 0 && cacheRead == 0 && cacheWrite == 0 && reasoning == 0;
        }

        public long input() {
            return input;
        }

        public long output() {
            return output;
        }

        public long cacheRead() {
            return cacheRead;
        }

        public long cacheWrite() {
            return cacheWrite;
        }

        public long reasoning() {
            return reasoning;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Usage)) return false;
            Usage other = (Usage) o;
            return this.input == other.input && this.output == other.output && this.cacheRead == other.cacheRead && this.cacheWrite == other.cacheWrite && this.reasoning == other.reasoning;
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(input, output, cacheRead, cacheWrite, reasoning);
        }

        @Override
        public String toString() {
            return "Usage[input=" + this.input + ", output=" + this.output + ", cacheRead=" + this.cacheRead + ", cacheWrite=" + this.cacheWrite + ", reasoning=" + this.reasoning + "]";
        }
    }

    public final class ToolResult implements AgentMessage {
        private final String toolCallId;
        private final String toolName;
        private final JsonObject content;
        private final boolean isError;
        private final long timestamp;
        private final List<ImageRef> images;

        public ToolResult(String toolCallId, String toolName, JsonObject content, boolean isError, long timestamp) {
            this(toolCallId, toolName, content, isError, timestamp, com.p2s.P2SBackport.listOf());
        }

        public ToolResult(String toolCallId, String toolName, JsonObject content, boolean isError, long timestamp, List<ImageRef> images) {
            toolCallId = toolCallId == null ? "" : toolCallId;
            toolName = toolName == null ? "" : toolName;
            content = content == null ? new JsonObject() : content.deepCopy();
            this.toolCallId = toolCallId;
            this.toolName = toolName;
            this.content = content;
            this.isError = isError;
            this.timestamp = timestamp;
            this.images = images == null ? com.p2s.P2SBackport.listOf() : com.p2s.P2SBackport.listCopyOf(images);
        }

        public JsonObject content() {
            return content.deepCopy();
        }

        public List<ImageRef> images() {
            return images;
        }

        public boolean hasImages() {
            return !images.isEmpty();
        }

        public String toolCallId() {
            return toolCallId;
        }

        public String toolName() {
            return toolName;
        }

        public boolean isError() {
            return isError;
        }

        public long timestamp() {
            return timestamp;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof ToolResult)) return false;
            ToolResult other = (ToolResult) o;
            return java.util.Objects.equals(this.toolCallId, other.toolCallId)
                    && java.util.Objects.equals(this.toolName, other.toolName)
                    && java.util.Objects.equals(this.content, other.content)
                    && this.isError == other.isError
                    && this.timestamp == other.timestamp
                    && java.util.Objects.equals(this.images, other.images);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(toolCallId, toolName, content, isError, timestamp, images);
        }

        @Override
        public String toString() {
            return "ToolResult[toolCallId=" + this.toolCallId + ", toolName=" + this.toolName + ", content=" + this.content + ", isError=" + this.isError + ", images=" + this.images.size() + ", timestamp=" + this.timestamp + "]";
        }
    }

    /** Why a provider response ended. ERROR and ABORTED responses never execute tools. */
    enum StopReason {
        STOP,
        TOOL_USE,
        LENGTH,
        ERROR,
        ABORTED
    }

    /**
     * A tool call as requested by the model. {@code arguments} is null when the raw
     * argument text was not a complete JSON object; such calls are reported back to the
     * model as errors and are never executed.
     */
    public final class ToolCall {
        private final String id;
        private final String name;
        private final String rawArguments;
        private final JsonObject arguments;
        private final String argumentError;

        public ToolCall(String id, String name, String rawArguments, JsonObject arguments, String argumentError) {
            id = id == null ? "" : id;
            name = name == null ? "" : name;
            rawArguments = rawArguments == null ? "" : rawArguments;
            arguments = arguments == null ? null : arguments.deepCopy();
            argumentError = argumentError == null ? "" : argumentError;
            this.id = id;
            this.name = name;
            this.rawArguments = rawArguments;
            this.arguments = arguments;
            this.argumentError = argumentError;
        }

        public static ToolCall valid(String id, String name, String rawArguments, JsonObject arguments) {
            return new ToolCall(id, name, rawArguments, arguments, "");
        }

        public static ToolCall invalid(String id, String name, String rawArguments, String error) {
            return new ToolCall(id, name, rawArguments, null, error);
        }

        public JsonObject arguments() {
            return arguments == null ? null : arguments.deepCopy();
        }

        public boolean hasValidArguments() {
            return arguments != null && argumentError.isEmpty();
        }

        public String id() {
            return id;
        }

        public String name() {
            return name;
        }

        public String rawArguments() {
            return rawArguments;
        }

        public String argumentError() {
            return argumentError;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof ToolCall)) return false;
            ToolCall other = (ToolCall) o;
            return java.util.Objects.equals(this.id, other.id) && java.util.Objects.equals(this.name, other.name) && java.util.Objects.equals(this.rawArguments, other.rawArguments) && java.util.Objects.equals(this.arguments, other.arguments) && java.util.Objects.equals(this.argumentError, other.argumentError);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(id, name, rawArguments, arguments, argumentError);
        }

        @Override
        public String toString() {
            return "ToolCall[id=" + this.id + ", name=" + this.name + ", rawArguments=" + this.rawArguments + ", arguments=" + this.arguments + ", argumentError=" + this.argumentError + "]";
        }
    }
}
