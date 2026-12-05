package com.p2s.agent.llm;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.p2s.P2SBackport;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Fetches available model IDs from provider {@code /models} endpoints and supplies
 * protocol-specific example endpoint URLs for LLM and image-generation settings.
 */
public final class ModelListClient {
    private static final OkHttpClient HTTP = new OkHttpClient.Builder()
            .connectTimeout(Duration.ofSeconds(10))
            .readTimeout(Duration.ofSeconds(15))
            .writeTimeout(Duration.ofSeconds(10))
            .build();

    private ModelListClient() {
    }

    public static final class FetchResult {
        private final boolean ok;
        private final String resolvedUrl;
        private final List<String> models;
        private final String error;
        private final Map<String, ModelLimits> limits;

        public FetchResult(boolean ok, String resolvedUrl, List<String> models, String error) {
            this(ok, resolvedUrl, models, error, Collections.<String, ModelLimits>emptyMap());
        }

        private FetchResult(boolean ok, String resolvedUrl, List<String> models, String error,
                            Map<String, ModelLimits> limits) {
            this.ok = ok;
            this.resolvedUrl = resolvedUrl == null ? "" : resolvedUrl;
            this.models = models == null ? Collections.<String>emptyList() : Collections.unmodifiableList(new ArrayList<>(models));
            this.error = error == null ? "" : error;
            this.limits = Collections.unmodifiableMap(new LinkedHashMap<>(limits));
        }

        public ModelLimits limits(String id) {
            return limits.get(id);
        }

        public boolean ok() {
            return ok;
        }

        public String resolvedUrl() {
            return resolvedUrl;
        }

        public List<String> models() {
            return models;
        }

        public String error() {
            return error;
        }
    }

    public static final class ModelLimits {
        private final Integer contextTokens;
        private final Integer outputTokens;

        ModelLimits(Integer contextTokens, Integer outputTokens) {
            this.contextTokens = contextTokens;
            this.outputTokens = outputTokens;
        }

        public Integer contextTokens() { return contextTokens; }
        public Integer outputTokens() { return outputTokens; }
    }

    /** Removes documented inference routes for display and for sharing an API base between protocols. */
    public static String apiBaseUrl(String raw) {
        if (P2SBackport.isBlank(raw)) return "";
        HttpUrl url = HttpUrl.parse(raw.trim());
        if (url == null) return raw.trim();
        String path = stripTrailingSlashes(url.encodedPath());
        String base = path.replaceFirst("/(?:chat/completions|responses|messages|images/(?:generations|edits|variations)|models/[^/]+:(?:streamGenerateContent|generateContent))$", "");
        if (base.equals(path)) return raw.trim();
        return url.newBuilder().encodedPath(base.isEmpty() ? "/" : base).build().toString();
    }

    public static String displayBaseUrl(String raw) {
        String base = apiBaseUrl(raw);
        HttpUrl url = HttpUrl.parse(base);
        return url != null && url.encodedPath().matches(".*/v[0-9]+[a-zA-Z0-9_-]*/?") ? base : raw;
    }

    public static String imageApiKey(String imageKey, String imageUrl, String chatKey, String chatUrl) {
        if (!P2SBackport.isBlank(imageKey)) return imageKey.trim();
        if (P2SBackport.isBlank(imageUrl)) return chatKey;
        HttpUrl image = HttpUrl.parse(imageUrl);
        HttpUrl chat = P2SBackport.isBlank(chatUrl) ? null : HttpUrl.parse(chatUrl);
        if (image != null && chat != null && image.scheme().equals(chat.scheme())
                && image.host().equals(chat.host()) && image.port() == chat.port()) {
            return chatKey;
        }
        return "";
    }

    public static String exampleUrl(LlmApi api) {
        if (api == null) {
            return "https://api.openai.com/v1/chat/completions";
        }
        switch (api) {
            case OPENAI_RESPONSES:
                return "https://api.openai.com/v1/responses";
            case ANTHROPIC_MESSAGES:
                return "https://api.anthropic.com/v1/messages";
            case GOOGLE_GENERATIVE_AI:
                return "https://generativelanguage.googleapis.com/v1beta";
            case MISTRAL:
                return "https://api.mistral.ai/v1/chat/completions";
            case OPENAI_COMPLETIONS:
            default:
                return "https://api.openai.com/v1/chat/completions";
        }
    }

