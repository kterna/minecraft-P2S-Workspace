package com.p2s.compat;

/** Immutable ARGB snapshot read back from the live Minecraft main framebuffer. */
public final class P2SCapturedFrame {
    private final int width;
    private final int height;
    private final int[] argb;

    public P2SCapturedFrame(int width, int height, int[] argb) {
        this.width = Math.max(0, width);
        this.height = Math.max(0, height);
        this.argb = argb == null ? new int[0] : argb;
    }

    public int width() {
        return width;
    }

    public int height() {
        return height;
    }

    public int[] argb() {
        return argb;
    }

    public boolean valid() {
        return width > 0 && height > 0 && argb.length >= width * height;
    }
}
