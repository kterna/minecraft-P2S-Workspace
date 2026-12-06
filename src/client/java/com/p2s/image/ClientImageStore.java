package com.p2s.image;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.p2s.P2SBackport;
import com.p2s.P2SJson;
import com.p2s.P2SMod;
import com.p2s.agent.core.AgentMessage;
import com.p2s.agent.llm.ImagePayloadResolver;
import net.fabricmc.loader.api.FabricLoader;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Local image asset & gallery store under {@code config/p2s_images_v1/}.
 * Normalizes pasted and generated images (size cap, dimension cap, metadata stripping),
 * deduplicates by content hash, provides ARGB pixels for cross-version GPU texture upload,
 * and supplies on-demand base64 for multimodal LLM requests without persisting base64 in session JSON.
 */
public final class ClientImageStore {
    public static final int MAX_RAW_BYTES = 8 * 1024 * 1024;
    public static final int MAX_DECODE_DIMENSION = 4096;
    public static final int DEFAULT_MAX_EDGE = 1024;
    /**
     * Opaque images above this size are re-encoded as JPEG when that saves at least a quarter: screenshots are
     * resent with every request while they stay in context, and PNG renders of terrain are often 3x larger.
     */
    private static final int JPEG_FALLBACK_BYTES = 160 * 1024;
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public static final class DecodedPixels {
        private final int width;
        private final int height;
        private final int[] argb;

        public DecodedPixels(int width, int height, int[] argb) {
            this.width = width;
            this.height = height;
            this.argb = argb;
        }

        public int width() { return width; }
        public int height() { return height; }
        public int[] argb() { return argb; }
    }

    public static final class Entry {
        private final String id;
        private final String mode; // paste | t2i | i2i | agent
        private final String title;
        private final String prompt;
        private final String aspectRatio;
        private final String stylePreset;
        private final int strength;
        private final String model;
        private final String protocol;
        private final String mimeType;
        private final int width;
        private final int height;
        private final long sizeBytes;
        private final List<String> referenceIds;
        private final String projectId;
        private final long createdAt;
        private final boolean inGallery;

        public Entry(
                String id, String mode, String title, String prompt,
                String aspectRatio, String stylePreset, int strength,
                String model, String protocol, String mimeType,
                int width, int height, long sizeBytes,
                List<String> referenceIds, String projectId, long createdAt, boolean inGallery
        ) {
            this.id = id == null ? "" : id;
            this.mode = (mode == null || P2SBackport.isBlank(mode)) ? "paste" : mode;
            this.title = title == null ? "" : title;
            this.prompt = prompt == null ? "" : prompt;
            this.aspectRatio = aspectRatio == null ? "1:1" : aspectRatio;
            this.stylePreset = stylePreset == null ? "voxel" : stylePreset;
            this.strength = Math.max(0, Math.min(100, strength));
            this.model = model == null ? "" : model;
            this.protocol = protocol == null ? "" : protocol;
            this.mimeType = (mimeType == null || P2SBackport.isBlank(mimeType)) ? "image/png" : mimeType;
            this.width = Math.max(0, width);
            this.height = Math.max(0, height);
            this.sizeBytes = Math.max(0L, sizeBytes);
            this.referenceIds = referenceIds == null ? P2SBackport.listOf() : P2SBackport.listCopyOf(referenceIds);
            this.projectId = projectId == null ? "" : projectId;
            this.createdAt = createdAt;
            this.inGallery = inGallery;
        }

        public String id() { return id; }
        public String mode() { return mode; }
        public String title() { return title; }
        public String prompt() { return prompt; }
        public String aspectRatio() { return aspectRatio; }
        public String stylePreset() { return stylePreset; }
        public int strength() { return strength; }
        public String model() { return model; }
        public String protocol() { return protocol; }
        public String mimeType() { return mimeType; }
        public int width() { return width; }
        public int height() { return height; }
        public long sizeBytes() { return sizeBytes; }
        public List<String> referenceIds() { return referenceIds; }
        public String projectId() { return projectId; }
        public long createdAt() { return createdAt; }
        public boolean inGallery() { return inGallery; }
        public boolean showInGallery() { return inGallery; }