    public static String exampleImageUrl(ImageGenProtocol protocol) {
        if (protocol == null) {
            return "https://api.openai.com/v1/images/generations";
        }
        switch (protocol) {
            case GEMINI_NATIVE:
                return "https://generativelanguage.googleapis.com/v1beta";
            case OPENAI_CHAT_IMAGE:
                return "https://api.openai.com/v1/chat/completions";
            case OPENAI_IMAGES:
            default:
                return "https://api.openai.com/v1/images/generations";
        }
    }

    public static String exampleImageModel(ImageGenProtocol protocol) {
        if (protocol == null) {
            return "gpt-image-1";
        }
        switch (protocol) {
            case GEMINI_NATIVE:
                return "gemini-2.5-flash-image";
            case OPENAI_CHAT_IMAGE:
                return "gpt-4o-image / gemini-2.5-flash-image";
            case OPENAI_IMAGES:
            default:
                return "gpt-image-1 / dall-e-3";
        }
    }

    public static String resolveModelsUrl(String rawApiUrl, LlmApi api) {
        LlmApi effective = api == null ? LlmApi.OPENAI_COMPLETIONS : api;
        String base = P2SBackport.isBlank(rawApiUrl) ? exampleUrl(effective) : rawApiUrl.trim();
        if (effective == LlmApi.GOOGLE_GENERATIVE_AI) {
            return resolveGeminiModelsUrl(base);
        }
        if (effective == LlmApi.ANTHROPIC_MESSAGES) {
            return resolveAnthropicModelsUrl(base);
        }
        return resolveOpenAiModelsUrl(base);
    }

    public static String resolveImageModelsUrl(String rawApiUrl, ImageGenProtocol protocol) {
        ImageGenProtocol effective = protocol == null ? ImageGenProtocol.OPENAI_IMAGES : protocol;
        String base = P2SBackport.isBlank(rawApiUrl) ? exampleImageUrl(effective) : rawApiUrl.trim();
        if (effective == ImageGenProtocol.GEMINI_NATIVE) {
            return resolveGeminiModelsUrl(base);
        }
        return resolveOpenAiModelsUrl(base);
    }

    public static FetchResult fetchModels(String rawApiUrl, String apiKey, LlmApi api) {
        LlmApi effective = api == null ? LlmApi.OPENAI_COMPLETIONS : api;
        String url = resolveModelsUrl(rawApiUrl, effective);
        if (P2SBackport.isBlank(url)) {
            return new FetchResult(false, "", Collections.<String>emptyList(), "Invalid API URL");
        }
        AuthMode mode = effective == LlmApi.ANTHROPIC_MESSAGES ? AuthMode.ANTHROPIC
                : (effective == LlmApi.GOOGLE_GENERATIVE_AI ? AuthMode.GEMINI : AuthMode.BEARER);
        return executeGet(url, apiKey, mode);
    }

    public static FetchResult fetchImageModels(String rawApiUrl, String apiKey, ImageGenProtocol protocol) {
        ImageGenProtocol effective = protocol == null ? ImageGenProtocol.OPENAI_IMAGES : protocol;
        String url = resolveImageModelsUrl(rawApiUrl, effective);
        if (P2SBackport.isBlank(url)) {
            return new FetchResult(false, "", Collections.<String>emptyList(), "Invalid API URL");
        }
        AuthMode mode = effective == ImageGenProtocol.GEMINI_NATIVE ? AuthMode.GEMINI : AuthMode.BEARER;
        return executeGet(url, apiKey, mode);
    }

    private enum AuthMode {
        BEARER, ANTHROPIC, GEMINI
    }

    private static FetchResult executeGet(String url, String apiKey, AuthMode authMode) {
        HttpUrl parsed = HttpUrl.parse(url);
        if (parsed == null) {
            return new FetchResult(false, url, Collections.<String>emptyList(), "Invalid URL: " + url);
        }
        Request.Builder rb = new Request.Builder()
                .url(parsed)
                .get()
                .header("Accept", "application/json");
        String trimmedKey = apiKey == null ? "" : apiKey.trim();
        if (!trimmedKey.isEmpty()) {
            switch (authMode) {
                case ANTHROPIC:
                    rb.header("x-api-key", trimmedKey);
                    rb.header("anthropic-version", AnthropicMessages.DEFAULT_VERSION);
                    break;
                case GEMINI:
                    rb.header("x-goog-api-key", trimmedKey);
                    break;
                case BEARER:
                default:
                    rb.header("Authorization", "Bearer " + trimmedKey);
                    break;
            }
        } else if (authMode == AuthMode.ANTHROPIC) {
            rb.header("anthropic-version", AnthropicMessages.DEFAULT_VERSION);
        }

        try (Response resp = HTTP.newCall(rb.build()).execute()) {
            ResponseBody body = resp.body();
            String text = body == null ? "" : body.string();
            if (!resp.isSuccessful()) {
                String snippet = text.length() > 160 ? text.substring(0, 160) : text;
                String msg = "HTTP " + resp.code() + (P2SBackport.isBlank(snippet) ? "" : ": " + snippet.replace('\n', ' '));
                return new FetchResult(false, url, Collections.<String>emptyList(), msg);
            }
            List<String> models = parseModelsJson(text);
            if (models.isEmpty()) {
                return new FetchResult(false, url, models, "Empty model list");
            }
            return new FetchResult(true, url, models, "", parseLimits(text));
        } catch (Exception ex) {
            String msg = ex.getMessage();
            return new FetchResult(false, url, Collections.<String>emptyList(),
                    P2SBackport.isBlank(msg) ? ex.getClass().getSimpleName() : msg);
        }
    }

