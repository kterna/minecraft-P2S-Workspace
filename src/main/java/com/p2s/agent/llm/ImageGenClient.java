package com.p2s.agent.llm;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.p2s.P2SBackport;
import com.p2s.P2SMod;
import com.p2s.agent.core.AbortSignal;
import okhttp3.Call;
import okhttp3.HttpUrl;
import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Multi-protocol image generation client supporting Text-to-Image (T2I) and Image-to-Image (I2I)
 * across OpenAI Images, Gemini Native, and OpenAI Chat-compatible image endpoints.
 */
public final class ImageGenClient {
    private static final Gson GSON = new Gson();
    private static final MediaType JSON = MediaType.get("application/json; charset=utf-8");
    private static final int MAX_DOWNLOAD_BYTES = 10 * 1024 * 1024;
    private static final Map<Integer, OkHttpClient> CLIENTS = new ConcurrentHashMap<>();
    private static final Pattern DATA_URL_PATTERN = Pattern.compile(
            "data:(image/[a-zA-Z0-9+.-]+);base64,([A-Za-z0-9+/=\\r\\n]+)");
    private static final Pattern MARKDOWN_IMAGE_URL_PATTERN = Pattern.compile(
            "!\\[[^\\]]*\\]\\((https?://[^\\s)]+)\\)");
    private static final Pattern PLAIN_IMAGE_URL_PATTERN = Pattern.compile(
            "(https?://[^\\s\"'<>)]+\\.(?:png|jpg|jpeg|webp)(?:\\?[^\\s\"'<>)]*)?)", Pattern.CASE_INSENSITIVE);

    private ImageGenClient() {
    }

    public static final class Config {
        private final ImageGenProtocol protocol;
        private final String apiUrl;
        private final String apiKey;
        private final String model;
        private final String defaultSize;
        private final int timeoutSeconds;

        public Config(ImageGenProtocol protocol, String apiUrl, String apiKey, String model, String defaultSize, int timeoutSeconds) {
            this.protocol = protocol == null ? ImageGenProtocol.OPENAI_IMAGES : protocol;
            this.apiUrl = apiUrl == null ? "" : apiUrl.trim();
            this.apiKey = apiKey == null ? "" : apiKey.trim();
            this.model = model == null ? "" : model.trim();
            this.defaultSize = defaultSize == null || P2SBackport.isBlank(defaultSize) ? "1024x1024" : defaultSize.trim();
            this.timeoutSeconds = Math.max(10, Math.min(600, timeoutSeconds));
        }

        public ImageGenProtocol protocol() { return protocol; }
        public String apiUrl() { return apiUrl; }
        public String apiKey() { return apiKey; }
        public String model() { return model; }
        public String defaultSize() { return defaultSize; }
        public int timeoutSeconds() { return timeoutSeconds; }
    }

    public static final class ReferenceImage {
        private final byte[] bytes;
        private final String mimeType;
        private final String filename;

        public ReferenceImage(byte[] bytes, String mimeType, String filename) {
            this.bytes = bytes == null ? new byte[0] : bytes.clone();
            this.mimeType = mimeType == null || P2SBackport.isBlank(mimeType) ? "image/png" : mimeType.trim();
            this.filename = filename == null || P2SBackport.isBlank(filename) ? "reference.png" : filename.trim();
        }

        public byte[] bytes() { return bytes.clone(); }
        public String mimeType() { return mimeType; }
        public String filename() { return filename; }
    }

    public static final class GenRequest {
        private final String mode;
        private final String prompt;
        private final String aspectRatio;
        private final String stylePreset;
        private final double strength;
        private final List<ReferenceImage> referenceImages;

        public GenRequest(String mode, String prompt, String aspectRatio, String stylePreset,
                          double strength, List<ReferenceImage> referenceImages) {
            String normalizedMode = mode == null ? "" : mode.trim().toLowerCase(Locale.ROOT);
            this.mode = "i2i".equals(normalizedMode) ? "i2i" : "t2i";
            this.prompt = prompt == null ? "" : prompt.trim();
            this.aspectRatio = normalizeAspectRatio(aspectRatio);
            this.stylePreset = stylePreset == null ? "" : stylePreset.trim();
            this.strength = Math.max(0.05, Math.min(1.0, strength));
            this.referenceImages = referenceImages == null
                    ? Collections.emptyList()
                    : Collections.unmodifiableList(new ArrayList<>(referenceImages));
        }

