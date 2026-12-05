package com.p2s.preview;

import com.p2s.P2SBackport;
import com.p2s.P2SMod;
import com.p2s.agent.core.AbortSignal;
import com.p2s.compat.P2SCapturedFrame;
import com.p2s.compat.P2SClientLifecycleCompat;
import com.p2s.compat.P2SGfx;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Coordinates temporary multi-angle 3D framebuffer captures of the live built structure
 * so the main Agent can visually inspect its own construction and compare against reference images.
 *
 * Driven directly from Minecraft's render thread before Studio/HUD overlays paint, restoring
 * the player's OrbitCamera state immediately after capture completes.
 */
public final class BuildViewCaptureManager {
    private static final int SETTLE_FRAMES = 2;
    private static final long DEFAULT_TIMEOUT_MS = 12_000L;

    public static final class ViewSpec {
        private final String id;
        private final String label;
        private final float yaw;
        private final float pitch;
        private final Vec3 position;
        private final double zoom;
        private final double fov;

        public ViewSpec(String id, String label, float yaw, float pitch) {
            this(id, label, yaw, pitch, null, 1.0, OrbitCamera.PREVIEW_FOV_DEG);
        }

        public ViewSpec(String id, String label, float yaw, float pitch, Vec3 position, double zoom, double fov) {
            this.id = id;
            this.label = label;
            this.yaw = yaw;
            this.pitch = pitch;
            this.position = position;
            this.zoom = zoom;
            this.fov = fov;
        }

        void apply(AABB box, double requestZoom, double aspect) {
            OrbitCamera.applyCapturePose(box, yaw, pitch, position, zoom * requestZoom, fov, aspect);
        }

        public String id() { return id; }
        public String label() { return label; }
        public float yaw() { return yaw; }
        public float pitch() { return pitch; }
    }

    public static final class CaptureRequest {
        private final List<ViewSpec> views;
        private final double zoom;
        private final boolean showBounds;
        private final AABB targetBox;
        private final int maxEdge;

        public CaptureRequest(List<ViewSpec> views, double zoom, boolean showBounds, AABB targetBox, int maxEdge) {
            this.views = views == null ? Collections.<ViewSpec>emptyList() : P2SBackport.listCopyOf(views);
            this.zoom = zoom;
            this.showBounds = showBounds;
            this.targetBox = targetBox;
            this.maxEdge = Math.max(384, Math.min(1536, maxEdge <= 0 ? 1024 : maxEdge));
        }

        public List<ViewSpec> views() { return views; }
        public double zoom() { return zoom; }
        public boolean showBounds() { return showBounds; }
        public AABB targetBox() { return targetBox; }
        public int maxEdge() { return maxEdge; }
    }

    public static final class LabeledFrame {
        private final ViewSpec spec;
        private final P2SCapturedFrame frame;
        private final boolean trimHudMargins;

        public LabeledFrame(ViewSpec spec, P2SCapturedFrame frame, boolean trimHudMargins) {
            this.spec = spec;
            this.frame = frame;
            this.trimHudMargins = trimHudMargins;
        }

        public ViewSpec spec() { return spec; }
        public P2SCapturedFrame frame() { return frame; }
        public boolean trimHudMargins() { return trimHudMargins; }
    }

    public static final class CaptureResult {
        private final boolean ok;
        private final String error;
        private final byte[] pngBytes;
        private final int width;
        private final int height;
        private final List<String> capturedViews;
        private final AABB targetBox;

        private CaptureResult(boolean ok, String error, byte[] pngBytes, int width, int height,
                              List<String> capturedViews, AABB targetBox) {
            this.ok = ok;
            this.error = error == null ? "" : error;
            this.pngBytes = pngBytes;
            this.width = width;
            this.height = height;
            this.capturedViews = capturedViews == null ? Collections.<String>emptyList() : capturedViews;
            this.targetBox = targetBox;
        }

        public static CaptureResult success(byte[] pngBytes, int width, int height, List<String> views, AABB box) {
            return new CaptureResult(true, "", pngBytes, width, height, views, box);
        }

        public static CaptureResult failure(String error) {
            return new CaptureResult(false, error, null, 0, 0, Collections.<String>emptyList(), null);
        }

        public boolean ok() { return ok; }
        public String error() { return error; }
        public byte[] pngBytes() { return pngBytes; }
        public int width() { return width; }
        public int height() { return height; }
        public List<String> capturedViews() { return capturedViews; }
        public AABB targetBox() { return targetBox; }
    }

