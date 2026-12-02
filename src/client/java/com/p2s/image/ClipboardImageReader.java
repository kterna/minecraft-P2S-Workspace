package com.p2s.image;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.Image;
import java.awt.Toolkit;
import java.awt.datatransfer.Clipboard;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Cross-platform system clipboard image reader (Windows / macOS / Linux X11 & Wayland).
 * Must be invoked off the Minecraft render thread.
 */
public final class ClipboardImageReader {
    public enum Status {
        OK,
        NO_IMAGE,
        ERROR
    }

    public static final class Result {
        private final Status status;
        private final byte[] bytes;
        private final String error;

        private Result(Status status, byte[] bytes, String error) {
            this.status = status;
            this.bytes = bytes;
            this.error = error == null ? "" : error;
        }

        public static Result ok(byte[] bytes) { return new Result(Status.OK, bytes, ""); }
        public static Result noImage() { return new Result(Status.NO_IMAGE, null, ""); }
        public static Result error(String msg) { return new Result(Status.ERROR, null, msg); }

        public Status status() { return status; }
        public byte[] bytes() { return bytes; }
        public byte[] pngBytes() { return bytes; }
        public String error() { return error; }
        public String message() { return error; }
    }

    private static final ExecutorService CLIPBOARD_EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "p2s-clipboard-reader");
        t.setDaemon(true);
        return t;
    });

    private ClipboardImageReader() {
    }

    public static CompletableFuture<Result> readImageAsync() {
        return CompletableFuture.supplyAsync(ClipboardImageReader::readImage, CLIPBOARD_EXECUTOR);
    }

    /**
     * Quick check if clipboard currently holds an image (fast path for deciding whether Ctrl+V
     * should consume the event for image paste vs fall through to normal text paste).
     */
    public static Result readImage() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        boolean mac = os.contains("mac");
        boolean linux = os.contains("linux") || os.contains("nix");

        // 1) AWT system clipboard (works natively on Windows, macOS non-headless, and Linux X11)
        if (!GraphicsEnvironment.isHeadless()) {
            try {
                Clipboard cb = Toolkit.getDefaultToolkit().getSystemClipboard();
                Transferable t = cb.getContents(null);
                if (t != null) {
                    if (t.isDataFlavorSupported(DataFlavor.imageFlavor)) {
                        Object data = t.getTransferData(DataFlavor.imageFlavor);
                        if (data instanceof Image) {
                            byte[] png = toPng((Image) data);
                            if (png != null && png.length > 0) {
                                return Result.ok(png);
                            }
                            return Result.error("Failed to encode clipboard image");
                        }
                    }
                    if (t.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) {
                        Object filesObj = t.getTransferData(DataFlavor.javaFileListFlavor);
                        if (filesObj instanceof List) {
                            List<?> list = (List<?>) filesObj;
                            if (!list.isEmpty() && list.get(0) instanceof File) {
                                File f = (File) list.get(0);
                                if (f.isFile() && isSupportedImageFile(f.getName())) {
                                    if (f.length() > ClientImageStore.MAX_RAW_BYTES) {
                                        return Result.error("Copied image file exceeds 8 MiB limit");
                                    }
                                    return Result.ok(Files.readAllBytes(f.toPath()));
                                }
                            }
                        }
                    }
                }
            } catch (Throwable ex) {
                // Fall through to OS CLI helpers on Linux/macOS; on Windows report error only if non-headless failed unexpectedly
                if (!linux && !mac) {
                    return Result.noImage();
                }
            }
        }

        // 2) Linux Wayland / X11 CLI fallbacks
        if (linux) {
            byte[] wayland = execBytes(new String[]{"wl-paste", "--no-newline", "--type", "image/png"});
            if (isPngOrJpeg(wayland)) {
                return Result.ok(wayland);
            }
            byte[] x11 = execBytes(new String[]{"xclip", "-selection", "clipboard", "-t", "image/png", "-o"});
            if (isPngOrJpeg(x11)) {
                return Result.ok(x11);
            }
        }

        // 3) macOS headless fallback
        if (mac) {
            byte[] pngpaste = execBytes(new String[]{"pngpaste", "-"});
            if (isPngOrJpeg(pngpaste)) {
                return Result.ok(pngpaste);
            }
        }

        return Result.noImage();
    }

    private static boolean isSupportedImageFile(String name) {
        String lower = name == null ? "" : name.toLowerCase(Locale.ROOT);
        return lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg")
                || lower.endsWith(".bmp") || lower.endsWith(".gif") || lower.endsWith(".webp");
    }

    private static byte[] toPng(Image image) {
        try {
            BufferedImage buffered;
            if (image instanceof BufferedImage) {
                buffered = (BufferedImage) image;
            } else {
                int w = image.getWidth(null);
                int h = image.getHeight(null);
                if (w <= 0 || h <= 0) {
                    return null;
                }
                buffered = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
                Graphics2D g = buffered.createGraphics();
                try {
                    g.drawImage(image, 0, 0, null);
                } finally {
                    g.dispose();
                }
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(buffered, "png", out);
            return out.toByteArray();
        } catch (Throwable ex) {
            return null;
        }
    }

    private static byte[] execBytes(String[] cmd) {
        Process proc = null;
        try {
            proc = new ProcessBuilder(cmd).redirectErrorStream(false).start();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (InputStream in = proc.getInputStream()) {
                byte[] buf = new byte[8192];
                int n;
                int total = 0;
                while ((n = in.read(buf)) >= 0) {
                    total += n;
                    if (total > ClientImageStore.MAX_RAW_BYTES) {
                        proc.destroyForcibly();
                        return null;
                    }
                    out.write(buf, 0, n);
                }
            }
            if (!proc.waitFor(1500, TimeUnit.MILLISECONDS) || proc.exitValue() != 0) {
                return null;
            }
            return out.toByteArray();
        } catch (Throwable ex) {
            return null;
        } finally {
            if (proc != null) {
                proc.destroyForcibly();
            }
        }
    }

    private static boolean isPngOrJpeg(byte[] b) {
        if (b == null || b.length < 8) {
            return false;
        }
        boolean png = (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G';
        boolean jpg = (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8;
        return png || jpg;
    }
}
