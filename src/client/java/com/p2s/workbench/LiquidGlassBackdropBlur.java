package com.p2s.workbench;

import com.p2s.compat.P2SCapturedFrame;
import com.p2s.compat.P2SGfx;
import com.p2s.preview.BuildViewCaptureManager;

/**
 * High-radius creamy frosted-glass backdrop renderer for Liquid Glass Studio mode.
 *
 * Captures the live 3D Minecraft world before Studio UI paints, downsamples to ~240px wide,
 * runs 3-pass separable box blur (equivalent to a lush ~36-42px Gaussian blur) with subtle
 * vibrancy lift and theme tinting, masks to the rounded floating window shell, and punches a
 * clean transparent hole over the live 3D Region Preview viewport so the preview stays razor-sharp.
 */
public final class LiquidGlassBackdropBlur {
    private static final int TARGET_BLUR_W = 240;
    private static final long REFRESH_INTERVAL_MS = 220L;
    private static final int BLUR_PASSES = 3;
    private static final int BLUR_RADIUS = 6;

    private static volatile P2SCapturedFrame latestRawFrame;
    private static volatile boolean captureInFlight;
    private static long lastCaptureRequestMs;

    private static String cachedTexKey = "";
    private static String cachedSignature = "";
    private static int[] cachedPixels;
    private static int cachedW;
    private static int cachedH;
    private static long texSeq;

    private LiquidGlassBackdropBlur() {
    }

    public static void invalidate() {
        cachedSignature = "";
        lastCaptureRequestMs = 0L;
        if (!cachedTexKey.isEmpty()) {
            P2SGfx.releaseImage(cachedTexKey);
            cachedTexKey = "";
        }
        cachedPixels = null;
    }

    /**
     * Triggers a throttled world framebuffer capture BEFORE any Studio UI draws.
     * Skips cleanly while BuildViewCaptureManager is taking an agent build photo.
     */
    public static void requestCaptureIfNeeded(boolean forceImmediate) {
        if (!WbUi.isLiquidGlass() || BuildViewCaptureManager.isCapturing() || captureInFlight) {
            return;
        }
        long now = System.currentTimeMillis();
        if (!forceImmediate && latestRawFrame != null && (now - lastCaptureRequestMs) < REFRESH_INTERVAL_MS) {
            return;
        }
        captureInFlight = true;
        lastCaptureRequestMs = now;
        P2SGfx.captureFramebuffer(frame -> {
            if (frame != null && frame.valid()) {
                latestRawFrame = frame;
            }
            captureInFlight = false;
        });
    }

    /**
     * Draws the creamy blurred frosted-glass backdrop inside the floating rounded shell
     * (shellX, shellY, shellW, shellH), keeping outside margins crisp and punching a clean
     * transparent hole at (holeX1, holeY1, holeX2, holeY2) when {@code hasHole} is true.
     */
    public static boolean drawBackdrop(
            P2SGfx gfx,
            int screenW,
            int screenH,
            int shellX,
            int shellY,
            int shellW,
            int shellH,
            int radius,
            boolean hasHole,
            int holeX1,
            int holeY1,
            int holeX2,
            int holeY2,
            int tintRgb,
            boolean lightTheme
    ) {
        P2SCapturedFrame raw = latestRawFrame;
        if (gfx == null || raw == null || !raw.valid() || screenW <= 0 || screenH <= 0 || shellW <= 8 || shellH <= 8) {
            return false;
        }

        int bw = Math.min(TARGET_BLUR_W, Math.max(64, shellW));
        int bh = Math.max(40, (int) Math.round(bw * ((double) shellH / Math.max(1.0, shellW))));
        String sig = System.identityHashCode(raw) + ":" + screenW + "x" + screenH + ":"
                + shellX + "," + shellY + "," + shellW + "," + shellH + ",r" + radius + ":"
                + (hasHole ? (holeX1 + "," + holeY1 + "," + holeX2 + "," + holeY2) : "nohole")
                + ":" + Integer.toHexString(tintRgb) + ":" + (lightTheme ? "L" : "D");

        if (!sig.equals(cachedSignature) || cachedPixels == null) {
            cachedPixels = blurAndMask(
                    raw, screenW, screenH,
                    shellX, shellY, shellW, shellH, radius,
                    hasHole, holeX1, holeY1, holeX2, holeY2,
                    tintRgb, lightTheme, bw, bh
            );
            cachedW = bw;
            cachedH = bh;
            cachedSignature = sig;
            if (!cachedTexKey.isEmpty()) {
                P2SGfx.releaseImage(cachedTexKey);
            }
            cachedTexKey = "lg_blur_" + (++texSeq);
        }

        return gfx.drawImage(cachedTexKey, cachedPixels, cachedW, cachedH, shellX, shellY, shellW, shellH);
    }

