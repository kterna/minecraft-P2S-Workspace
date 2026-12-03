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

    @Test
    void rimOnlyLeavesInteriorTransparentAndBackdropBlurPunchesPreviewHole() {
        int[] rim = LiquidGlassPainter.rasterize(64, 48, 12f, 0, 0x99FFFFFF, LiquidGlassPainter.SurfaceKind.RIM_ONLY, false);
        assertEquals(0, (rim[24 * 64 + 32] >>> 24) & 0xFF, "RIM_ONLY interior must stay transparent");
        assertTrue(((rim[0 * 64 + 32] >>> 24) & 0xFF) > 0, "RIM_ONLY top border must be visible");

        // Checkerboard world -> blurred glass inside shell, transparent outer corners and preview hole
        int rawW = 160;
        int rawH = 90;
        int[] checker = new int[rawW * rawH];
        for (int y = 0; y < rawH; y++) {
            for (int x = 0; x < rawW; x++) {
                checker[y * rawW + x] = ((x + y) % 2 == 0) ? 0xFF20AAFF : 0xFFFF3080;
            }
        }
        com.p2s.compat.P2SCapturedFrame raw = new com.p2s.compat.P2SCapturedFrame(rawW, rawH, checker);
        int[] blurred = LiquidGlassBackdropBlur.blurAndMask(
                raw, 800, 450,
                8, 8, 784, 434, 15,
                true, 520, 60, 770, 390,
                0xFF1B1424, false,
                160, 90
        );
        // Outer rounded corner clipped
        assertEquals(0, (blurred[0] >>> 24) & 0xFF, "rounded shell outer corner must be transparent");
        // Preview hole center (around x=645 -> u=(645-8)/784=0.81 -> bx=130, y=225 -> v=0.5 -> by=45) must be transparent
        assertEquals(0, (blurred[45 * 160 + 130] >>> 24) & 0xFF, "3D preview hole must stay 100% transparent");
        // Left glass area (around bx=40, by=45) must be smooth translucent blurred glass
        int sample = blurred[45 * 160 + 40];
        assertTrue(((sample >>> 24) & 0xFF) > 150, "frosted interior should be visible translucent glass");
    }
}
