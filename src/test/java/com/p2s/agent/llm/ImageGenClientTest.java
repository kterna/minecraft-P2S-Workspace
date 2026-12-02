package com.p2s.agent.llm;

import com.p2s.P2SBackport;
import com.p2s.agent.core.AbortSignal;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class ImageGenClientTest {
    // Valid 1x1 PNG bytes
    private static final byte[] TINY_PNG = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+X2dIAAAAASUVORK5CYII=");
    private static final String TINY_B64 = Base64.getEncoder().encodeToString(TINY_PNG);

    private HttpServer server;
    private String baseUrl;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    private static String readBody(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    private static void writeResponse(com.sun.net.httpserver.HttpExchange ex, int code, String contentType, byte[] data) throws IOException {
        ex.getResponseHeaders().set("Content-Type", contentType);
        ex.sendResponseHeaders(code, data.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(data);
        }
    }

    @Test
    void openAiImagesSupportsT2iAndMultipartI2iAndUrlDownload() {
        AtomicReference<String> lastT2iBody = new AtomicReference<>();
        AtomicReference<String> lastEditType = new AtomicReference<>();

        server.createContext("/v1/images/generations", ex -> {
            lastT2iBody.set(readBody(ex.getRequestBody()));
            String resp = "{\"data\":[{\"url\":\"" + baseUrl + "/download/out.png\",\"revised_prompt\":\"refined\"}]}";
            writeResponse(ex, 200, "application/json", resp.getBytes(StandardCharsets.UTF_8));
        });
        server.createContext("/download/out.png", ex -> writeResponse(ex, 200, "image/png", TINY_PNG));
        server.createContext("/v1/images/edits", ex -> {
            lastEditType.set(ex.getRequestHeaders().getFirst("Content-Type"));
            readBody(ex.getRequestBody());
            String resp = "{\"data\":[{\"b64_json\":\"" + TINY_B64 + "\"}]}";
            writeResponse(ex, 200, "application/json", resp.getBytes(StandardCharsets.UTF_8));
        });
        server.start();

        ImageGenClient.Config cfg = new ImageGenClient.Config(
                ImageGenProtocol.OPENAI_IMAGES, baseUrl + "/v1/chat/completions", "k", "gpt-image-1", "1024x1024", 15);

        ImageGenClient.Result t2i = ImageGenClient.generate(cfg,
                new ImageGenClient.GenRequest("t2i", "medieval wooden tower", "16:9", "voxel", 0.5, P2SBackport.listOf()),
                AbortSignal.none());
        assertTrue(t2i.ok(), t2i.error());
        assertArrayEquals(TINY_PNG, t2i.imageBytes());
        assertEquals("refined", t2i.revisedPrompt());
        assertTrue(lastT2iBody.get().contains("\"size\":\"1536x1024\""));

        ImageGenClient.ReferenceImage ref = new ImageGenClient.ReferenceImage(TINY_PNG, "image/png", "base.png");
        ImageGenClient.Result i2i = ImageGenClient.generate(cfg,
                new ImageGenClient.GenRequest("i2i", "make it snowy", "1:1", "", 0.45, P2SBackport.listOf(ref)),
                AbortSignal.none());
        assertTrue(i2i.ok(), i2i.error());
        assertArrayEquals(TINY_PNG, i2i.imageBytes());
        assertNotNull(lastEditType.get());
        assertTrue(lastEditType.get().startsWith("multipart/form-data"));
    }

    @Test
    void geminiNativeSupportsT2iAndI2iInlineData() {
        AtomicReference<String> receivedBody = new AtomicReference<>();
        AtomicReference<String> receivedKey = new AtomicReference<>();

        server.createContext("/v1beta/models/gemini-2.5-flash-image:generateContent", ex -> {
            receivedKey.set(ex.getRequestHeaders().getFirst("x-goog-api-key"));
            receivedBody.set(readBody(ex.getRequestBody()));
            String resp = "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"done\"},{\"inlineData\":{\"mimeType\":\"image/png\",\"data\":\""
                    + TINY_B64 + "\"}}]}}]}";
            writeResponse(ex, 200, "application/json", resp.getBytes(StandardCharsets.UTF_8));
        });
        server.start();

        ImageGenClient.Config cfg = new ImageGenClient.Config(
                ImageGenProtocol.GEMINI_NATIVE, baseUrl + "/v1beta", "gkey", "gemini-2.5-flash-image", "1024x1024", 15);
        ImageGenClient.ReferenceImage ref = new ImageGenClient.ReferenceImage(TINY_PNG, "image/png", "base.png");
        ImageGenClient.Result res = ImageGenClient.generate(cfg,
                new ImageGenClient.GenRequest("i2i", "oriental pavilion", "4:3", "", 0.6, P2SBackport.listOf(ref)),
                AbortSignal.none());
        assertTrue(res.ok(), res.error());
        assertArrayEquals(TINY_PNG, res.imageBytes());
        assertEquals("gkey", receivedKey.get());
        assertTrue(receivedBody.get().contains("\"aspectRatio\":\"4:3\""));
        assertTrue(receivedBody.get().contains("\"inlineData\""));
    }

    @Test
    void openAiChatCompatibleRetriesWithoutModalitiesAndExtractsDataUrl() {
        AtomicInteger calls = new AtomicInteger();
        server.createContext("/v1/chat/completions", ex -> {
            String body = readBody(ex.getRequestBody());
            int n = calls.incrementAndGet();
            if (n == 1 && body.contains("modalities")) {
                writeResponse(ex, 400, "application/json", "{\"error\":{\"message\":\"unknown field: modalities\"}}".getBytes(StandardCharsets.UTF_8));
                return;
            }
            String resp = "{\"choices\":[{\"message\":{\"content\":\"Here is your reference:\\n![ref](data:image/png;base64,"
                    + TINY_B64 + ")\"}}]}";
            writeResponse(ex, 200, "application/json", resp.getBytes(StandardCharsets.UTF_8));
        });
        server.start();

        ImageGenClient.Config cfg = new ImageGenClient.Config(
                ImageGenProtocol.OPENAI_CHAT_IMAGE, baseUrl + "/v1", "key", "nano-banana", "1024x1024", 15);
        ImageGenClient.Result res = ImageGenClient.generate(cfg,
                new ImageGenClient.GenRequest("t2i", "gothic cathedral", "3:4", "concept", 0.5, P2SBackport.listOf()),
                AbortSignal.none());
        assertTrue(res.ok(), res.error());
        assertEquals(2, calls.get());
        assertArrayEquals(TINY_PNG, res.imageBytes());
    }
}