        public String mode() { return mode; }
        public String prompt() { return prompt; }
        public String aspectRatio() { return aspectRatio; }
        public String stylePreset() { return stylePreset; }
        public double strength() { return strength; }
        public List<ReferenceImage> referenceImages() { return referenceImages; }
        public boolean isI2i() { return "i2i".equals(mode) && !referenceImages.isEmpty(); }
    }

    public static final class Result {
        private final boolean ok;
        private final byte[] imageBytes;
        private final String mimeType;
        private final String revisedPrompt;
        private final String error;
        private final boolean cancelled;

        private Result(boolean ok, byte[] imageBytes, String mimeType, String revisedPrompt, String error, boolean cancelled) {
            this.ok = ok;
            this.imageBytes = imageBytes == null ? new byte[0] : imageBytes;
            this.mimeType = mimeType == null ? "image/png" : mimeType;
            this.revisedPrompt = revisedPrompt == null ? "" : revisedPrompt;
            this.error = error == null ? "" : error;
            this.cancelled = cancelled;
        }

        public static Result success(byte[] bytes, String mimeType, String revisedPrompt) {
            return new Result(true, bytes, mimeType, revisedPrompt, "", false);
        }

        public static Result failure(String error) {
            return new Result(false, null, "", "", error, false);
        }

        public static Result cancelled(String reason) {
            return new Result(false, null, "", "", reason == null ? "Cancelled" : reason, true);
        }

        public boolean ok() { return ok; }
        public byte[] imageBytes() { return imageBytes.clone(); }
        public String mimeType() { return mimeType; }
        public String revisedPrompt() { return revisedPrompt; }
        public String error() { return error; }
        public boolean cancelled() { return cancelled; }
    }

    public static Result generate(Config cfg, GenRequest req, AbortSignal signal) {
        AbortSignal sig = signal == null ? AbortSignal.none() : signal;
        if (sig.isAborted()) {
            return Result.cancelled("Operation aborted");
        }
        if (cfg == null || P2SBackport.isBlank(cfg.model())) {
            return Result.failure("Image generation model is not configured");
        }
        if (req == null || P2SBackport.isBlank(req.prompt())) {
            return Result.failure("Prompt cannot be empty");
        }
        if ("i2i".equals(req.mode()) && req.referenceImages().isEmpty()) {
            return Result.failure("Image-to-image requires at least one reference image");
        }

        String effectivePrompt = buildEffectivePrompt(req);
        try {
            switch (cfg.protocol()) {
                case GEMINI_NATIVE:
                    return generateGemini(cfg, req, effectivePrompt, sig);
                case OPENAI_CHAT_IMAGE:
                    return generateOpenAiChat(cfg, req, effectivePrompt, sig, true);
                case OPENAI_IMAGES:
                default:
                    return generateOpenAiImages(cfg, req, effectivePrompt, sig);
            }
        } catch (IOException ex) {
            if (sig.isAborted()) {
                return Result.cancelled("Operation aborted");
            }
            return Result.failure(ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage());
        } catch (RuntimeException ex) {
            if (sig.isAborted()) {
                return Result.cancelled("Operation aborted");
            }
            return Result.failure(ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage());
        }
    }

    // ------------------------------------------------------------------ OpenAI Images