    static List<String> parseModelsJson(String jsonText) {
        if (P2SBackport.isBlank(jsonText)) {
            return Collections.emptyList();
        }
        Set<String> ids = new LinkedHashSet<>();
        JsonElement root = JsonParser.parseString(jsonText);
        if (root.isJsonObject()) {
            JsonObject obj = root.getAsJsonObject();
            if (obj.has("data") && obj.get("data").isJsonArray()) {
                collectIds(obj.getAsJsonArray("data"), ids);
            }
            if (obj.has("models") && obj.get("models").isJsonArray()) {
                collectIds(obj.getAsJsonArray("models"), ids);
            }
        } else if (root.isJsonArray()) {
            collectIds(root.getAsJsonArray(), ids);
        }
        List<String> sorted = new ArrayList<>(ids);
        Collections.sort(sorted, String.CASE_INSENSITIVE_ORDER);
        return sorted;
    }

    static Map<String, ModelLimits> parseLimits(String jsonText) {
        JsonElement root = JsonParser.parseString(jsonText);
        Map<String, ModelLimits> limits = new LinkedHashMap<>();
        if (root.isJsonArray()) {
            collectLimits(root.getAsJsonArray(), limits);
        } else if (root.isJsonObject()) {
            JsonObject obj = root.getAsJsonObject();
            for (String key : new String[]{"data", "models"}) {
                JsonElement entries = obj.get(key);
                if (entries != null && entries.isJsonArray()) collectLimits(entries.getAsJsonArray(), limits);
            }
        }
        return limits;
    }

    private static void collectLimits(JsonArray entries, Map<String, ModelLimits> out) {
        for (JsonElement entry : entries) {
            if (!entry.isJsonObject()) continue;
            JsonObject item = entry.getAsJsonObject();
            JsonElement id = item.has("id") ? item.get("id") : item.get("name");
            if (id == null || !id.isJsonPrimitive()) continue;
            String name = id.getAsString().trim().replaceFirst("^models/", "");
            Integer context = tokenLimit(item, "context_length", "context_window", "contextWindow",
                    "max_context_length", "max_input_tokens", "inputTokenLimit", "maxInputTokens");
            Integer output = tokenLimit(item, "max_output_tokens", "outputTokenLimit", "maxOutputTokens",
                    "max_completion_tokens");
            JsonElement provider = item.get("top_provider");
            if (provider != null && provider.isJsonObject()) {
                if (context == null) context = tokenLimit(provider.getAsJsonObject(), "context_length");
                if (output == null) output = tokenLimit(provider.getAsJsonObject(), "max_completion_tokens");
            }
            if (!name.isEmpty() && (context != null || output != null)) {
                ModelLimits previous = out.get(name);
                out.put(name, new ModelLimits(context == null && previous != null ? previous.contextTokens() : context,
                        output == null && previous != null ? previous.outputTokens() : output));
            }
        }
    }

    private static Integer tokenLimit(JsonObject item, String... keys) {
        for (String key : keys) {
            JsonElement value = item.get(key);
            if (value == null || !value.isJsonPrimitive()) continue;
            try {
                int count = Integer.parseInt(value.getAsString());
                if (count > 0) return count;
            } catch (NumberFormatException ignored) {
                // Metadata from some providers is nullable or uses an "unlimited" marker.
            }
        }
        return null;
    }

