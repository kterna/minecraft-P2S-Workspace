package com.p2s.agent.llm;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class ModelListClientTest {
    @Test
    void resolvesModelsUrlsAcrossProtocols() {
        assertEquals("https://api.openai.com/v1/models",
                ModelListClient.resolveModelsUrl("https://api.openai.com/v1/chat/completions", LlmApi.OPENAI_COMPLETIONS));
        assertEquals("https://api.openai.com/v1/models",
                ModelListClient.resolveModelsUrl("https://api.openai.com/v1/responses", LlmApi.OPENAI_RESPONSES));
        assertEquals("https://proxy.example.com/v1/models",
                ModelListClient.resolveModelsUrl("https://proxy.example.com", LlmApi.OPENAI_COMPLETIONS));
        assertEquals("https://api.anthropic.com/v1/models",
                ModelListClient.resolveModelsUrl("https://api.anthropic.com/v1/messages", LlmApi.ANTHROPIC_MESSAGES));
        assertEquals("https://generativelanguage.googleapis.com/v1beta/models",
                ModelListClient.resolveModelsUrl("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-pro:generateContent", LlmApi.GOOGLE_GENERATIVE_AI));
        assertEquals("https://api.openai.com/v1/models",
                ModelListClient.resolveImageModelsUrl("https://api.openai.com/v1/images/generations", ImageGenProtocol.OPENAI_IMAGES));
        assertEquals("https://generativelanguage.googleapis.com/v1beta/models",
                ModelListClient.resolveImageModelsUrl("https://generativelanguage.googleapis.com/v1beta", ImageGenProtocol.GEMINI_NATIVE));
    }

    @Test
    void fetchesOpenAiAndGeminiModelListsOverHttp() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        AtomicReference<String> authHeader = new AtomicReference<>("");
        AtomicReference<String> googHeader = new AtomicReference<>("");
        server.createContext("/v1/models", ex -> {
            authHeader.set(ex.getRequestHeaders().getFirst("Authorization"));
            byte[] payload = "{\"data\":[{\"id\":\"gpt-4.1\"},{\"id\":\"claude-sonnet-4\"},{\"id\":\"gpt-4.1\"}]}"
                    .getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "application/json");
            ex.sendResponseHeaders(200, payload.length);
            try (OutputStream os = ex.getResponseBody()) {
                os.write(payload);
            }
        });
        server.createContext("/v1beta/models", ex -> {
            googHeader.set(ex.getRequestHeaders().getFirst("x-goog-api-key"));
            byte[] payload = "{\"models\":[{\"name\":\"models/gemini-2.5-flash-image\"},{\"name\":\"models/gemini-2.5-pro\"}]}"
                    .getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "application/json");
            ex.sendResponseHeaders(200, payload.length);
            try (OutputStream os = ex.getResponseBody()) {
                os.write(payload);
            }
        });
        server.start();
        try {
            int port = server.getAddress().getPort();
            ModelListClient.FetchResult openAi = ModelListClient.fetchModels(
                    "http://127.0.0.1:" + port + "/v1/chat/completions", "sk-test", LlmApi.OPENAI_COMPLETIONS);
            assertTrue(openAi.ok(), openAi.error());
            assertEquals("Bearer sk-test", authHeader.get());
            assertEquals(2, openAi.models().size());
            assertEquals("claude-sonnet-4", openAi.models().get(0));
            assertEquals("gpt-4.1", openAi.models().get(1));

            ModelListClient.FetchResult gemini = ModelListClient.fetchImageModels(
                    "http://127.0.0.1:" + port + "/v1beta", "g-key", ImageGenProtocol.GEMINI_NATIVE);
            assertTrue(gemini.ok(), gemini.error());
            assertEquals("g-key", googHeader.get());
            assertEquals(2, gemini.models().size());
            assertEquals("gemini-2.5-flash-image", gemini.models().get(0));
            assertEquals("gemini-2.5-pro", gemini.models().get(1));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void keepsVersionedBaseRoutesAndReadsAdvertisedTokenLimits() {
        assertEquals("https://gateway.example/proxy/v1/chat/completions?tenant=7",
                OpenAiChatCompletions.chatEndpoint("https://gateway.example/proxy/v1/?tenant=7"));
        assertEquals("https://gateway.example/special",
                OpenAiChatCompletions.chatEndpoint("https://gateway.example/special"));
        assertEquals("https://gateway.example/v1?tenant=7",
                ModelListClient.displayBaseUrl("https://gateway.example/v1/chat/completions?tenant=7"));
        assertEquals("", ModelListClient.imageApiKey("", "https://image.example/v1", "chat-key", "https://chat.example/v1"));
        assertEquals("chat-key", ModelListClient.imageApiKey("", "https://chat.example/v1", "chat-key", "https://chat.example/v1"));
        String response = "{\"data\":[{\"id\":\"chat\",\"context_length\":128000,"
                + "\"top_provider\":{\"max_completion_tokens\":16000}}],\"models\":["
                + "{\"name\":\"models/gemini\",\"inputTokenLimit\":1048576,\"outputTokenLimit\":8192},"
                + "{\"name\":\"models/unknown\",\"inputTokenLimit\":-1}]}";
        java.util.Map<String, ModelListClient.ModelLimits> limits = ModelListClient.parseLimits(response);
        assertEquals(128000, limits.get("chat").contextTokens());
        assertEquals(16000, limits.get("chat").outputTokens());
        assertEquals(1048576, limits.get("gemini").contextTokens());
        assertEquals(8192, limits.get("gemini").outputTokens());
        assertNull(limits.get("unknown"));
    }

    @Test
    void providesProtocolExampleUrls() {
        assertTrue(ModelListClient.exampleImageUrl(ImageGenProtocol.OPENAI_IMAGES).contains("/images/generations"));
        assertTrue(ModelListClient.exampleImageUrl(ImageGenProtocol.GEMINI_NATIVE).contains("generativelanguage.googleapis.com"));
        assertTrue(ModelListClient.exampleImageUrl(ImageGenProtocol.OPENAI_CHAT_IMAGE).contains("/chat/completions"));
    }
}
