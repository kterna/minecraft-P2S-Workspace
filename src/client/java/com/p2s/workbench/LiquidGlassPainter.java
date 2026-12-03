package com.p2s.workbench;

import com.p2s.compat.P2SGfx;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Procedural SDF anti-aliased Liquid Glass surface renderer backed by P2SGfx dynamic textures.
 * Works identically across all 16 Minecraft versions (1.13.2-26.3) with zero custom GLSL shader conflicts
 * (100% compatible with Sodium, Iris, RenderPearl, and vanilla pipelines).
 */
public final class LiquidGlassPainter {
    public enum SurfaceKind {
        SHELL,
        CARD,
        INSET,
        CAPSULE,
        ACCENT,
        GHOST,
        RIM_ONLY
    }

    private static final int MAX_CACHED_SURFACES = 160;
    private static final int MAX_TEX_DIM = 512;
    private static final Map<String, CachedSurface> CACHE = new LinkedHashMap<String, CachedSurface>(64, 0.75f, true);

    private static final class CachedSurface {
        final int texW;
        final int texH;
        final int[] pixels;

        CachedSurface(int texW, int texH, int[] pixels) {
            this.texW = texW;
            this.texH = texH;
            this.pixels = pixels;
        }
    }

    private LiquidGlassPainter() {
    }

    public static synchronized void clearCache() {
        for (String key : CACHE.keySet()) {
            P2SGfx.releaseImage(key);
        }
        CACHE.clear();
    }

    /**
     * Draws an SDF anti-aliased rounded Liquid Glass surface with directional Fresnel specular rim
     * and curved internal glass sheen.
     */
    public static void drawGlass(
            P2SGfx gfx,
            int x,
            int y,
            int w,
            int h,
            int radius,
            int fillArgb,
            int rimArgb,
            SurfaceKind kind,
            boolean lightTheme
    ) {
        if (gfx == null || w <= 0 || h <= 0) {
            return;
        }
        if (w <= 3 || h <= 3) {
            gfx.fill(x, y, x + w, y + h, fillArgb);
            return;
        }
        int safeRadius = Math.max(0, Math.min(radius, Math.min(w, h) / 2));
        int texW = w;
        int texH = h;
        float texRadius = safeRadius;
        if (texW > MAX_TEX_DIM || texH > MAX_TEX_DIM) {
            double scale = Math.min((double) MAX_TEX_DIM / texW, (double) MAX_TEX_DIM / texH);
            texW = Math.max(4, (int) Math.round(texW * scale));
            texH = Math.max(4, (int) Math.round(texH * scale));
            texRadius = (float) Math.max(1.0, safeRadius * scale);
        }

        String key = buildKey(kind, texW, texH, Math.round(texRadius * 2f), fillArgb, rimArgb, lightTheme);
        CachedSurface surface = getOrCreate(key, texW, texH, texRadius, fillArgb, rimArgb, kind, lightTheme);
        if (!gfx.drawImage(key, surface.pixels, surface.texW, surface.texH, x, y, w, h)) {
            gfx.fill(x, y, x + w, y + h, fillArgb);
        }
    }

    /** Convenience helper for drawing a razor-sharp 1px Fresnel outer rim around a blurred glass shell. */
    public static void drawShellRim(P2SGfx gfx, int x, int y, int w, int h, int radius, int rimArgb, boolean lightTheme) {
        drawGlass(gfx, x, y, w, h, radius, 0, rimArgb, SurfaceKind.RIM_ONLY, lightTheme);
    }

    /** Convenience helper for drawing an anti-aliased circular glass knob (e.g. toggle thumb). */
    public static void drawKnob(P2SGfx gfx, int x, int y, int size, int fillArgb, int rimArgb, boolean lightTheme) {
        drawGlass(gfx, x, y, size, size, size / 2, fillArgb, rimArgb, SurfaceKind.ACCENT, lightTheme);
    }

