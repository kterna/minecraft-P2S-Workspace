package com.p2s.image;

import com.p2s.P2SBackport;
import com.p2s.agent.llm.ImagePayloadResolver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ClientImageStoreTest {
    @AfterEach
    void tearDown() {
        ClientImageStore.useDirectoryForTests(null);
    }

    private static byte[] makePng(int w, int h, Color color) throws Exception {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setColor(color);
        g.fillRect(0, 0, w, h);
        g.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "png", out);
        return out.toByteArray();
    }

    @Test
    void scalesDeduplicatesHydratesAndFiltersGallery(@TempDir Path tempDir) throws Exception {
        ClientImageStore.useDirectoryForTests(tempDir);

        byte[] largeRed = makePng(1200, 600, Color.RED);
        ClientImageStore.Entry t2i = ClientImageStore.saveImageBytes(
                largeRed, "image/png", "t2i", "red castle", "16:9", "voxel",
                P2SBackport.listOf(), 0.0, "gpt-image-1", 512, true);
        assertEquals(512, t2i.width());
        assertEquals(256, t2i.height());
        assertTrue(t2i.showInGallery());

        // Hydrate via ImagePayloadResolver
        String hydrated = ImagePayloadResolver.resolveBase64(t2i.toImageRef());
        assertFalse(hydrated.isEmpty());

        // Decoded pixels match expected color (red = 0xFFFF0000)
        ClientImageStore.DecodedPixels px = ClientImageStore.loadPixels(t2i.id());
        assertNotNull(px);
        assertEquals(512, px.width());
        assertEquals(256, px.height());
        assertEquals(0xFFFF0000, px.argb()[0]);

        // Save I2I referencing t2i
        byte[] blue = makePng(256, 256, Color.BLUE);
        ClientImageStore.Entry i2i = ClientImageStore.saveImageBytes(
                blue, "image/png", "i2i", "blue roof", "1:1", "",
                P2SBackport.listOf(t2i.id()), 0.6, "gpt-image-1", 512, true);

        // Save agent image + pasted hidden image
        byte[] green = makePng(128, 128, Color.GREEN);
        ClientImageStore.Entry agent = ClientImageStore.saveImageBytes(
                green, "image/png", "agent", "agent ref", "1:1", "voxel",
                P2SBackport.listOf(), 0.0, "gemini-2.5-flash-image", 512, true);
        byte[] yellow = makePng(64, 64, Color.YELLOW);
        ClientImageStore.Entry pasted = ClientImageStore.saveImageBytes(
                yellow, "image/png", "paste", "", "", "",
                P2SBackport.listOf(), 0.0, "", 512, false);

        assertEquals(3, ClientImageStore.listGallery("all").size());
        assertEquals(1, ClientImageStore.listGallery("t2i").size());
        assertEquals(1, ClientImageStore.listGallery("i2i").size());
        assertEquals(1, ClientImageStore.listGallery("agent").size());
        assertNotNull(ClientImageStore.get(pasted.id()));

        // Removing t2i from gallery keeps its blob alive because i2i still references it
        ClientImageStore.removeFromGallery(t2i.id());
        assertEquals(2, ClientImageStore.listGallery("all").size());
        assertNotNull(ClientImageStore.readBytes(t2i.id()), "Referenced base image blob must survive gallery removal");

        // Removing i2i drops it cleanly
        ClientImageStore.removeFromGallery(i2i.id());
        assertEquals(1, ClientImageStore.listGallery("all").size());
        List<ClientImageStore.Entry> remaining = ClientImageStore.listGallery("all");
        assertEquals(agent.id(), remaining.get(0).id());
    }
}