    private static Result generateOpenAiImages(Config cfg, GenRequest req, String effectivePrompt, AbortSignal signal) throws IOException {
        String base = ModelListClient.apiBaseUrl(cfg.apiUrl());
        if (P2SBackport.isBlank(base)) {
            return Result.failure("Image API URL is not configured");
        }
        String size = resolveOpenAiSize(req.aspectRatio(), cfg.defaultSize());
        String targetUrl;
        Request.Builder rb = new Request.Builder();
        if (!P2SBackport.isBlank(cfg.apiKey())) {
            rb.header("Authorization", "Bearer " + cfg.apiKey());
        }

        if (req.isI2i()) {
            targetUrl = TransportSupport.endpoint(base, "images/edits", HttpUrl.get(base).encodedPath().equals("/"));
            MultipartBody.Builder mp = new MultipartBody.Builder().setType(MultipartBody.FORM)
                    .addFormDataPart("model", cfg.model())
                    .addFormDataPart("prompt", effectivePrompt)
                    .addFormDataPart("n", "1")
                    .addFormDataPart("size", size);
            List<ReferenceImage> refs = req.referenceImages();
            String fieldName = refs.size() > 1 ? "image[]" : "image";
            for (int i = 0; i < refs.size(); i++) {
                ReferenceImage ref = refs.get(i);
                MediaType mt = MediaType.parse(ref.mimeType());
                if (mt == null) mt = MediaType.get("image/png");
                mp.addFormDataPart(fieldName, ref.filename(), RequestBody.create(ref.bytes(), mt));
            }
            rb.url(HttpUrl.get(targetUrl)).post(mp.build());
        } else {
            targetUrl = TransportSupport.endpoint(base, "images/generations", HttpUrl.get(base).encodedPath().equals("/"));
            JsonObject body = new JsonObject();
            body.addProperty("model", cfg.model());
            body.addProperty("prompt", effectivePrompt);
            body.addProperty("n", 1);
            body.addProperty("size", size);
            rb.url(HttpUrl.get(targetUrl))
                    .post(RequestBody.create(GSON.toJson(body).getBytes(StandardCharsets.UTF_8), JSON));
        }

        P2SMod.LOGGER.info("ImageGen request -> protocol=openai_images, mode={}, url={}, model={}, size={}",
                req.mode(), redactUrl(targetUrl), cfg.model(), size);
        ResponsePayload resp = execute(rb.build(), cfg.timeoutSeconds(), signal);
        if (resp.cancelled) return Result.cancelled("Operation aborted");
        if (!resp.ok) return Result.failure(resp.error);

        JsonObject root = Json.parseObject(resp.body);
        if (root == null) {
            return Result.failure("Invalid JSON response from image endpoint");
        }
        JsonArray data = Json.array(root, "data");
        if (data.size() == 0) {
            return Result.failure(extractError(resp.body, "Image endpoint returned empty data array"));
        }
        JsonObject first = data.get(0).isJsonObject() ? data.get(0).getAsJsonObject() : null;
        if (first == null) {
            return Result.failure("Malformed data item from image endpoint");
        }
        String revised = Json.string(first, "revised_prompt");
        String b64 = Json.string(first, "b64_json");
        if (!P2SBackport.isBlank(b64)) {
            byte[] decoded = decodeBase64(b64);
            if (decoded.length == 0) {
                return Result.failure("Failed to decode base64 image payload");
            }
            return Result.success(decoded, detectMime(decoded, "image/png"), revised);
        }
        String url = Json.string(first, "url");
        if (!P2SBackport.isBlank(url)) {
            return downloadImage(url, cfg.timeoutSeconds(), signal, revised);
        }
        return Result.failure("Image endpoint returned neither b64_json nor url");
    }

    // ------------------------------------------------------------------ Gemini Native

