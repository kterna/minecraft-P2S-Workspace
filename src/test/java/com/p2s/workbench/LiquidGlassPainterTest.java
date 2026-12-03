package com.p2s.workbench;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class LiquidGlassPainterTest {

    @Test
    void sdfCornersAreTransparentWhileCenterAndRimRenderTranslucentGlass() {
        int w = 64;
        int h = 32;
        int[] px = LiquidGlassPainter.rasterize(
                w, h, 10f,
                0xC82E203D, // translucent plum glass
                0x996D5585, // rim tint
                LiquidGlassPainter.SurfaceKind.SHELL,
                false
        );
        assertEquals(w * h, px.length);

        // Extreme outer corners must be fully transparent (SDF clipped)
        assertEquals(0, (px[0] >>> 24) & 0xFF, "top-left outer corner should be transparent");
        assertEquals(0, (px[w - 1] >>> 24) & 0xFF, "top-right outer corner should be transparent");
        assertEquals(0, (px[(h - 1) * w] >>> 24) & 0xFF, "bottom-left outer corner should be transparent");
        assertEquals(0, (px[h * w - 1] >>> 24) & 0xFF, "bottom-right outer corner should be transparent");

        // Center pixel should be translucent (not fully transparent, not solid 255)
        int center = px[(h / 2) * w + (w / 2)];
        int centerA = (center >>> 24) & 0xFF;
        assertTrue(centerA >= 180 && centerA <= 235, "center alpha should remain translucent glass, got " + centerA);

        // Top-edge Fresnel rim pixel should be noticeably brighter than bottom-edge pixel
        int topEdge = px[0 * w + (w / 2)];
        int botEdge = px[(h - 1) * w + (w / 2)];
        int topLum = ((topEdge >>> 16) & 0xFF) + ((topEdge >>> 8) & 0xFF) + (topEdge & 0xFF);
        int botLum = ((botEdge >>> 16) & 0xFF) + ((botEdge >>> 8) & 0xFF) + (botEdge & 0xFF);
        assertTrue(topLum > botLum, "top Fresnel specular rim (" + topLum + ") should be brighter than bottom rim (" + botLum + ")");
    }

    @Test
    void lightThemeFrostGlassPreservesHighLuminanceAndValidEdges() {
        int w = 48;
        int h = 24;
        int[] px = LiquidGlassPainter.rasterize(
                w, h, 8f,
                0xDCEEF6FD,
                0xB0A9C4DC,
                LiquidGlassPainter.SurfaceKind.CARD,
                true
        );
        int center = px[(h / 2) * w + (w / 2)];
        int r = (center >>> 16) & 0xFF;
        int g = (center >>> 8) & 0xFF;
        int b = center & 0xFF;
        assertTrue(r >= 220 && g >= 230 && b >= 240, "light frost glass should stay bright & airy");
    }

    @Test
    void tinyAndZeroRadiusSurfacesNeverThrow() {
        int[] tiny = LiquidGlassPainter.rasterize(4, 4, 2f, 0xCC1B273D, 0x804A638A, LiquidGlassPainter.SurfaceKind.CAPSULE, false);
        assertEquals(16, tiny.length);

        int[] square = LiquidGlassPainter.rasterize(16, 16, 0f, 0xCC1B273D, 0x804A638A, LiquidGlassPainter.SurfaceKind.INSET, false);
        assertEquals(256, square.length);
        assertTrue(((square[0] >>> 24) & 0xFF) > 0, "zero-radius corner should be filled");
    }
}
