package com.p2s.agent.llm;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.p2s.agent.core.AgentMessage;
import com.p2s.agent.core.AgentTool;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;

/** Helpers shared by the protocol transports. */
final class TransportSupport {
    private TransportSupport() {
    }

    /** Name, description and JSON schema of a tool, taken from its OpenAI-style declaration. */
    static final class ToolSpec {
        private final String name;
        private final String description;
        private final JsonObject parameters;

        public ToolSpec(String name, String description, JsonObject parameters) {
            this.name = name;
            this.description = description;
            this.parameters = parameters;
        }

        public String name() {
            return name;
        }

        public String description() {
            return description;
        }

        public JsonObject parameters() {
            return parameters;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof ToolSpec)) return false;
            ToolSpec other = (ToolSpec) o;
            return java.util.Objects.equals(this.name, other.name) && java.util.Objects.equals(this.description, other.description) && java.util.Objects.equals(this.parameters, other.parameters);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(name, description, parameters);
        }

        @Override
        public String toString() {
            return "ToolSpec[name=" + this.name + ", description=" + this.description + ", parameters=" + this.parameters + "]";
        }
    }

    static List<ToolSpec> toolSpecs(List<AgentTool> tools) {
        List<ToolSpec> specs = new ArrayList<>();
        for (AgentTool tool : tools) {
            JsonObject declaration = tool.declaration();
            JsonObject function = Json.object(declaration, "function");
            if (function == null) {
                function = declaration;
            }
            String name = Json.string(function, "name");
            if (com.p2s.P2SBackport.isBlank(name)) {
                name = tool.name();
            }
            JsonObject parameters = Json.object(function, "parameters");
            if (parameters == null) {
                parameters = new JsonObject();
                parameters.addProperty("type", "object");
                parameters.add("properties", new JsonObject());
            }
            specs.add(new ToolSpec(name, Json.string(function, "description"), parameters.deepCopy()));
        }
        return specs;
    }

    /** Arguments to echo back: never an incomplete object. */
    static JsonObject arguments(AgentMessage.ToolCall call) {
        return call.hasValidArguments() ? call.arguments() : new JsonObject();
    }

    static String argumentsText(AgentMessage.ToolCall call) {
        if (!call.hasValidArguments()) {
            return "{}";
        }
        String raw = call.rawArguments();
        return com.p2s.P2SBackport.isBlank(raw) ? call.arguments().toString() : raw;
    }

    /** Provider replay data of {@code message} when it came from the model of {@code cfg}; otherwise null. */
    static JsonObject replay(AgentMessage.Assistant message, LlmRequestConfig cfg) {
        AgentMessage.Replay replay = message.replay();
        if (replay == null || !replay.matches(cfg.api().id(), cfg.provider(), cfg.model())) {
            return null;
        }
        return replay.data();
    }

    static AgentMessage.Replay origin(LlmRequestConfig cfg, JsonObject data) {
        return new AgentMessage.Replay(cfg.api().id(), cfg.provider(), cfg.model(), data);
    }

    /** Ids matching ^[a-zA-Z0-9_-]{1,64}$ (Anthropic, Bedrock, Gemini 3). Deterministic, so calls and results stay paired. */
    static String safeToolId(String id) {
        if (id == null || id.isEmpty()) return "call_" + shortHash("");
        if (id.length() <= 64 && id.matches("[a-zA-Z0-9_-]+")) return id;
        String sanitized = id.replaceAll("[^a-zA-Z0-9_-]", "_");
        return sanitized.substring(0, Math.min(39, sanitized.length())) + "_" + shortHash(id);
    }

    /** Resolves a base or full endpoint without modifying its existing query parameters. */
    static String endpoint(String raw, String route, boolean addVersion) {
        okhttp3.HttpUrl url = okhttp3.HttpUrl.get(raw);
        String path = url.encodedPath().replaceFirst("/+$", "");
        if (!path.endsWith("/" + route)) {
            if (addVersion && !path.endsWith("/v1")) path += "/v1";
            path += "/" + route;
        }
        return url.newBuilder().encodedPath(path).build().toString();
    }

    /** Mistral wants exactly 9 alphanumeric characters. */
    static String mistralToolId(String id) {
        String alnum = id == null ? "" : id.replaceAll("[^a-zA-Z0-9]", "");
        if (alnum.length() == 9) {
            return alnum;
        }
        return shortHash(String.valueOf(id)).replaceAll("[^a-zA-Z0-9]", "").substring(0, 9);
    }

    static String shortHash(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (int i = 0; i < 12; i++) {
                hex.append(String.format("%02x", digest[i]));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    /** Removes JSON-schema keys that a provider's schema dialect rejects, recursively. */
    static JsonElement stripKeys(JsonElement schema, java.util.Set<String> keys) {
        if (schema == null) {
            return null;
        }
        if (schema.isJsonArray()) {
            JsonArray out = new JsonArray();
            schema.getAsJsonArray().forEach(item -> out.add(stripKeys(item, keys)));
            return out;
        }
        if (!schema.isJsonObject()) {
            return schema.deepCopy();
        }
        JsonObject out = new JsonObject();
        for (java.util.Map.Entry<String, com.google.gson.JsonElement> entry : schema.getAsJsonObject().entrySet()) {
            if (keys.contains(entry.getKey())) {
                continue;
            }
            out.add(entry.getKey(), stripKeys(entry.getValue(), keys));
        }
        return out;
    }

    /**
     * Images stay in the context like any other content (Claude Code / Codex style): every
     * image-carrying message is resent with full bytes, so the prompt-cache prefix stays stable.
     * Images leave the context through compaction, which turns them into text placeholders.
     * Only as a backstop against request-size limits, once more than {@link #MAX_IMAGE_MESSAGES}
     * image messages are present, the oldest are degraded in batches of
     * {@link #IMAGE_DROP_BATCH}, so the cached prefix is broken once per batch rather than on
     * every new screenshot.
     */
    static final int MAX_IMAGE_MESSAGES = 20;
    static final int IMAGE_DROP_BATCH = 10;
    /**
     * Byte backstop: image messages are grouped into consecutive buckets of this many stored bytes, and only
     * the newest two buckets are sent. The boundary only moves when a new bucket starts, so a screenshot-heavy
     * session re-uploads at most about twice this much per request and still breaks the cache rarely.
     */
    static final long IMAGE_BYTE_BUCKET = 2L * 1024 * 1024;

    static java.util.Set<Integer> activeImageMessageIndices(List<AgentMessage> messages) {
        java.util.Set<Integer> active = new java.util.HashSet<>();
        if (messages == null) {
            return active;
        }
        List<Integer> withImages = new ArrayList<>();
        for (int i = 0; i < messages.size(); i++) {
            AgentMessage m = messages.get(i);
            if ((m instanceof AgentMessage.User && ((AgentMessage.User) m).hasImages())
                    || (m instanceof AgentMessage.ToolResult && ((AgentMessage.ToolResult) m).hasImages())) {
                withImages.add(i);
            }
        }
        int drop = Math.max(0, withImages.size() - MAX_IMAGE_MESSAGES);
        drop -= drop % IMAGE_DROP_BATCH;
        drop = Math.max(drop, byteBucketDrop(messages, withImages));
        active.addAll(withImages.subList(drop, withImages.size()));
        return active;
    }

    /** Number of oldest image messages outside the newest two {@link #IMAGE_BYTE_BUCKET} buckets. */
    private static int byteBucketDrop(List<AgentMessage> messages, List<Integer> withImages) {
        long[] bucketOf = new long[withImages.size()];
        long cumulative = 0;
        for (int k = 0; k < withImages.size(); k++) {
            bucketOf[k] = cumulative / IMAGE_BYTE_BUCKET;
            AgentMessage m = messages.get(withImages.get(k));
            List<AgentMessage.ImageRef> refs = m instanceof AgentMessage.User
                    ? ((AgentMessage.User) m).images() : ((AgentMessage.ToolResult) m).images();
            for (AgentMessage.ImageRef ref : refs) {
                if (ref != null) {
                    cumulative += Math.max(0, ref.sizeBytes());
                }
            }
        }
        if (withImages.isEmpty()) {
            return 0;
        }
        long keepFrom = bucketOf[withImages.size() - 1] - 1;
        int drop = 0;
        while (drop < withImages.size() - 1 && bucketOf[drop] < keepFrom) {
            drop++;
        }
        return drop;
    }

    static List<AgentMessage.ImageRef> hydrateImages(List<AgentMessage.ImageRef> refs) {
        List<AgentMessage.ImageRef> out = new ArrayList<>();
        if (refs == null || refs.isEmpty()) {
            return out;
        }
        for (AgentMessage.ImageRef ref : refs) {
            if (ref == null) {
                continue;
            }
            String b64 = ImagePayloadResolver.resolveBase64(ref);
            if (!com.p2s.P2SBackport.isBlank(b64)) {
                out.add(ref.hasBase64() ? ref : ref.withBase64(b64));
            }
        }
        return out;
    }

    static String imagePlaceholderText(List<AgentMessage.ImageRef> refs) {
        if (refs == null || refs.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (AgentMessage.ImageRef ref : refs) {
            if (ref == null) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append("[Image #").append(ref.id());
            if (ref.width() > 0 && ref.height() > 0) {
                sb.append(' ').append(ref.width()).append('x').append(ref.height());
            }
            sb.append(']');
        }
        return sb.toString();
    }

    /** Builder for the neutral reply shared by the stream parsers. */
    static final class Reply {
        final StringBuilder text = new StringBuilder();
        final StringBuilder thinking = new StringBuilder();
        final List<AgentMessage.ToolCall> calls = new ArrayList<>();
        AgentMessage.Usage usage = AgentMessage.Usage.NONE;
    }
}
