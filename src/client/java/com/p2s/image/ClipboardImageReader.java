package com.p2s.image;

import com.p2s.P2SMod;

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
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Cross-platform system clipboard image reader (Windows / macOS / Linux X11 & Wayland).
 * Supports both bitmap images (screenshots / browser "Copy Image") AND copied external image files
 * (Explorer/Finder/file-manager Ctrl+C or "Copy as path"), even when Minecraft runs with
 * {@code java.awt.headless=true}.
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

    // Exit codes returned by the Windows PowerShell STA clipboard helper (passed via -EncodedCommand):
    // 0 = image written to P2S_CLIP_OUT, 2 = no image on clipboard, 3 = file too large
    static final String WINDOWS_PS_SCRIPT =
            "$ErrorActionPreference='Stop'\n"
            + "Add-Type -AssemblyName System.Windows.Forms\n"
            + "Add-Type -AssemblyName System.Drawing\n"
            + "$out=$env:P2S_CLIP_OUT\n"
            + "$max=[int64]$env:P2S_CLIP_MAX\n"
            + "function Save-ImgFile([string]$raw){\n"
            + "  if([string]::IsNullOrWhiteSpace($raw)){ return $false }\n"
            + "  $p=$raw.Trim().Trim([char]34,[char]39)\n"
            + "  if($p.StartsWith('file:///',[System.StringComparison]::OrdinalIgnoreCase)){\n"
            + "    try{ $p=([Uri]$p).LocalPath } catch {}\n"
            + "  }\n"
            + "  if(-not $p -or -not (Test-Path -LiteralPath $p -PathType Leaf)){ return $false }\n"
            + "  $ext=[System.IO.Path]::GetExtension($p).ToLowerInvariant()\n"
            + "  if($ext -notin @('.png','.jpg','.jpeg','.bmp','.gif','.webp')){ return $false }\n"
            + "  $len=(Get-Item -LiteralPath $p).Length\n"
            + "  if($len -le 0){ return $false }\n"
            + "  if($len -gt $max){ exit 3 }\n"
            + "  if($ext -in @('.png','.jpg','.jpeg')){\n"
            + "    [System.IO.File]::Copy($p,$out,$true); exit 0\n"
            + "  }\n"
            + "  try{\n"
            + "    $img=[System.Drawing.Image]::FromFile($p)\n"
            + "    try{ $img.Save($out,[System.Drawing.Imaging.ImageFormat]::Png); exit 0 } finally { $img.Dispose() }\n"
            + "  } catch {\n"
            + "    [System.IO.File]::Copy($p,$out,$true); exit 0\n"
            + "  }\n"
            + "}\n"
            + "function Save-RawData($obj){\n"
            + "  if($null -eq $obj){ return }\n"
            + "  if($obj -is [byte[]]){\n"
            + "    if($obj.Length -gt $max){ exit 3 }\n"
            + "    if($obj.Length -ge 8){ [System.IO.File]::WriteAllBytes($out,$obj); exit 0 }\n"
            + "  } elseif($obj -is [System.IO.Stream]){\n"
            + "    try{\n"
            + "      if($obj.CanSeek){ $obj.Position=0 }\n"
            + "      $ms=New-Object System.IO.MemoryStream\n"
            + "      try{\n"
            + "        $obj.CopyTo($ms)\n"
            + "        $bytes=$ms.ToArray()\n"
            + "        if($bytes.Length -gt $max){ exit 3 }\n"
            + "        if($bytes.Length -ge 8){ [System.IO.File]::WriteAllBytes($out,$bytes); exit 0 }\n"
            + "      } finally { $ms.Dispose() }\n"
            + "    } finally { $obj.Dispose() }\n"
            + "  }\n"
            + "}\n"
            + "$data=$null\n"
            + "try{ $data=[System.Windows.Forms.Clipboard]::GetDataObject() } catch {}\n"
            + "if($null -ne $data){\n"
            + "  foreach($fmt in @('PNG','image/png','image/jpeg','JFIF')){\n"
            + "    try{\n"
            + "      if($data.GetDataPresent($fmt)){\n"
            + "        Save-RawData ($data.GetData($fmt))\n"
            + "      }\n"
            + "    } catch {}\n"
            + "  }\n"
            + "}\n"
            + "try{\n"
            + "  if([System.Windows.Forms.Clipboard]::ContainsImage()){\n"
            + "    $img=[System.Windows.Forms.Clipboard]::GetImage()\n"
            + "    if($null -ne $img){\n"
            + "      try{ $img.Save($out,[System.Drawing.Imaging.ImageFormat]::Png); exit 0 } finally { $img.Dispose() }\n"
            + "    }\n"
            + "  }\n"
            + "} catch {}\n"
            + "try{\n"
            + "  Add-Type -AssemblyName PresentationCore\n"
            + "  if([System.Windows.Clipboard]::ContainsImage()){\n"
            + "    $bmp=[System.Windows.Clipboard]::GetImage()\n"
            + "    if($null -ne $bmp){\n"
            + "      $enc=New-Object System.Windows.Media.Imaging.PngBitmapEncoder\n"
            + "      $enc.Frames.Add([System.Windows.Media.Imaging.BitmapFrame]::Create($bmp))\n"
            + "      $fs=[System.IO.File]::Open($out,[System.IO.FileMode]::Create)\n"
            + "      try{ $enc.Save($fs) } finally { $fs.Dispose() }\n"
            + "      if((Get-Item -LiteralPath $out).Length -gt 0){ exit 0 }\n"
            + "    }\n"
            + "  }\n"
            + "} catch {}\n"
            + "try{\n"
            + "  if([System.Windows.Forms.Clipboard]::ContainsFileDropList()){\n"
            + "    foreach($f in [System.Windows.Forms.Clipboard]::GetFileDropList()){\n"
            + "      Save-ImgFile $f | Out-Null\n"
            + "    }\n"
            + "  }\n"
            + "} catch {}\n"
            + "if($null -ne $data){\n"
            + "  try{\n"
            + "    if($data.GetDataPresent('HTML Format')){\n"
            + "      $html=[string]$data.GetData('HTML Format')\n"
            + "      $m=[regex]::Match($html,'src=[\"'']?(file:///[^\"''>\\s]+)',[System.Text.RegularExpressions.RegexOptions]::IgnoreCase)\n"
            + "      if($m.Success){ Save-ImgFile $m.Groups[1].Value | Out-Null }\n"
            + "    }\n"
            + "  } catch {}\n"
            + "}\n"
            + "try{\n"
            + "  if([System.Windows.Forms.Clipboard]::ContainsText()){\n"
            + "    $txt=([System.Windows.Forms.Clipboard]::GetText()).Trim()\n"
            + "    if($txt.Length -ge 4 -and $txt.Length -le 520 -and -not $txt.Contains([char]10)){\n"
            + "      Save-ImgFile $txt | Out-Null\n"
            + "    }\n"
            + "  }\n"
            + "} catch {}\n"
            + "exit 2\n";

    static String encodePowerShellUtf16Le(String script) {
        return Base64.getEncoder().encodeToString((script == null ? "" : script).getBytes(StandardCharsets.UTF_16LE));
    }

    private ClipboardImageReader() {
    }

    public static CompletableFuture<Result> readImageAsync() {
        return CompletableFuture.supplyAsync(ClipboardImageReader::readImage, CLIPBOARD_EXECUTOR);
    }

    public static Result readImage() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        boolean windows = os.contains("win");
        boolean mac = os.contains("mac");
        boolean linux = os.contains("linux") || os.contains("nix");

        // 1) AWT system clipboard (works when JVM is non-headless)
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
                            // Fall through to OS native clipboard helpers (e.g. async ToolkitImage / DIBv5).
                        }
                    }
                    if (t.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) {
                        Object filesObj = t.getTransferData(DataFlavor.javaFileListFlavor);
                        if (filesObj instanceof List) {
                            for (Object entry : (List<?>) filesObj) {
                                if (entry instanceof File) {
                                    Result r = readLocalImageFile((File) entry);
                                    if (r != null) {
                                        return r;
                                    }
                                }
                            }
                        }
                    }
                }
            } catch (Throwable ignored) {
                // Fall through to OS headless helpers below.
            }
        }

        // 2) Windows headless fallback (Minecraft runs with java.awt.headless=true)
        if (windows) {
            Result win = readWindowsClipboardImage();
            if (win != null) {
                return win;
            }
        }

        // 3) Linux Wayland / X11 CLI fallbacks (bitmap images + copied file URI lists)
        if (linux) {
            byte[] wayland = execBytes(new String[]{"wl-paste", "--no-newline", "--type", "image/png"}, 1500);
            if (isSupportedImageHeader(wayland)) {
                return Result.ok(wayland);
            }
            byte[] x11 = execBytes(new String[]{"xclip", "-selection", "clipboard", "-t", "image/png", "-o"}, 1500);
            if (isSupportedImageHeader(x11)) {
                return Result.ok(x11);
            }
            Result wlFile = readUriListBytes(execBytes(new String[]{"wl-paste", "--no-newline", "--type", "text/uri-list"}, 1500));
            if (wlFile != null) {
                return wlFile;
            }
            Result x11File = readUriListBytes(execBytes(new String[]{"xclip", "-selection", "clipboard", "-t", "text/uri-list", "-o"}, 1500));
            if (x11File != null) {
                return x11File;
            }
        }

        // 4) macOS headless fallback (pngpaste + osascript fallback)
        if (mac) {
            byte[] pngpaste = execBytes(new String[]{"pngpaste", "-"}, 1500);
            if (isSupportedImageHeader(pngpaste)) {
                return Result.ok(pngpaste);
            }
            Result macScript = readMacClipboardImage();
            if (macScript != null) {
                return macScript;
            }
        }

        return Result.noImage();
    }

    private static Result readWindowsClipboardImage() {
        Path tmp = null;
        Path logTmp = null;
        Process proc = null;
        try {
            tmp = Files.createTempFile("p2s-clip-", ".bin");
            logTmp = Files.createTempFile("p2s-clip-log-", ".txt");
            String encoded = encodePowerShellUtf16Le(WINDOWS_PS_SCRIPT);
            ProcessBuilder pb = new ProcessBuilder(
                    "powershell.exe",
                    "-NoProfile",
                    "-NonInteractive",
                    "-STA",
                    "-WindowStyle", "Hidden",
                    "-EncodedCommand", encoded
            );
            pb.environment().put("P2S_CLIP_OUT", tmp.toAbsolutePath().toString());
            pb.environment().put("P2S_CLIP_MAX", Integer.toString(ClientImageStore.MAX_RAW_BYTES));
            pb.redirectErrorStream(true);
            pb.redirectOutput(logTmp.toFile());
            proc = pb.start();
            if (!proc.waitFor(10000, TimeUnit.MILLISECONDS)) {
                proc.destroyForcibly();
                P2SMod.LOGGER.warn("Windows clipboard helper timed out after 10s");
                return null;
            }
            int code = proc.exitValue();
            if (code == 3) {
                return Result.error("Copied image file exceeds 8 MiB limit");
            }
            if (code == 0 && Files.isRegularFile(tmp)) {
                byte[] bytes = Files.readAllBytes(tmp);
                if (bytes.length > ClientImageStore.MAX_RAW_BYTES) {
                    return Result.error("Copied image exceeds 8 MiB limit");
                }
                if (bytes.length > 0) {
                    return Result.ok(bytes);
                }
            }
            if (code != 2 && Files.isRegularFile(logTmp)) {
                String outText = new String(Files.readAllBytes(logTmp), StandardCharsets.UTF_8).trim();
                if (!outText.isEmpty()) {
                    String snippet = outText.length() > 300 ? outText.substring(0, 300) : outText;
                    P2SMod.LOGGER.warn("Windows clipboard helper exited with code {}: {}", code, snippet);
                }
            }
            return null;
        } catch (Throwable ex) {
            P2SMod.LOGGER.warn("Windows clipboard helper failed: {}", ex.getMessage());
            return null;
        } finally {
            if (proc != null) {
                proc.destroyForcibly();
            }
            if (tmp != null) {
                try {
                    Files.deleteIfExists(tmp);
                } catch (Throwable ignored) {
                }
            }
            if (logTmp != null) {
                try {
                    Files.deleteIfExists(logTmp);
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private static Result readMacClipboardImage() {
        Path tmp = null;
        Process proc = null;
        try {
            tmp = Files.createTempFile("p2s-clip-", ".png");
            String pathStr = tmp.toAbsolutePath().toString().replace("\\", "\\\\").replace("\"", "\\\"");
            String script = "try\n"
                    + "set theData to the clipboard as «class PNGf»\n"
                    + "set f to open for access POSIX file \"" + pathStr + "\" with write permission\n"
                    + "set eof f to 0\n"
                    + "write theData to f\n"
                    + "close access f\n"
                    + "return \"OK\"\n"
                    + "on error\n"
                    + "try\n"
                    + "set p to POSIX path of (the clipboard as «class furl»)\n"
                    + "return \"FILE:\" & p\n"
                    + "on error\n"
                    + "return \"NONE\"\n"
                    + "end try\n"
                    + "end try";
            ProcessBuilder pb = new ProcessBuilder("osascript", "-e", script);
            pb.redirectErrorStream(true);
            proc = pb.start();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (InputStream in = proc.getInputStream()) {
                byte[] buf = new byte[1024];
                int n;
                while ((n = in.read(buf)) >= 0) {
                    out.write(buf, 0, n);
                }
            }
            if (!proc.waitFor(3000, TimeUnit.MILLISECONDS) || proc.exitValue() != 0) {
                return null;
            }
            String resp = new String(out.toByteArray(), StandardCharsets.UTF_8).trim();
            if ("OK".equals(resp) && Files.isRegularFile(tmp)) {
                byte[] bytes = Files.readAllBytes(tmp);
                if (bytes.length > 0 && bytes.length <= ClientImageStore.MAX_RAW_BYTES) {
                    return Result.ok(bytes);
                }
            } else if (resp.startsWith("FILE:")) {
                File f = new File(resp.substring("FILE:".length()).trim());
                return readLocalImageFile(f);
            }
            return null;
        } catch (Throwable ignored) {
            return null;
        } finally {
            if (proc != null) {
                proc.destroyForcibly();
            }
            if (tmp != null) {
                try {
                    Files.deleteIfExists(tmp);
                } catch (Throwable ignored) {
                }
            }
        }
    }

    static Result readUriListBytes(byte[] raw) {
        if (raw == null || raw.length == 0) {
            return null;
        }
        String text = new String(raw, StandardCharsets.UTF_8);
        String[] lines = text.split("\\r?\\n");
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                continue;
            }
            try {
                File f = trimmed.startsWith("file://") ? new File(new URI(trimmed)) : new File(trimmed);
                Result r = readLocalImageFile(f);
                if (r != null) {
                    return r;
                }
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    static Result readLocalImageFile(File f) {
        if (f == null || !f.isFile() || !isSupportedImageFile(f.getName())) {
            return null;
        }
        if (f.length() <= 0) {
            return null;
        }
        if (f.length() > ClientImageStore.MAX_RAW_BYTES) {
            return Result.error("Copied image file exceeds 8 MiB limit");
        }
        try {
            String lower = f.getName().toLowerCase(Locale.ROOT);
            if (lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg")) {
                return Result.ok(Files.readAllBytes(f.toPath()));
            }
            BufferedImage img = ImageIO.read(f);
            if (img != null) {
                byte[] png = toPng(img);
                if (png != null && png.length > 0) {
                    return Result.ok(png);
                }
            }
            return Result.ok(Files.readAllBytes(f.toPath()));
        } catch (Throwable ex) {
            return Result.error("Failed to read copied image file: " + ex.getMessage());
        }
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
                // Ensure async ToolkitImage loads dimensions/pixels before reading width/height
                javax.swing.ImageIcon loaded = new javax.swing.ImageIcon(image);
                int w = loaded.getIconWidth();
                int h = loaded.getIconHeight();
                if (w <= 0 || h <= 0) {
                    w = image.getWidth(null);
                    h = image.getHeight(null);
                }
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

    private static byte[] execBytes(String[] cmd, long timeoutMs) {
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
            if (!proc.waitFor(timeoutMs, TimeUnit.MILLISECONDS) || proc.exitValue() != 0) {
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

    private static boolean isSupportedImageHeader(byte[] b) {
        if (b == null || b.length < 8) {
            return false;
        }
        boolean png = (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G';
        boolean jpg = (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8;
        return png || jpg;
    }
}