    private static Result generateGemini(Config cfg, GenRequest req, String effectivePrompt, AbortSignal signal) throws IOException {
        String targetUrl = resolveGeminiUrl(cfg.apiUrl(), cfg.model());
        JsonObject body = new JsonObject();
        JsonArray parts = new JsonArray();
        for (ReferenceImage ref : req.referenceImages()) {
            JsonObject inline = new JsonObject();
            inline.addProperty("mimeType", ref.mimeType());
            inline.addProperty("data", Base64.getEncoder().encodeToString(ref.bytes()));
            JsonObject part = new JsonObject();
            part.add("inlineData", inline);
            parts.add(part);
        }
        JsonObject textPart = new JsonObject();
        textPart.addProperty("text", effectivePrompt);
        parts.add(textPart);

        JsonObject content = new JsonObject();
        content.addProperty("role", "user");
        content.add("parts", parts);
        JsonArray contents = new JsonArray();
        contents.add(content);
        body.add("contents", contents);

        JsonObject genConfig = new JsonObject();
        JsonArray modalities = new JsonArray();
        modalities.add("IMAGE");
        modalities.add("TEXT");
        genConfig.add("responseModalities", modalities);
        JsonObject imageConfig = new JsonObject();
        imageConfig.addProperty("aspectRatio", req.aspectRatio());
        genConfig.add("imageConfig", imageConfig);
        body.add("generationConfig", genConfig);

        Request.Builder rb = new Request.Builder()
                .url(HttpUrl.get(targetUrl))
                .post(RequestBody.create(GSON.toJson(body).getBytes(StandardCharsets.UTF_8), JSON));
        if (!P2SBackport.isBlank(cfg.apiKey())) {
            rb.header("x-goog-api-key", cfg.apiKey());
        }

        P2SMod.LOGGER.info("ImageGen request -> protocol=gemini_native, mode={}, url={}, model={}, ratio={}",
                req.mode(), redactUrl(targetUrl), cfg.model(), req.aspectRatio());
        ResponsePayload resp = execute(rb.build(), cfg.timeoutSeconds(), signal);
        if (resp.cancelled) return Result.cancelled("Operation aborted");
        if (!resp.ok) return Result.failure(resp.error);

        JsonObject root = Json.parseObject(resp.body);
        if (root == null) {
            return Result.failure("Invalid JSON response from Gemini image endpoint");
        }
        StringBuilder notes = new StringBuilder();
        for (JsonElement candEl : Json.array(root, "candidates")) {
            if (!candEl.isJsonObject()) continue;
            JsonObject cand = candEl.getAsJsonObject();
            for (JsonElement partEl : Json.array(Json.object(cand, "content"), "parts")) {
                if (!partEl.isJsonObject()) continue;
                JsonObject part = partEl.getAsJsonObject();
                String text = Json.string(part, "text");
                if (!P2SBackport.isBlank(text)) {
                    if (notes.length() > 0) notes.append(' ');
                    notes.append(text.trim());
                }
                JsonObject inline = Json.object(part, "inlineData");
                if (inline == null) inline = Json.object(part, "inline_data");
                if (inline != null) {
                    String data = Json.string(inline, "data");
                    String mime = Json.string(inline, "mimeType");
                    if (P2SBackport.isBlank(mime)) mime = Json.string(inline, "mime_type");
                    if (!P2SBackport.isBlank(data)) {
                        byte[] decoded = decodeBase64(data);
                        if (decoded.length > 0) {
                            return Result.success(decoded, detectMime(decoded, P2SBackport.isBlank(mime) ? "image/png" : mime), notes.toString());
                        }
                    }
                }
            }
        }
        String blocked = Json.string(Json.object(root, "promptFeedback"), "blockReason");
        if (!P2SBackport.isBlank(blocked)) {
            return Result.failure("Gemini blocked the image prompt: " + blocked);
        }
        return Result.failure(notes.length() > 0
                ? "Gemini returned text without an image: " + truncate(notes.toString(), 180)
                : "Gemini response did not contain any image data");
    }

    // ------------------------------------------------------------------ OpenAI Chat Compatible