    /**
     * Pure CPU downsampling + 3-pass separable blur + vibrancy + theme tint + SDF shell mask + hole punch.
     * Package-visible for deterministic unit testing without OpenGL.
     */
    static int[] blurAndMask(
            P2SCapturedFrame raw,
            int screenW,
            int screenH,
            int shellX,
            int shellY,
            int shellW,
            int shellH,
            int radiusGuiPx,
            boolean hasHole,
            int holeX1,
            int holeY1,
            int holeX2,
            int holeY2,
            int tintRgb,
            boolean lightTheme,
            int bw,
            int bh
    ) {
        int rawW = raw.width();
        int rawH = raw.height();
        int[] src = raw.argb();

        // 1. Sample the shell's sub-rectangle from the full framebuffer into bw x bh float/int channels
        int n = bw * bh;
        int[] rA = new int[n];
        int[] gA = new int[n];
        int[] bA = new int[n];

        double u0 = (double) shellX / Math.max(1.0, screenW);
        double v0 = (double) shellY / Math.max(1.0, screenH);
        double uSpan = (double) shellW / Math.max(1.0, screenW);
        double vSpan = (double) shellH / Math.max(1.0, screenH);

        for (int y = 0; y < bh; y++) {
            int sy = clamp((int) ((v0 + ((y + 0.5) / bh) * vSpan) * rawH), 0, rawH - 1);
            int syRow = sy * rawW;
            int dstRow = y * bw;
            for (int x = 0; x < bw; x++) {
                int sx = clamp((int) ((u0 + ((x + 0.5) / bw) * uSpan) * rawW), 0, rawW - 1);
                int p = src[syRow + sx];
                rA[dstRow + x] = (p >>> 16) & 0xFF;
                gA[dstRow + x] = (p >>> 8) & 0xFF;
                bA[dstRow + x] = p & 0xFF;
            }
        }

        // 2. 3-pass separable box blur (approximates smooth high-radius Gaussian blur)
        int[] rB = new int[n];
        int[] gB = new int[n];
        int[] bB = new int[n];
        for (int pass = 0; pass < BLUR_PASSES; pass++) {
            boxBlurH(rA, rB, bw, bh, BLUR_RADIUS);
            boxBlurV(rB, rA, bw, bh, BLUR_RADIUS);
            boxBlurH(gA, gB, bw, bh, BLUR_RADIUS);
            boxBlurV(gB, gA, bw, bh, BLUR_RADIUS);
            boxBlurH(bA, bB, bw, bh, BLUR_RADIUS);
            boxBlurV(bB, bA, bw, bh, BLUR_RADIUS);
        }

        // 3. Vibrancy boost + translucent theme tint wash + SDF rounded shell mask + preview hole punch
        float tr = ((tintRgb >>> 16) & 0xFF);
        float tg = ((tintRgb >>> 8) & 0xFF);
        float tb = (tintRgb & 0xFF);
        float tintMix = lightTheme ? 0.62f : 0.65f;
        float satBoost = lightTheme ? 1.15f : 1.22f;
        float shellAlpha = lightTheme ? 0.90f : 0.90f;

        float scaleX = (float) bw / Math.max(1f, shellW);
        float scaleY = (float) bh / Math.max(1f, shellH);
        float rBuf = Math.max(0f, radiusGuiPx * Math.min(scaleX, scaleY));
        float cx = bw * 0.5f;
        float cy = bh * 0.5f;
        float hx = cx - 0.5f;
        float hy = cy - 0.5f;
        float innerHx = Math.max(0f, hx - rBuf);
        float innerHy = Math.max(0f, hy - rBuf);

        // Hole bounds in buffer coordinates (slightly inset by 0.5px so border wraps cleanly)
        float hbx1 = (holeX1 - shellX) * scaleX;
        float hby1 = (holeY1 - shellY) * scaleY;
        float hbx2 = (holeX2 - shellX) * scaleX;
        float hby2 = (holeY2 - shellY) * scaleY;

        int[] out = new int[n];
        for (int y = 0; y < bh; y++) {
            float py = y + 0.5f;
            float dy = Math.abs(py - cy) - innerHy;
            float qy = dy > 0f ? dy : 0f;
            float v = (float) y / Math.max(1f, bh - 1f);
            int row = y * bw;

            for (int x = 0; x < bw; x++) {
                float px = x + 0.5f;
                if (hasHole && px >= hbx1 && px <= hbx2 && py >= hby1 && py <= hby2) {
                    out[row + x] = 0;
                    continue;
                }
                float dx = Math.abs(px - cx) - innerHx;
                float qx = dx > 0f ? dx : 0f;
                float outDist = (qx > 0f || qy > 0f) ? (float) Math.sqrt(qx * qx + qy * qy) : 0f;
                float inDist = Math.min(Math.max(dx, dy), 0f);
                float sdf = outDist + inDist - rBuf;
                if (sdf > 0.8f) {
                    out[row + x] = 0;
                    continue;
                }
                float cov = clamp01(0.55f - sdf / 1.15f);
                if (cov <= 0.005f) {
                    out[row + x] = 0;
                    continue;
                }

                // Vibrancy saturation boost (and gentle noon-sky glare damping on dark smoky glass)
                float cr = rA[row + x];
                float cg = gA[row + x];
                float cb = bA[row + x];
                float lum = 0.2126f * cr + 0.7152f * cg + 0.0722f * cb;
                cr = clamp255(lum + (cr - lum) * satBoost);
                cg = clamp255(lum + (cg - lum) * satBoost);
                cb = clamp255(lum + (cb - lum) * satBoost);
                if (!lightTheme && lum > 135f) {
                    float damp = 1f - Math.min(0.28f, (lum - 135f) / 360f);
                    cr *= damp;
                    cg *= damp;
                    cb *= damp;
                }

                // Theme glass tint wash with gentle top-to-bottom depth
                float localMix = clamp01(tintMix + (v - 0.5f) * 0.08f);
                cr = cr * (1f - localMix) + tr * localMix;
                cg = cg * (1f - localMix) + tg * localMix;
                cb = cb * (1f - localMix) + tb * localMix;

                // Subtle airy top-left ambient lift inside the glass window
                float lift = (1f - v) * (lightTheme ? 10f : 5f);
                int ri = Math.round(clamp255(cr + lift));
                int gi = Math.round(clamp255(cg + lift));
                int bi = Math.round(clamp255(cb + lift));
                int ai = Math.round(clamp01(shellAlpha * cov) * 255f);
                out[row + x] = (ai << 24) | (ri << 16) | (gi << 8) | bi;
            }
        }
        return out;
    }