    private static final class ActiveJob {
        final CaptureRequest request;
        final CompletableFuture<CaptureResult> future = new CompletableFuture<>();
        final List<LabeledFrame> captured = new ArrayList<>();
        OrbitCamera.Snapshot savedCamera;
        AABB resolvedBox;
        int viewIndex = -1;
        int settleRemaining = 0;
        boolean awaitingAsyncReadback;
        double activeAspect = 16.0 / 9.0;

        ActiveJob(CaptureRequest request) {
            this.request = request;
        }
    }

    private static final AtomicReference<ActiveJob> ACTIVE_JOB = new AtomicReference<>();

    private BuildViewCaptureManager() {
    }

    public static boolean isCapturing() {
        return ACTIVE_JOB.get() != null;
    }

    /**
     * Returns true while a live 3D capture job is actively framing or reading back pixels,
     * so Studio screens skip drawing opaque/glass UI overlays onto the capture frame.
     */
    public static boolean shouldSuppressScreenOverlay() {
        ActiveJob job = ACTIVE_JOB.get();
        return job != null && !job.future.isDone();
    }

    public static boolean showBoundsDuringCapture() {
        ActiveJob job = ACTIVE_JOB.get();
        return job != null && job.request.showBounds();
    }

    public static double activeCaptureAspect() {
        ActiveJob job = ACTIVE_JOB.get();
        return job != null && job.activeAspect > 0.2 ? job.activeAspect : (16.0 / 9.0);
    }

    /** Resolves user/agent view preset names into canonical OrbitCamera ViewSpecs. */
    public static List<ViewSpec> resolveViewSpecs(List<String> requestedViews, Float customYaw, Float customPitch) {
        List<ViewSpec> out = new ArrayList<>();
        if (customYaw != null || customPitch != null) {
            float y = customYaw != null ? customYaw : 135f;
            float p = customPitch != null ? Math.max(-90f, Math.min(90f, customPitch)) : 32f;
            out.add(new ViewSpec("custom", String.format(Locale.ROOT, "CUSTOM yaw=%.0f pitch=%.0f", y, p), y, p));
            return out;
        }
        if (requestedViews == null || requestedViews.isEmpty()) {
            return defaultQuadViews();
        }
        for (String raw : requestedViews) {
            if (out.size() >= 4) break;
            if (raw == null || P2SBackport.isBlank(raw)) continue;
            String key = raw.trim().toLowerCase(Locale.ROOT);
            switch (key) {
                case "quad":
                case "overview":
                case "all":
                    return defaultQuadViews();
                case "iso":
                case "iso_se":
                case "se":
                    out.add(new ViewSpec("iso_se", "ISO SE (Looking NW)", 135f, 34f));
                    break;
                case "iso_sw":
                case "sw":
                    out.add(new ViewSpec("iso_sw", "ISO SW (Looking NE)", -135f, 34f));
                    break;
                case "iso_nw":
                case "nw":
                    out.add(new ViewSpec("iso_nw", "ISO NW (Looking SE)", -45f, 34f));
                    break;
                case "iso_ne":
                case "ne":
                    out.add(new ViewSpec("iso_ne", "ISO NE (Looking SW)", 45f, 34f));
                    break;
                case "front":
                case "south":
                    out.add(new ViewSpec("front", "FRONT (South->North)", 180f, 12f));
                    break;
                case "back":
                case "north":
                    out.add(new ViewSpec("back", "BACK (North->South)", 0f, 12f));
                    break;
                case "right":
                case "east":
                    out.add(new ViewSpec("east", "SIDE (East->West)", 90f, 12f));
                    break;
                case "left":
                case "west":
                    out.add(new ViewSpec("west", "SIDE (West->East)", -90f, 12f));
                    break;
                case "top":
                case "plan":
                    out.add(new ViewSpec("top", "TOP PLAN", 180f, 84f));
                    break;
                default:
                    break;
            }
        }
        return out.isEmpty() ? defaultQuadViews() : out;
    }

    public static List<ViewSpec> defaultQuadViews() {
        List<ViewSpec> views = new ArrayList<>(4);
        views.add(new ViewSpec("iso_se", "ISO SE (Looking NW)", 135f, 34f));
        views.add(new ViewSpec("iso_nw", "ISO NW (Looking SE)", -45f, 34f));
        views.add(new ViewSpec("front", "FRONT (South->North)", 180f, 12f));
        views.add(new ViewSpec("top", "TOP PLAN", 180f, 84f));
        return views;
    }