    private static Result generateOpenAiChat(Config cfg, GenRequest req, String effectivePrompt, AbortSignal signal, boolean includeModalities) throws IOException {
        String base = ModelListClient.apiBaseUrl(cfg.apiUrl());
        if (P2SBackport.isBlank(base)) {
            return Result.failure("Image API URL is not configured");
        }
        String targetUrl = TransportSupport.endpoint(base, "chat/completions", HttpUrl.get(base).encodedPath().equals("/"));
        JsonObject body = new JsonObject();
        body.addProperty("model", cfg.model());
        body.addProperty("stream", false);
        if (includeModalities) {
            JsonArray modalities = new JsonArray();
            modalities.add("image");
            modalities.add("text");
            body.add("modalities", modalities);
        }

        JsonObject userMsg = new JsonObject();
        userMsg.addProperty("role", "user");
        if (req.referenceImages().isEmpty()) {
            userMsg.addProperty("content", effectivePrompt + "\n[Aspect ratio: " + req.aspectRatio() + "]");
        } else {
            JsonArray parts = new JsonArray();
            JsonObject textPart = new JsonObject();
            textPart.addProperty("type", "text");
            textPart.addProperty("text", effectivePrompt + "\n[Aspect ratio: " + req.aspectRatio() + "]");
            parts.add(textPart);
            for (ReferenceImage ref : req.referenceImages()) {
                JsonObject imgUrl = new JsonObject();
                imgUrl.addProperty("url", "data:" + ref.mimeType() + ";base64," + Base64.getEncoder().encodeToString(ref.bytes()));
                JsonObject imgPart = new JsonObject();
                imgPart.addProperty("type", "image_url");
                imgPart.add("image_url", imgUrl);
                parts.add(imgPart);
            }
            userMsg.add("content", parts);
        }
        JsonArray messages = new JsonArray();
        messages.add(userMsg);
        body.add("messages", messages);

        Request.Builder rb = new Request.Builder()
                .url(HttpUrl.get(targetUrl))
                .post(RequestBody.create(GSON.toJson(body).getBytes(StandardCharsets.UTF_8), JSON));
        if (!P2SBackport.isBlank(cfg.apiKey())) {
            rb.header("Authorization", "Bearer " + cfg.apiKey());
        }

        P2SMod.LOGGER.info("ImageGen request -> protocol=openai_chat_image, mode={}, url={}, model={}, modalities={}",
                req.mode(), redactUrl(targetUrl), cfg.model(), includeModalities);
        ResponsePayload resp = execute(rb.build(), cfg.timeoutSeconds(), signal);
        if (resp.cancelled) return Result.cancelled("Operation aborted");
        if (!resp.ok) {
            if (includeModalities && resp.code == 400 && resp.body != null && resp.body.toLowerCase(Locale.ROOT).contains("modalities")) {
                return generateOpenAiChat(cfg, req, effectivePrompt, signal, false);
            }
            return Result.failure(resp.error);
        }

        JsonObject root = Json.parseObject(resp.body);
        if (root == null) {
            return Result.failure("Invalid JSON response from chat image endpoint");
        }
        JsonArray choices = Json.array(root, "choices");
        if (choices.size() == 0 || !choices.get(0).isJsonObject()) {
            return Result.failure("Chat image endpoint returned no choices");
        }
        JsonObject message = Json.object(choices.get(0).getAsJsonObject(), "message");
        if (message == null) {
            return Result.failure("Chat image endpoint returned empty message");
        }

        // 1) message.images[] (OpenRouter / NewAPI Gemini chat image convention)
        for (JsonElement imgEl : Json.array(message, "images")) {
            Result extracted = extractFromImageElement(imgEl, cfg.timeoutSeconds(), signal);
            if (extracted != null) return extracted;
        }

        // 2) message.content as array of multimodal parts
        JsonElement contentEl = message.get("content");
        if (contentEl != null && contentEl.isJsonArray()) {
            for (JsonElement partEl : contentEl.getAsJsonArray()) {
                Result extracted = extractFromImageElement(partEl, cfg.timeoutSeconds(), signal);
                if (extracted != null) return extracted;
                if (partEl.isJsonObject()) {
                    String text = Json.string(partEl.getAsJsonObject(), "text");
                    Result fromText = extractFromText(text, cfg.timeoutSeconds(), signal);
                    if (fromText != null) return fromText;
                }
            }
        }

        // 3) message.content as string (data URL or markdown/plain image URL)
        if (contentEl != null && contentEl.isJsonPrimitive()) {
            String text = contentEl.getAsString();
            Result fromText = extractFromText(text, cfg.timeoutSeconds(), signal);
            if (fromText != null) return fromText;
            return Result.failure("Chat image model returned text without an image: " + truncate(text, 180));
        }
        return Result.failure("Chat image response did not contain any image data");
    }