    private static synchronized CachedSurface getOrCreate(
            String key,
            int texW,
            int texH,
            float radius,
            int fillArgb,
            int rimArgb,
            SurfaceKind kind,
            boolean lightTheme
    ) {
        CachedSurface existing = CACHE.get(key);
        if (existing != null) {
            return existing;
        }
        int[] pixels = rasterize(texW, texH, radius, fillArgb, rimArgb, kind, lightTheme);
        CachedSurface created = new CachedSurface(texW, texH, pixels);
        CACHE.put(key, created);
        while (CACHE.size() > MAX_CACHED_SURFACES) {
            Iterator<Map.Entry<String, CachedSurface>> it = CACHE.entrySet().iterator();
            if (!it.hasNext()) {
                break;
            }
            String oldestKey = it.next().getKey();
            it.remove();
            P2SGfx.releaseImage(oldestKey);
        }
        return created;
    }

    static String buildKey(
            SurfaceKind kind,
            int texW,
            int texH,
            int radiusHalfSteps,
            int fillArgb,
            int rimArgb,
            boolean lightTheme
    ) {
        return "lg_" + kind.ordinal() + "_" + texW + "x" + texH + "_r" + radiusHalfSteps
                + "_" + Integer.toHexString(fillArgb) + "_" + Integer.toHexString(rimArgb)
                + (lightTheme ? "_l" : "_d");
    }