    /**
     * Worker-thread entrypoint called by AgentToolsV2. Schedules framebuffer capture on Minecraft's
     * render thread and blocks until PNG composition completes (or aborted/timed out).
     */
    public static CaptureResult captureBlocking(CaptureRequest request, AbortSignal signal) {
        if (request == null || request.views().isEmpty()) {
            return CaptureResult.failure("No valid capture views specified");
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null || mc.player == null) {
            return CaptureResult.failure("Client world is not loaded");
        }
        ActiveJob job = new ActiveJob(request);
        if (!ACTIVE_JOB.compareAndSet(null, job)) {
            return CaptureResult.failure("Another build view capture is already in progress");
        }
        try {
            long deadline = System.currentTimeMillis() + DEFAULT_TIMEOUT_MS;
            while (!job.future.isDone()) {
                if (signal != null && signal.isAborted()) {
                    abortActiveJob(job, "Capture aborted");
                    return CaptureResult.failure("Capture aborted");
                }
                long remaining = deadline - System.currentTimeMillis();
                if (remaining <= 0) {
                    abortActiveJob(job, "Timed out waiting for client render frames");
                    return CaptureResult.failure("Timed out waiting for client render frames (is the game window minimized or paused?)");
                }
                try {
                    return job.future.get(Math.min(120L, remaining), TimeUnit.MILLISECONDS);
                } catch (TimeoutException ignored) {
                }
            }
            return job.future.get();
        } catch (Exception ex) {
            abortActiveJob(job, ex.getMessage());
            return CaptureResult.failure("Capture failed: " + ex.getMessage());
        }
    }