    private static Result extractFromImageElement(JsonElement el, int timeoutSeconds, AbortSignal signal) throws IOException {
        if (el == null || !el.isJsonObject()) return null;
        JsonObject obj = el.getAsJsonObject();
        String b64 = Json.string(obj, "b64_json");
        if (!P2SBackport.isBlank(b64)) {
            byte[] decoded = decodeBase64(b64);
            if (decoded.length > 0) return Result.success(decoded, detectMime(decoded, "image/png"), "");
        }
        JsonObject inline = Json.object(obj, "inline_data");
        if (inline == null) inline = Json.object(obj, "inlineData");
        if (inline != null) {
            String data = Json.string(inline, "data");
            String mime = Json.string(inline, "mime_type");
            if (P2SBackport.isBlank(mime)) mime = Json.string(inline, "mimeType");
            if (!P2SBackport.isBlank(data)) {
                byte[] decoded = decodeBase64(data);
                if (decoded.length > 0) return Result.success(decoded, detectMime(decoded, P2SBackport.isBlank(mime) ? "image/png" : mime), "");
            }
        }
        String url = Json.string(obj, "url");
        if (P2SBackport.isBlank(url)) {
            JsonObject imgUrl = Json.object(obj, "image_url");
            if (imgUrl != null) {
                url = Json.string(imgUrl, "url");
            }
        }
        if (!P2SBackport.isBlank(url)) {
            Result fromData = tryDecodeDataUrl(url);
            if (fromData != null) return fromData;
            if (url.startsWith("http://") || url.startsWith("https://")) {
                return downloadImage(url, timeoutSeconds, signal, "");
            }
        }
        return null;
    }

    private static Result extractFromText(String text, int timeoutSeconds, AbortSignal signal) throws IOException {
        if (P2SBackport.isBlank(text)) return null;
        Result dataUrl = tryDecodeDataUrl(text);
        if (dataUrl != null) return dataUrl;
        Matcher md = MARKDOWN_IMAGE_URL_PATTERN.matcher(text);
        if (md.find()) {
            return downloadImage(md.group(1), timeoutSeconds, signal, "");
        }
        Matcher plain = PLAIN_IMAGE_URL_PATTERN.matcher(text);
        if (plain.find()) {
            return downloadImage(plain.group(1), timeoutSeconds, signal, "");
        }
        return null;
    }

    private static Result tryDecodeDataUrl(String text) {
        if (P2SBackport.isBlank(text)) return null;
        Matcher m = DATA_URL_PATTERN.matcher(text);
        if (!m.find()) return null;
        String mime = m.group(1);
        String payload = m.group(2).replaceAll("\\s+", "");
        byte[] bytes = decodeBase64(payload);
        if (bytes.length == 0) return null;
        return Result.success(bytes, detectMime(bytes, mime), "");
    }

    // ------------------------------------------------------------------ HTTP & Helpers

    private static Result downloadImage(String url, int timeoutSeconds, AbortSignal signal, String revisedPrompt) throws IOException {
        if (signal.isAborted()) return Result.cancelled("Operation aborted");
        Request req = new Request.Builder().url(HttpUrl.get(url)).get().build();
        Call call = client(timeoutSeconds).newCall(req);
        try (AbortSignal.Registration ignored = signal.onAbort(call::cancel);
             Response response = call.execute()) {
            if (signal.isAborted()) return Result.cancelled("Operation aborted");
            if (!response.isSuccessful() || response.body() == null) {
                return Result.failure("Failed to download generated image (HTTP " + response.code() + ")");
            }
            byte[] bytes = readLimited(response.body().byteStream(), MAX_DOWNLOAD_BYTES);
            if (bytes == null) {
                return Result.failure("Downloaded image exceeds 10 MiB limit");
            }
            if (bytes.length == 0) {
                return Result.failure("Downloaded image is empty");
            }
            String contentType = response.header("Content-Type", "");
            if (contentType != null && contentType.contains(";")) {
                contentType = contentType.substring(0, contentType.indexOf(';')).trim();
            }
            String mime = detectMime(bytes, P2SBackport.isBlank(contentType) ? "image/png" : contentType);
            return Result.success(bytes, mime, revisedPrompt);
        }
    }