    private static void collectIds(JsonArray array, Set<String> out) {
        for (JsonElement el : array) {
            if (el == null || el.isJsonNull()) {
                continue;
            }
            if (el.isJsonPrimitive()) {
                addNormalizedId(el.getAsString(), out);
            } else if (el.isJsonObject()) {
                JsonObject item = el.getAsJsonObject();
                if (item.has("id") && item.get("id").isJsonPrimitive()) {
                    addNormalizedId(item.get("id").getAsString(), out);
                } else if (item.has("name") && item.get("name").isJsonPrimitive()) {
                    addNormalizedId(item.get("name").getAsString(), out);
                }
            }
        }
    }

    private static void addNormalizedId(String raw, Set<String> out) {
        if (raw == null) {
            return;
        }
        String id = raw.trim();
        if (id.startsWith("models/")) {
            id = id.substring("models/".length());
        }
        if (!id.isEmpty()) {
            out.add(id);
        }
    }

    private static String resolveOpenAiModelsUrl(String base) {
        String trimmed = stripTrailingSlashes(stripQueryAndFragment(base));
        if (trimmed.isEmpty()) {
            return "";
        }
        String lower = trimmed.toLowerCase(Locale.ROOT);
        if (lower.endsWith("/models")) {
            return trimmed;
        }
        String[] suffixes = {
                "/chat/completions",
                "/images/generations",
                "/images/edits",
                "/images/variations",
                "/responses",
                "/completions",
                "/messages"
        };
        for (String suffix : suffixes) {
            if (lower.endsWith(suffix)) {
                trimmed = stripTrailingSlashes(trimmed.substring(0, trimmed.length() - suffix.length()));
                break;
            }
        }
        HttpUrl parsed = HttpUrl.parse(trimmed);
        if (parsed == null) {
            return trimmed + "/models";
        }
        List<String> segs = nonEmptySegments(parsed);
        HttpUrl.Builder b = parsed.newBuilder().query(null).fragment(null);
        if (segs.isEmpty()) {
            b.addPathSegment("v1");
        }
        b.addPathSegment("models");
        return b.build().toString();
    }

    private static String resolveAnthropicModelsUrl(String base) {
        String trimmed = stripTrailingSlashes(stripQueryAndFragment(base));
        if (trimmed.isEmpty()) {
            return "";
        }
        String lower = trimmed.toLowerCase(Locale.ROOT);
        if (lower.endsWith("/models")) {
            return trimmed;
        }
        if (lower.endsWith("/messages")) {
            trimmed = stripTrailingSlashes(trimmed.substring(0, trimmed.length() - "/messages".length()));
        }
        HttpUrl parsed = HttpUrl.parse(trimmed);
        if (parsed == null) {
            return trimmed + "/models";
        }
        List<String> segs = nonEmptySegments(parsed);
        HttpUrl.Builder b = parsed.newBuilder().query(null).fragment(null);
        if (segs.isEmpty()) {
            b.addPathSegment("v1");
        }
        b.addPathSegment("models");
        return b.build().toString();
    }

    private static String resolveGeminiModelsUrl(String base) {
        String trimmed = stripTrailingSlashes(stripQueryAndFragment(base));
        if (trimmed.isEmpty()) {
            return "";
        }
        int modelsIdx = trimmed.toLowerCase(Locale.ROOT).indexOf("/models/");
        if (modelsIdx >= 0) {
            trimmed = trimmed.substring(0, modelsIdx);
        } else if (trimmed.toLowerCase(Locale.ROOT).endsWith("/models")) {
            return trimmed;
        }
        HttpUrl parsed = HttpUrl.parse(trimmed);
        if (parsed == null) {
            return trimmed + "/models";
        }
        List<String> segs = nonEmptySegments(parsed);
        HttpUrl.Builder b = parsed.newBuilder().query(null).fragment(null);
        if (segs.isEmpty()) {
            b.addPathSegment("v1beta");
        }
        b.addPathSegment("models");
        return b.build().toString();
    }

    private static List<String> nonEmptySegments(HttpUrl url) {
        List<String> out = new ArrayList<>();
        for (String seg : url.pathSegments()) {
            if (seg != null && !seg.isEmpty()) {
                out.add(seg);
            }
        }
        return out;
    }

    private static String stripQueryAndFragment(String url) {
        if (url == null) {
            return "";
        }
        int cut = url.length();
        int q = url.indexOf('?');
        int h = url.indexOf('#');
        if (q >= 0 && q < cut) cut = q;
        if (h >= 0 && h < cut) cut = h;
        return url.substring(0, cut).trim();
    }

    private static String stripTrailingSlashes(String s) {
        int end = s.length();
        while (end > 0 && s.charAt(end - 1) == '/') {
            end--;
        }
        return s.substring(0, end);
    }
}
