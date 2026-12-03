package com.p2s.image;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.*;

public class ClipboardImageReaderTest {

    @Test
    void windowsPowerShellScriptEncodesCleanlyAsUtf16LeBase64() {
        String encoded = ClipboardImageReader.encodePowerShellUtf16Le(ClipboardImageReader.WINDOWS_PS_SCRIPT);
        assertNotNull(encoded);
        assertFalse(encoded.isEmpty());
        assertFalse(encoded.contains(" "), "EncodedCommand Base64 must not contain spaces");
        assertFalse(encoded.contains("\""), "EncodedCommand Base64 must not contain quotes");

        String decoded = new String(Base64.getDecoder().decode(encoded), StandardCharsets.UTF_16LE);
        assertEquals(ClipboardImageReader.WINDOWS_PS_SCRIPT, decoded);
        assertTrue(decoded.contains("GetDataPresent($fmt)"), "Should probe PNG/JPEG raw clipboard formats");
        assertTrue(decoded.contains("PresentationCore"), "Should include WPF DIBv5 fallback");
        assertTrue(decoded.contains("HTML Format"), "Should include QQ/WeChat HTML file:/// fallback");
        assertTrue(decoded.contains("ContainsFileDropList"), "Should include Explorer file drop fallback");
    }

    @Test
    void readLocalImageFileAndUriListAcceptValidPng(@TempDir Path tempDir) throws Exception {
        Path pngPath = tempDir.resolve("sample.png");
        BufferedImage img = new BufferedImage(8, 6, BufferedImage.TYPE_INT_ARGB);
        img.setRGB(0, 0, 0xFF336699);
        ImageIO.write(img, "png", pngPath.toFile());

        ClipboardImageReader.Result direct = ClipboardImageReader.readLocalImageFile(pngPath.toFile());
        assertNotNull(direct);
        assertEquals(ClipboardImageReader.Status.OK, direct.status());
        assertNotNull(direct.pngBytes());
        assertTrue(direct.pngBytes().length > 8);

        String uriList = "# comment\r\n" + pngPath.toUri().toString() + "\r\n";
        ClipboardImageReader.Result viaUri = ClipboardImageReader.readUriListBytes(uriList.getBytes(StandardCharsets.UTF_8));
        assertNotNull(viaUri);
        assertEquals(ClipboardImageReader.Status.OK, viaUri.status());
        assertArrayEquals(direct.pngBytes(), viaUri.pngBytes());

        Path txtPath = tempDir.resolve("notes.txt");
        Files.write(txtPath, "hello".getBytes(StandardCharsets.UTF_8));
        assertNull(ClipboardImageReader.readLocalImageFile(txtPath.toFile()));
    }
}