    private static ResponsePayload execute(Request request, int timeoutSeconds, AbortSignal signal) throws IOException {
        Call call = client(timeoutSeconds).newCall(request);
        try (AbortSignal.Registration ignored = signal.onAbort(call::cancel);
             Response response = call.execute()) {
            if (signal.isAborted()) {
                return ResponsePayload.cancelled();
            }
            ResponseBody rb = response.body();
            String body = rb == null ? "" : rb.string();
            if (!response.isSuccessful()) {
                String msg = extractError(body, "HTTP " + response.code());
                return ResponsePayload.error(response.code(), body, "HTTP " + response.code() + ": " + msg);
            }
            return ResponsePayload.ok(response.code(), body);
        } catch (IOException ex) {
            if (signal.isAborted()) {
                return ResponsePayload.cancelled();
            }
            throw ex;
        }
    }

    private static OkHttpClient client(int timeoutSeconds) {
        return CLIENTS.computeIfAbsent(timeoutSeconds, sec -> new OkHttpClient.Builder()
                .connectTimeout(Duration.ofSeconds(Math.min(30, sec)))
                .readTimeout(Duration.ofSeconds(sec))
                .writeTimeout(Duration.ofSeconds(Math.min(60, sec)))
                .callTimeout(Duration.ofSeconds(sec + 10L))
                .build());
    }

    public static String buildEffectivePrompt(GenRequest req) {
        StringBuilder sb = new StringBuilder();
        if (!P2SBackport.isBlank(req.stylePreset())) {
            String preset = stylePromptPrefix(req.stylePreset());
            if (!P2SBackport.isBlank(preset)) {
                sb.append(preset).append('\n');
            }
        }
        sb.append(req.prompt());
        if (req.isI2i()) {
            int pct = (int) Math.round(req.strength() * 100.0);
            sb.append("\n[Image-to-image modification strength: ").append(pct).append("%");
            if (pct <= 35) {
                sb.append(" — preserve original composition, proportions, and layout closely");
            } else if (pct <= 70) {
                sb.append(" — balance original structure with requested changes");
            } else {
                sb.append(" — allow major redesign while keeping the core subject");
            }
            sb.append(']');
        }
        return sb.toString();
    }

    private static String stylePromptPrefix(String preset) {
        String key = preset == null ? "" : preset.trim().toLowerCase(Locale.ROOT);
        switch (key) {
            case "voxel":
            case "voxel_reference":
                return "Minecraft architectural voxel reference concept: clear block-scale massing, readable materials and roof silhouette, clean lighting, no text watermark.";
            case "orthographic":
            case "three_view":
                return "Clean architectural orthographic three-view reference sheet (front elevation, side elevation, three-quarter perspective) on a clean neutral backdrop, crisp proportions, no text labels.";
            case "concept":
                return "Architectural concept illustration with clear silhouette, structure hierarchy, and material contrast for Minecraft building reference.";
            default:
                return "";
        }
    }

    public static String normalizeAspectRatio(String raw) {
        if (raw == null || P2SBackport.isBlank(raw)) return "1:1";
        String s = raw.trim();
        switch (s) {
            case "16:9":
            case "4:3":
            case "3:4":
            case "1:1":
                return s;
            default:
                return "1:1";
        }
    }

    public static String resolveOpenAiSize(String aspectRatio, String configuredDefaultSize) {
        String ratio = normalizeAspectRatio(aspectRatio);
        if ("16:9".equals(ratio) || "4:3".equals(ratio)) {
            return "1536x1024";
        }
        if ("3:4".equals(ratio)) {
            return "1024x1536";
        }
        return configuredDefaultSize != null && configuredDefaultSize.matches("\\d+x\\d+")
                ? configuredDefaultSize
                : "1024x1024";
    }

    public static String stripOpenAiEndpoint(String rawUrl) {
        if (rawUrl == null || P2SBackport.isBlank(rawUrl)) return "";
        String url = rawUrl.trim().replaceFirst("/+$", "");
        String[] suffixes = {
                "/chat/completions",
                "/responses",
                "/images/generations",
                "/images/edits",
                "/messages"
        };
        for (String suffix : suffixes) {
            if (url.endsWith(suffix)) {
                url = url.substring(0, url.length() - suffix.length());
                break;
            }
        }
        return url.replaceFirst("/+$", "");
    }