    /**
     * Pure CPU SDF rasterizer producing ARGB pixels for a rounded Liquid Glass panel.
     * Package-accessible for deterministic unit testing without an OpenGL context.
     */
    static int[] rasterize(
            int w,
            int h,
            float radius,
            int fillArgb,
            int rimArgb,
            SurfaceKind kind,
            boolean lightTheme
    ) {
        int[] out = new int[w * h];
        float fillA = ((fillArgb >>> 24) & 0xFF) / 255f;
        float fillR = ((fillArgb >>> 16) & 0xFF) / 255f;
        float fillG = ((fillArgb >>> 8) & 0xFF) / 255f;
        float fillB = (fillArgb & 0xFF) / 255f;

        float rimA = ((rimArgb >>> 24) & 0xFF) / 255f;
        float rimR = ((rimArgb >>> 16) & 0xFF) / 255f;
        float rimG = ((rimArgb >>> 8) & 0xFF) / 255f;
        float rimB = (rimArgb & 0xFF) / 255f;

        float cx = w * 0.5f;
        float cy = h * 0.5f;
        float hx = cx - 0.5f;
        float hy = cy - 0.5f;
        float r = Math.max(0f, Math.min(radius, Math.min(hx, hy)));
        float innerHx = Math.max(0f, hx - r);
        float innerHy = Math.max(0f, hy - r);

        float sheenStrength;
        float specRimBoost;
        float gradRange;
        switch (kind) {
            case RIM_ONLY:
                sheenStrength = 0f;
                specRimBoost = lightTheme ? 0.80f : 0.72f;
                gradRange = 0f;
                break;
            case SHELL:
                sheenStrength = lightTheme ? 0.06f : 0.035f;
                specRimBoost = lightTheme ? 0.68f : 0.56f;
                gradRange = lightTheme ? 0.025f : 0.025f;
                break;
            case ACCENT:
                sheenStrength = lightTheme ? 0.09f : 0.075f;
                specRimBoost = lightTheme ? 0.45f : 0.38f;
                gradRange = 0.04f;
                break;
            case CAPSULE:
                sheenStrength = lightTheme ? 0.06f : 0.035f;
                specRimBoost = lightTheme ? 0.62f : 0.50f;
                gradRange = 0.02f;
                break;
            case INSET:
                sheenStrength = lightTheme ? 0.03f : 0.015f;
                specRimBoost = lightTheme ? 0.48f : 0.36f;
                gradRange = -0.015f;
                break;
            case GHOST:
                sheenStrength = lightTheme ? 0.04f : 0.02f;
                specRimBoost = lightTheme ? 0.42f : 0.34f;
                gradRange = 0.01f;
                break;
            default: // CARD
                sheenStrength = lightTheme ? 0.055f : 0.03f;
                specRimBoost = lightTheme ? 0.62f : 0.48f;
                gradRange = 0.02f;
                break;
        }

        float invW = 1f / Math.max(1f, w - 1f);
        float invH = 1f / Math.max(1f, h - 1f);
        boolean hasRim = rimA > 0.01f;
        boolean rimOnly = kind == SurfaceKind.RIM_ONLY;

        for (int py = 0; py < h; py++) {
            float v = py * invH;
            float dy = Math.abs((py + 0.5f) - cy) - innerHy;
            float qy = dy > 0f ? dy : 0f;
            int row = py * w;

            for (int px = 0; px < w; px++) {
                float dx = Math.abs((px + 0.5f) - cx) - innerHx;
                float qx = dx > 0f ? dx : 0f;

                float outsideDist = (qx > 0f || qy > 0f) ? (float) Math.sqrt(qx * qx + qy * qy) : 0f;
                float insideDist = Math.min(Math.max(dx, dy), 0f);
                float sdf = outsideDist + insideDist - r;

                if (sdf > 0.70f || (rimOnly && sdf < -1.35f)) {
                    out[row + px] = 0;
                    continue;
                }

                float cov = clamp01(0.5f - sdf / 1.10f);
                if (cov <= 0.002f) {
                    out[row + px] = 0;
                    continue;
                }

                float u = px * invW;
                float br = fillR;
                float bg = fillG;
                float bb = fillB;
                float ba = rimOnly ? 0f : fillA;

                if (!rimOnly) {
                    // Subtle optical depth gradient (clean satin glass, never glossy plastic)
                    float gradLift = (0.5f - v) * gradRange;
                    br = clamp01(br + gradLift);
                    bg = clamp01(bg + gradLift);
                    bb = clamp01(bb + gradLift);

                    // Whisper-light top-left internal ambient sheen
                    if (sheenStrength > 0.001f) {
                        float sheenFalloff = clamp01(1f - (v * 1.65f + u * 0.35f));
                        float sheen = sheenFalloff * sheenFalloff * sheenStrength;
                        if (sheen > 0.001f) {
                            br = clamp01(br + (1f - br) * sheen);
                            bg = clamp01(bg + (1f - bg) * sheen);
                            bb = clamp01(bb + (1f - bb) * sheen);
                        }
                    }
                }

                // Crisp 1px directional Fresnel silver-white glass hairline (with subtle opposite-corner optical bounce)
                if (hasRim && sdf >= -1.15f) {
                    float rimBand = 1f - clamp01((-sdf - 0.08f) / 1.05f);
                    float primaryFresnel = clamp01(1.02f - (u * 0.42f + v * 0.65f));
                    float counterBounce = clamp01((u * 0.52f + v * 0.52f) - 0.52f) * (rimOnly ? 0.55f : 0.36f);
                    float fresnelDir = clamp01(Math.max(primaryFresnel, counterBounce));
                    float topCaustic = (py <= 1 && v < 0.12f) ? 0.22f : 0f;
                    float specMix = clamp01(fresnelDir * specRimBoost + topCaustic);

                    float rr = rimR + (1f - rimR) * specMix;
                    float rg = rimG + (1f - rimG) * specMix;
                    float rb = rimB + (1f - rimB) * specMix;
                    float effectiveRimA = clamp01(rimA * (0.45f + 0.55f * fresnelDir) + specMix * (rimOnly ? 0.32f : 0.22f)) * rimBand;

                    if (rimOnly) {
                        br = rr;
                        bg = rg;
                        bb = rb;
                        ba = effectiveRimA;
                    } else {
                        float outA = effectiveRimA + ba * (1f - effectiveRimA);
                        if (outA > 0.001f) {
                            br = (rr * effectiveRimA + br * ba * (1f - effectiveRimA)) / outA;
                            bg = (rg * effectiveRimA + bg * ba * (1f - effectiveRimA)) / outA;
                            bb = (rb * effectiveRimA + bb * ba * (1f - effectiveRimA)) / outA;
                            ba = outA;
                        }
                    }
                }

                int a = Math.round(clamp01(ba * cov) * 255f);
                int ri = Math.round(clamp01(br) * 255f);
                int gi = Math.round(clamp01(bg) * 255f);
                int bi = Math.round(clamp01(bb) * 255f);
                out[row + px] = (a << 24) | (ri << 16) | (gi << 8) | bi;
            }
        }
        return out;
    }

    private static float clamp01(float v) {
        return v <= 0f ? 0f : (v >= 1f ? 1f : v);
    }

    /** Helper to create translucent tinted glass ARGB from a theme base color. */
    public static int glassTint(int baseRgb, int alpha255) {
        int a = Math.max(0, Math.min(255, alpha255));
        return (a << 24) | (baseRgb & 0x00FFFFFF);
    }

    /** Package-visible cache size for unit testing. */
    static synchronized int cacheSizeForTests() {
        return CACHE.size();
    }
}