        public Entry withInGallery(boolean next) {
            return new Entry(id, mode, title, prompt, aspectRatio, stylePreset, strength,
                    model, protocol, mimeType, width, height, sizeBytes, referenceIds, projectId, createdAt, next);
        }

        public AgentMessage.ImageRef toImageRef() {
            return AgentMessage.ImageRef.of(id, mimeType, width, height, sizeBytes, mode, title);
        }

        public String sizeLabel() {
            if (sizeBytes >= 1024 * 1024) {
                return String.format(Locale.ROOT, "%.1f MB", sizeBytes / (1024.0 * 1024.0));
            }
            return Math.max(1L, Math.round(sizeBytes / 1024.0)) + " KB";
        }
    }

    private static final Map<String, Entry> entries = new LinkedHashMap<>();
    private static final Map<String, DecodedPixels> pixelCache = new LinkedHashMap<String, DecodedPixels>(32, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, DecodedPixels> eldest) {
            return size() > 28;
        }
    };
    private static boolean initialized = false;
    private static Path customRootDir = null;

    static {
        ImagePayloadResolver.setLoader(ClientImageStore::loadBase64);
    }

    private ClientImageStore() {
    }

    /** Test hook to isolate storage in a temp directory without FabricLoader. */
    public static synchronized void useDirectoryForTests(Path dir) {
        customRootDir = dir;
        entries.clear();
        pixelCache.clear();
        initialized = false;
        ImagePayloadResolver.setLoader(ClientImageStore::loadBase64);
    }

    private static Path rootDir() {
        if (customRootDir != null) {
            return customRootDir;
        }
        return FabricLoader.getInstance().getConfigDir().resolve("p2s_images_v1");
    }

    private static Path blobsDir() {
        return rootDir().resolve("blobs");
    }

    private static Path indexFile() {
        return rootDir().resolve("gallery.json");
    }

    private static synchronized void ensureLoaded() {
        if (initialized) {
            return;
        }
        initialized = true;
        entries.clear();
        Path file = indexFile();
        if (!Files.isRegularFile(file)) {
            return;
        }
        try {
            String raw = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
            JsonElement parsed = P2SJson.parse(raw);
            if (!parsed.isJsonObject()) {
                return;
            }
            JsonObject root = parsed.getAsJsonObject();
            if (!root.has("entries") || !root.get("entries").isJsonArray()) {
                return;
            }
            for (JsonElement el : root.getAsJsonArray("entries")) {
                if (!el.isJsonObject()) continue;
                Entry entry = fromJson(el.getAsJsonObject());
                if (entry != null && !P2SBackport.isBlank(entry.id())) {
                    entries.put(entry.id(), entry);
                }
            }
        } catch (Exception ex) {
            P2SMod.LOGGER.warn("Failed loading image gallery index: {}", ex.getMessage());
        }
    }

    private static synchronized void persistIndex() {
        try {
            Files.createDirectories(rootDir());
            JsonObject root = new JsonObject();
            root.addProperty("version", 1);
            JsonArray arr = new JsonArray();
            for (Entry e : entries.values()) {
                arr.add(toJson(e));
            }
            root.add("entries", arr);
            Files.write(indexFile(), GSON.toJson(root).getBytes(StandardCharsets.UTF_8));
        } catch (Exception ex) {
            P2SMod.LOGGER.warn("Failed saving image gallery index: {}", ex.getMessage());
        }
    }

    /** Ensures the gallery index and ImagePayloadResolver loader are initialized. */
    public static synchronized void ensureInitialized() {
        ImagePayloadResolver.setLoader(ClientImageStore::loadBase64);
        ensureLoaded();
    }

    /** Convenience overload using normalized double strength (0.0-1.0). */
    public static Entry saveImageBytes(
            byte[] rawBytes,
            String mimeHint,
            String mode,
            String prompt,
            String aspectRatio,
            String stylePreset,
            List<String> referenceIds,
            double strength,
            String model,
            int maxEdge,
            boolean showInGallery
    ) throws IOException {
        int pct = (int) Math.round(Math.max(0.0, Math.min(1.0, strength)) * 100.0);
        return saveImageBytes(rawBytes, mode, "", prompt, aspectRatio, stylePreset, pct,
                model, "", referenceIds, "", showInGallery, maxEdge);
    }

    public static byte[] readBytes(String id) {
        return loadBytes(id);
    }

    /**
     * Validates, scales down to {@code maxEdge}, strips metadata, stores on disk, and records in index.
     */
    public static Entry saveImageBytes(
            byte[] rawBytes,
            String mode,
            String title,
            String prompt,
            String aspectRatio,
            String stylePreset,
            int strength,
            String model,
            String protocol,
            List<String> referenceIds,
            String projectId,
            boolean showInGallery,
            int maxEdge
    ) throws IOException {
        if (rawBytes == null || rawBytes.length == 0) {
            throw new IOException("Empty image data");
        }
        if (rawBytes.length > MAX_RAW_BYTES) {
            throw new IOException("Image exceeds 8 MiB limit (" + (rawBytes.length / (1024 * 1024)) + " MiB)");
        }
        BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(rawBytes));
        if (decoded == null) {
            throw new IOException("Unsupported or corrupted image format");
        }
        if (decoded.getWidth() <= 0 || decoded.getHeight() <= 0
                || decoded.getWidth() > MAX_DECODE_DIMENSION || decoded.getHeight() > MAX_DECODE_DIMENSION) {
            throw new IOException("Image dimensions out of bounds: " + decoded.getWidth() + "x" + decoded.getHeight());
        }

        // 2000px: Anthropic rejects larger images once a request carries more than 20 of them.
        int cap = maxEdge > 64 ? Math.min(2000, maxEdge) : DEFAULT_MAX_EDGE;
        BufferedImage normalized = normalizeImage(decoded, cap);
        int w = normalized.getWidth();
        int h = normalized.getHeight();
        boolean hasAlpha = normalized.getColorModel().hasAlpha() && hasNonOpaquePixel(normalized);

        byte[] encoded = encodePng(normalized);
        String mime = "image/png";
        String ext = "png";
        if (!hasAlpha && encoded.length > JPEG_FALLBACK_BYTES) {
            byte[] jpeg = encodeJpeg(normalized, 0.86f);
            if (jpeg.length < encoded.length * 3L / 4) {
                encoded = jpeg;
                mime = "image/jpeg";
                ext = "jpg";
            }
        }

        String id = "img_" + shortSha256(encoded);
        Path blob = blobPath(id, ext);
        Files.createDirectories(blobsDir());
        if (!Files.exists(blob)) {
            Files.write(blob, encoded);
        }

        String finalTitle = !P2SBackport.isBlank(title) ? title.trim() : defaultTitle(mode, prompt, id);
        Entry entry = new Entry(
                id, mode, finalTitle, prompt, aspectRatio, stylePreset, strength,
                model, protocol, mime, w, h, encoded.length, referenceIds,
                projectId, System.currentTimeMillis(), showInGallery
        );

        synchronized (ClientImageStore.class) {
            ensureLoaded();
            // Keep newer metadata if same hash is re-saved with gallery visibility
            Entry prev = entries.get(id);
            boolean galleryFlag = showInGallery || (prev != null && prev.inGallery());
            Entry merged = entry.withInGallery(galleryFlag);
            entries.remove(id);
            entries.put(id, merged);
            int[] argb = normalized.getRGB(0, 0, w, h, null, 0, w);
            pixelCache.put(id, new DecodedPixels(w, h, argb));
            persistIndex();
            return merged;
        }
    }

    public static synchronized Entry get(String id) {
        if (id == null || P2SBackport.isBlank(id)) {
            return null;
        }
        ensureLoaded();
        return entries.get(id);
    }

    /** Returns gallery entries in reverse chronological order (newest first). */
    public static synchronized List<Entry> listGallery(String filterMode) {
        ensureLoaded();
        List<Entry> out = new ArrayList<>();
        for (Entry e : entries.values()) {
            if (!e.inGallery()) {
                continue;
            }
            if (filterMode != null && !filterMode.isEmpty() && !"all".equalsIgnoreCase(filterMode)
                    && !filterMode.equalsIgnoreCase(e.mode())) {
                continue;
            }
            out.add(e);
        }
        Collections.reverse(out);
        return out;
    }

    public static synchronized int galleryCount() {
        ensureLoaded();
        int count = 0;
        for (Entry e : entries.values()) {
            if (e.inGallery()) count++;
        }
        return count;
    }

    /** Removes from gallery view while keeping blob readable for existing chat messages / snapshots. */
    public static synchronized boolean removeFromGallery(String id) {
        ensureLoaded();
        Entry existing = entries.get(id);
        if (existing == null || !existing.inGallery()) {
            return false;
        }
        entries.put(id, existing.withInGallery(false));
        persistIndex();
        return true;
    }

    public static byte[] loadBytes(String id) {
        if (id == null || P2SBackport.isBlank(id)) {
            return null;
        }
        try {
            Path png = blobPath(id, "png");
            if (Files.isRegularFile(png)) {
                return Files.readAllBytes(png);
            }
            Path jpg = blobPath(id, "jpg");
            if (Files.isRegularFile(jpg)) {
                return Files.readAllBytes(jpg);
            }
        } catch (IOException ex) {
            P2SMod.LOGGER.warn("Failed reading image blob {}: {}", id, ex.getMessage());
        }
        return null;
    }

    public static String loadBase64(String id) {
        byte[] bytes = loadBytes(id);
        return bytes == null || bytes.length == 0 ? "" : Base64.getEncoder().encodeToString(bytes);
    }

    public static synchronized DecodedPixels loadPixels(String id) {
        if (id == null || P2SBackport.isBlank(id)) {
            return null;
        }
        DecodedPixels cached = pixelCache.get(id);
        if (cached != null) {
            return cached;
        }
        byte[] bytes = loadBytes(id);
        if (bytes == null || bytes.length == 0) {
            return null;
        }
        try {
            BufferedImage img = ImageIO.read(new ByteArrayInputStream(bytes));
            if (img == null) {
                return null;
            }
            int w = img.getWidth();
            int h = img.getHeight();
            int[] argb = img.getRGB(0, 0, w, h, null, 0, w);
            DecodedPixels px = new DecodedPixels(w, h, argb);
            pixelCache.put(id, px);
            return px;
        } catch (IOException ex) {
            P2SMod.LOGGER.warn("Failed decoding image pixels {}: {}", id, ex.getMessage());
            return null;
        }
    }

    public static String mimeTypeFor(String id) {
        Entry e = get(id);
        if (e != null) {
            return e.mimeType();
        }
        return Files.isRegularFile(blobPath(id, "jpg")) ? "image/jpeg" : "image/png";
    }

    private static Path blobPath(String id, String ext) {
        String safe = id.replaceAll("[^a-zA-Z0-9_-]", "");
        return blobsDir().resolve(safe + "." + ext);
    }

    private static BufferedImage normalizeImage(BufferedImage src, int maxEdge) {
        int sw = src.getWidth();
        int sh = src.getHeight();
        int tw = sw;
        int th = sh;
        int longest = Math.max(sw, sh);
        if (longest > maxEdge) {
            double scale = maxEdge / (double) longest;
            tw = Math.max(1, (int) Math.round(sw * scale));
            th = Math.max(1, (int) Math.round(sh * scale));
        }
        BufferedImage dst = new BufferedImage(tw, th, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = dst.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.drawImage(src, 0, 0, tw, th, null);
        } finally {
            g.dispose();
        }
        return dst;
    }

    private static boolean hasNonOpaquePixel(BufferedImage img) {
        int w = img.getWidth();
        int h = img.getHeight();
        int step = Math.max(1, Math.min(w, h) / 64);
        for (int y = 0; y < h; y += step) {
            for (int x = 0; x < w; x += step) {
                if (((img.getRGB(x, y) >>> 24) & 0xFF) < 250) {
                    return true;
                }
            }
        }
        return false;
    }

    private static byte[] encodePng(BufferedImage img) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "png", out);
        return out.toByteArray();
    }

    private static byte[] encodeJpeg(BufferedImage argbImg, float quality) throws IOException {
        BufferedImage rgb = new BufferedImage(argbImg.getWidth(), argbImg.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = rgb.createGraphics();
        try {
            g.drawImage(argbImg, 0, 0, null);
        } finally {
            g.dispose();
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("jpeg");
        if (!writers.hasNext()) {
            ImageIO.write(rgb, "jpg", out);
            return out.toByteArray();
        }
        ImageWriter writer = writers.next();
        try (ImageOutputStream ios = ImageIO.createImageOutputStream(out)) {
            writer.setOutput(ios);
            ImageWriteParam param = writer.getDefaultWriteParam();
            if (param.canWriteCompressed()) {
                param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                param.setCompressionQuality(quality);
            }
            writer.write(null, new IIOImage(rgb, null, null), param);
        } finally {
            writer.dispose();
        }
        return out.toByteArray();
    }

    private static String shortSha256(byte[] data) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(data);
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 6; i++) {
                sb.append(String.format("%02x", hash[i]));
            }
            return sb.toString();
        } catch (Exception ex) {
            return Long.toHexString(System.nanoTime());
        }
    }

    private static String defaultTitle(String mode, String prompt, String id) {
        if (!P2SBackport.isBlank(prompt)) {
            String clean = prompt.trim().replaceAll("\\s+", " ");
            return clean.length() > 22 ? clean.substring(0, 22) + "…" : clean;
        }
        return "paste".equals(mode) ? ("clipboard-" + id.substring(Math.max(0, id.length() - 4))) : id;
    }

    private static JsonObject toJson(Entry e) {
        JsonObject o = new JsonObject();
        o.addProperty("id", e.id());
        o.addProperty("mode", e.mode());
        o.addProperty("title", e.title());
        o.addProperty("prompt", e.prompt());
        o.addProperty("aspectRatio", e.aspectRatio());
        o.addProperty("stylePreset", e.stylePreset());
        o.addProperty("strength", e.strength());
        o.addProperty("model", e.model());
        o.addProperty("protocol", e.protocol());
        o.addProperty("mimeType", e.mimeType());
        o.addProperty("width", e.width());
        o.addProperty("height", e.height());
        o.addProperty("sizeBytes", e.sizeBytes());
        JsonArray refs = new JsonArray();
        for (String r : e.referenceIds()) refs.add(r);
        o.add("referenceIds", refs);
        o.addProperty("projectId", e.projectId());
        o.addProperty("createdAt", e.createdAt());
        o.addProperty("inGallery", e.inGallery());
        return o;
    }

    private static Entry fromJson(JsonObject o) {
        List<String> refs = new ArrayList<>();
        if (o.has("referenceIds") && o.get("referenceIds").isJsonArray()) {
            for (JsonElement el : o.getAsJsonArray("referenceIds")) {
                if (el.isJsonPrimitive()) refs.add(el.getAsString());
            }
        }
        return new Entry(
                str(o, "id"), str(o, "mode"), str(o, "title"), str(o, "prompt"),
                str(o, "aspectRatio"), str(o, "stylePreset"), intVal(o, "strength", 45),
                str(o, "model"), str(o, "protocol"), str(o, "mimeType"),
                intVal(o, "width", 0), intVal(o, "height", 0), longVal(o, "sizeBytes", 0L),
                refs, str(o, "projectId"), longVal(o, "createdAt", 0L),
                !o.has("inGallery") || o.get("inGallery").getAsBoolean()
        );
    }

    private static String str(JsonObject o, String k) {
        return o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsString() : "";
    }

    private static int intVal(JsonObject o, String k, int fb) {
        try {
            return o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsInt() : fb;
        } catch (RuntimeException ex) {
            return fb;
        }
    }

    private static long longVal(JsonObject o, String k, long fb) {
        try {
            return o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsLong() : fb;
        } catch (RuntimeException ex) {
            return fb;
        }
    }
}