    private static void boxBlurH(int[] src, int[] dst, int w, int h, int radius) {
        int diam = radius * 2 + 1;
        for (int y = 0; y < h; y++) {
            int row = y * w;
            int sum = src[row] * (radius + 1);
            for (int x = 1; x <= radius; x++) {
                sum += src[row + Math.min(x, w - 1)];
            }
            for (int x = 0; x < w; x++) {
                dst[row + x] = sum / diam;
                int addIdx = Math.min(w - 1, x + radius + 1);
                int subIdx = Math.max(0, x - radius);
                sum += src[row + addIdx] - src[row + subIdx];
            }
        }
    }

    private static void boxBlurV(int[] src, int[] dst, int w, int h, int radius) {
        int diam = radius * 2 + 1;
        for (int x = 0; x < w; x++) {
            int sum = src[x] * (radius + 1);
            for (int y = 1; y <= radius; y++) {
                sum += src[Math.min(y, h - 1) * w + x];
            }
            for (int y = 0; y < h; y++) {
                dst[y * w + x] = sum / diam;
                int addY = Math.min(h - 1, y + radius + 1);
                int subY = Math.max(0, y - radius);
                sum += src[addY * w + x] - src[subY * w + x];
            }
        }
    }

    private static int clamp(int v, int lo, int hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    private static float clamp01(float v) {
        return v <= 0f ? 0f : (v >= 1f ? 1f : v);
    }

    private static float clamp255(float v) {
        return v <= 0f ? 0f : (v >= 255f ? 255f : v);
    }
}