    public static String resolveGeminiUrl(String rawUrl, String model) {
        String url = P2SBackport.isBlank(rawUrl)
                ? "https://generativelanguage.googleapis.com/v1beta"
                : rawUrl.trim();
        HttpUrl base = HttpUrl.get(url);
        String path = base.encodedPath().replaceFirst("/+$", "")
                .replaceFirst(":(streamGenerateContent|generateContent)$", "")
                .replaceFirst("/chat/completions$", "")
                .replaceFirst("/responses$", "");
        HttpUrl.Builder endpoint = base.newBuilder().encodedPath(path.isEmpty() ? "/" : path);
        if (!path.contains("/models/")) {
            if (!path.endsWith("/models")) {
                endpoint.addPathSegment("models");
            }
            endpoint.addPathSegment(model);
        }
        HttpUrl target = endpoint.build();
        endpoint.encodedPath(target.encodedPath() + ":generateContent").removeAllQueryParameters("alt");
        return endpoint.build().toString();
    }

    private static byte[] decodeBase64(String raw) {
        try {
            return Base64.getDecoder().decode(raw.replaceAll("\\s+", ""));
        } catch (IllegalArgumentException ex) {
            return new byte[0];
        }
    }

    private static byte[] readLimited(InputStream in, int maxBytes) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[16_384];
        int total = 0;
        int read;
        while ((read = in.read(buf)) != -1) {
            total += read;
            if (total > maxBytes) {
                return null;
            }
            out.write(buf, 0, read);
        }
        return out.toByteArray();
    }

    private static String detectMime(byte[] bytes, String fallback) {
        if (bytes != null && bytes.length >= 4) {
            if ((bytes[0] & 0xFF) == 0x89 && bytes[1] == 0x50 && bytes[2] == 0x4E && bytes[3] == 0x47) {
                return "image/png";
            }
            if ((bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xD8) {
                return "image/jpeg";
            }
            if (bytes.length >= 12 && bytes[0] == 'R' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == 'F'
                    && bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P') {
                return "image/webp";
            }
        }
        return P2SBackport.isBlank(fallback) ? "image/png" : fallback;
    }

    private static String extractError(String body, String fallback) {
        JsonObject root = Json.parseObject(body);
        if (root != null) {
            JsonObject err = Json.object(root, "error");
            if (err != null) {
                String msg = Json.string(err, "message");
                if (!P2SBackport.isBlank(msg)) return truncate(msg, 240);
            }
            String msg = Json.string(root, "message");
            if (!P2SBackport.isBlank(msg)) return truncate(msg, 240);
        }
        return P2SBackport.isBlank(body) ? fallback : truncate(body.trim(), 240);
    }

    private static String truncate(String text, int max) {
        if (text == null) return "";
        String clean = text.replace('\r', ' ').replace('\n', ' ').trim();
        return clean.length() > max ? clean.substring(0, max - 3) + "..." : clean;
    }

    private static String redactUrl(String raw) {
        try {
            HttpUrl url = HttpUrl.parse(raw);
            if (url == null) return raw;
            return url.newBuilder().query(null).build().toString();
        } catch (RuntimeException ex) {
            return raw;
        }
    }

    private static final class ResponsePayload {
        final boolean ok;
        final boolean cancelled;
        final int code;
        final String body;
        final String error;

        private ResponsePayload(boolean ok, boolean cancelled, int code, String body, String error) {
            this.ok = ok;
            this.cancelled = cancelled;
            this.code = code;
            this.body = body;
            this.error = error;
        }

        static ResponsePayload ok(int code, String body) {
            return new ResponsePayload(true, false, code, body, "");
        }

        static ResponsePayload error(int code, String body, String error) {
            return new ResponsePayload(false, false, code, body, error);
        }

        static ResponsePayload cancelled() {
            return new ResponsePayload(false, true, 0, "", "Operation aborted");
        }
    }
}