    private static void abortActiveJob(ActiveJob job, String reason) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null) {
            P2SClientLifecycleCompat.execute(mc, () -> {
                if (ACTIVE_JOB.compareAndSet(job, null)) {
                    if (job.savedCamera != null) {
                        OrbitCamera.restoreSnapshot(job.savedCamera);
                    }
                    job.future.complete(CaptureResult.failure(reason));
                }
            });
        } else if (ACTIVE_JOB.compareAndSet(job, null)) {
            job.future.complete(CaptureResult.failure(reason));
        }
    }

    /**
     * Called directly from GameRendererMixin at the TAIL of world rendering (renderLevel),
     * right after the 3D scene finishes and strictly BEFORE any HUD, blur, or Screen UI draws.
     */
    public static void onPostLevelRender() {
        ActiveJob job = ACTIVE_JOB.get();
        if (job == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null) {
            return;
        }
        int gw = Math.max(1, P2SGfx.guiScaledWidth(mc));
        int gh = Math.max(1, P2SGfx.guiScaledHeight(mc));
        stepRenderFrame(gw, gh, false);
    }

    /** Legacy hook retained as no-op fallback if called externally; capture now drives from renderLevel TAIL. */
    public static void onPreScreenRender(int guiWidth, int guiHeight) {
        // Driven from GameRendererMixin renderLevel TAIL so no HUD/UI can ever contaminate the capture.
    }

    /** Legacy hook retained as no-op fallback if called externally; capture now drives from renderLevel TAIL. */
    public static void onHudRender() {
        // Driven from GameRendererMixin renderLevel TAIL so no HUD/UI can ever contaminate the capture.
    }

    private static void stepRenderFrame(int guiWidth, int guiHeight, boolean trimHudMargins) {
        ActiveJob job = ACTIVE_JOB.get();
        if (job == null || job.awaitingAsyncReadback || job.future.isDone()) {
            return;
        }
        double aspect = guiWidth > 0 && guiHeight > 0 ? (double) guiWidth / (double) guiHeight : (16.0 / 9.0);
        job.activeAspect = aspect;

        // First frame: snapshot OrbitCamera and aim at view 0
        if (job.viewIndex < 0) {
            AABB box = OrbitCamera.resolveCaptureBox(job.request.targetBox());
            if (box == null) {
                finishFailedOnRenderThread(job, "No project, selection, or world area available to capture");
                return;
            }
            job.resolvedBox = box;
            job.savedCamera = OrbitCamera.captureSnapshot();
            job.viewIndex = 0;
            ViewSpec first = job.request.views().get(0);
            first.apply(box, job.request.zoom(), aspect);
            job.settleRemaining = SETTLE_FRAMES;
            return;
        }

        // Wait settle frames so CameraMixin & chunk frustum render the new angle cleanly
        if (job.settleRemaining > 0) {
            job.settleRemaining--;
            return;
        }

        // Trigger framebuffer readback for current view
        final ViewSpec spec = job.request.views().get(job.viewIndex);
        job.awaitingAsyncReadback = true;
        P2SGfx.captureFramebuffer(frame -> {
            Minecraft mc = Minecraft.getInstance();
            Runnable handle = () -> onFrameCaptured(job, spec, frame, trimHudMargins, aspect);
            if (mc != null) {
                P2SClientLifecycleCompat.execute(mc, handle);
            } else {
                handle.run();
            }
        });
    }

    private static void onFrameCaptured(
            ActiveJob job,
            ViewSpec spec,
            P2SCapturedFrame frame,
            boolean trimHudMargins,
            double aspect
    ) {
        if (ACTIVE_JOB.get() != job) {
            return;
        }
        job.awaitingAsyncReadback = false;
        if (frame == null || !frame.valid()) {
            finishFailedOnRenderThread(job, "Framebuffer capture returned empty pixels for view " + spec.id());
            return;
        }
        job.captured.add(new LabeledFrame(spec, frame, trimHudMargins));
        job.viewIndex++;
        if (job.viewIndex < job.request.views().size()) {
            ViewSpec next = job.request.views().get(job.viewIndex);
            next.apply(job.resolvedBox, job.request.zoom(), aspect);
            job.settleRemaining = SETTLE_FRAMES;
            return;
        }

        // All views captured: restore camera immediately, then compose PNG
        OrbitCamera.restoreSnapshot(job.savedCamera);
        ACTIVE_JOB.compareAndSet(job, null);
        final List<LabeledFrame> frames = new ArrayList<>(job.captured);
        final int maxEdge = job.request.maxEdge();
        final AABB targetBox = job.resolvedBox;

        // Compose PNG off the render thread so UI stays 100% responsive
        CompletableFuture.runAsync(() -> {
            try {
                ComposedImage composed = composeGridPng(frames, maxEdge);
                List<String> names = new ArrayList<>(frames.size());
                for (LabeledFrame lf : frames) {
                    names.add(lf.spec().id());
                }
                job.future.complete(CaptureResult.success(
                        composed.pngBytes, composed.width, composed.height, names, targetBox));
            } catch (Exception ex) {
                P2SMod.LOGGER.warn("Failed composing build view capture: {}", ex.getMessage());
                job.future.complete(CaptureResult.failure("Failed encoding capture image: " + ex.getMessage()));
            }
        });
    }

    private static void finishFailedOnRenderThread(ActiveJob job, String error) {
        if (ACTIVE_JOB.compareAndSet(job, null)) {
            if (job.savedCamera != null) {
                OrbitCamera.restoreSnapshot(job.savedCamera);
            }
            job.future.complete(CaptureResult.failure(error));
        }
    }

    public static final class ComposedImage {
        public final byte[] pngBytes;
        public final int width;
        public final int height;

        public ComposedImage(byte[] pngBytes, int width, int height) {
            this.pngBytes = pngBytes;
            this.width = width;
            this.height = height;
        }
    }

    /** Mean brightness below which a capture is reported as too dark to inspect (night or unlit). */
    public static final double DARK_LUMA = 45.0;

    /** Mean Rec.601 luma (0-255) of an encoded image, sampled on a grid; -1 when it cannot be decoded. */
    public static double meanLuma(byte[] imageBytes) {
        if (imageBytes == null || imageBytes.length == 0) {
            return -1;
        }
        try {
            BufferedImage img = ImageIO.read(new java.io.ByteArrayInputStream(imageBytes));
            if (img == null) {
                return -1;
            }
            int stepX = Math.max(1, img.getWidth() / 96);
            int stepY = Math.max(1, img.getHeight() / 96);
            double sum = 0;
            long n = 0;
            for (int y = 0; y < img.getHeight(); y += stepY) {
                for (int x = 0; x < img.getWidth(); x += stepX) {
                    int rgb = img.getRGB(x, y);
                    sum += 0.299 * ((rgb >> 16) & 0xFF) + 0.587 * ((rgb >> 8) & 0xFF) + 0.114 * (rgb & 0xFF);
                    n++;
                }
            }
            return n == 0 ? -1 : sum / n;
        } catch (Exception e) {
            return -1;
        }
    }

    /**
     * Composes 1-4 captured 3D frames into a crisp annotated PNG (single frame, 2x1 / 3x1 row, or 2x2 grid).
     * Pure Java2D — works identically in headless mode and unit tests.
     */
    public static ComposedImage composeGridPng(List<LabeledFrame> frames, int maxEdge) throws Exception {
        if (frames == null || frames.isEmpty()) {
            throw new IllegalArgumentException("No frames to compose");
        }
        int limit = Math.max(256, Math.min(1536, maxEdge <= 0 ? 1024 : maxEdge));
        int count = frames.size();
        // 1, 2 and 3 frames sit in one row (no empty cell for three views); four make a 2x2 sheet.
        int cols = count == 4 ? 2 : count;
        int rows = count == 4 ? 2 : 1;
        int gap = count == 1 ? 0 : 4;

        P2SCapturedFrame first = frames.get(0).frame();
        double tileAspect = count == 1
                ? Math.max(0.5, Math.min(2.0, (double) first.width() / Math.max(1.0, first.height())))
                : 4.0 / 3.0;

        int tileW;
        int tileH;
        if (count == 1) {
            if (tileAspect >= 1.0) {
                tileW = limit;
                tileH = Math.max(128, (int) Math.round(limit / tileAspect));
            } else {
                tileH = limit;
                tileW = Math.max(128, (int) Math.round(limit * tileAspect));
            }
        } else if (rows == 1) {
            tileW = (limit - gap * (cols - 1)) / cols;
            tileH = Math.max(128, (int) Math.round(tileW / tileAspect));
        } else {
            tileW = (limit - gap) / 2;
            tileH = Math.max(128, (int) Math.round(tileW / tileAspect));
            if (tileH * 2 + gap > limit) {
                tileH = (limit - gap) / 2;
                tileW = Math.max(128, (int) Math.round(tileH * tileAspect));
            }
        }

        int outW = cols * tileW + (cols - 1) * gap;
        int outH = rows * tileH + (rows - 1) * gap;
        BufferedImage canvas = new BufferedImage(outW, outH, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = canvas.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setColor(new Color(18, 22, 28));
            g.fillRect(0, 0, outW, outH);

            Font labelFont = new Font(Font.SANS_SERIF, Font.BOLD, Math.max(12, Math.min(16, tileH / 22)));
            g.setFont(labelFont);
            FontMetrics fm = g.getFontMetrics();

            for (int i = 0; i < count; i++) {
                LabeledFrame lf = frames.get(i);
                P2SCapturedFrame f = lf.frame();
                BufferedImage src = new BufferedImage(f.width(), f.height(), BufferedImage.TYPE_INT_RGB);
                src.setRGB(0, 0, f.width(), f.height(), f.argb(), 0, f.width());

                int marginY = lf.trimHudMargins() ? Math.min(f.height() / 8, (int) Math.round(f.height() * 0.11)) : 0;
                int availH = Math.max(1, f.height() - marginY * 2);
                int availW = f.width();

                // Center-crop source to match target tile aspect ratio without stretching
                double srcAspect = (double) availW / (double) availH;
                int cropW = availW;
                int cropH = availH;
                if (srcAspect > tileAspect) {
                    cropW = Math.max(1, (int) Math.round(availH * tileAspect));
                } else {
                    cropH = Math.max(1, (int) Math.round(availW / tileAspect));
                }
                int sx1 = Math.max(0, (f.width() - cropW) / 2);
                int sy1 = Math.max(0, marginY + (availH - cropH) / 2);
                int sx2 = Math.min(f.width(), sx1 + cropW);
                int sy2 = Math.min(f.height(), sy1 + cropH);

                int col = i % cols;
                int row = i / cols;
                int dx = col * (tileW + gap);
                int dy = row * (tileH + gap);
                g.drawImage(src, dx, dy, dx + tileW, dy + tileH, sx1, sy1, sx2, sy2, null);

                // Orientation badge in top-left corner of each tile for Vision LLM spatial clarity
                String tag = lf.spec().label();
                if (tag != null && !tag.isEmpty()) {
                    int tw = fm.stringWidth(tag);
                    int th = fm.getHeight();
                    int padX = 8;
                    int padY = 4;
                    int bx = dx + 8;
                    int by = dy + 8;
                    int bw = tw + padX * 2;
                    int bh = th + padY;
                    g.setColor(new Color(14, 18, 26, 188));
                    g.fillRoundRect(bx, by, bw, bh, 8, 8);
                    g.setColor(new Color(255, 255, 255, 95));
                    g.drawRoundRect(bx, by, bw, bh, 8, 8);
                    g.setColor(new Color(242, 246, 252));
                    g.drawString(tag, bx + padX, by + fm.getAscent() + (padY / 2));
                }
            }
        } finally {
            g.dispose();
        }

        ByteArrayOutputStream baos = new ByteArrayOutputStream(65536);
        ImageIO.write(canvas, "png", baos);
        return new ComposedImage(baos.toByteArray(), outW, outH);
    }
}
