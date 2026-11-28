package com.p2s;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class DiagnosticArchiveTest {
    @Test
    void masksSecretsAcrossJsonTextAndEntryNames() throws Exception {
        JsonObject config = P2SJson.parse("{\"apiKey\":\"configured-secret\",\"maxTokens\":4096,\"headers\":{\"Authorization\":\"Bearer other-secret\"}}\n").getAsJsonObject();
        DiagnosticArchive archive = new DiagnosticArchive(config, "active-secret");
        com.google.gson.JsonElement snapshot = P2SJson.parse("{\"content\":\"password=from-user, configured-secret other-secret active-secret\",\"quoted\":\"He said \\\"abc\\\"\"}\n");
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (java.util.zip.ZipOutputStream zip = new ZipOutputStream(bytes)) {
            archive.writeJson(zip, "config.json", config);
            archive.writeJson(zip, "session.json", snapshot);
            archive.writeText(zip, "workspace/staged/configured-secret.toml", "x-api-key: extra\nBearer another");
            assertThrows(IOException.class, () -> archive.writeText(zip, "workspace/../bad.toml", ""));
        }
        try (java.util.zip.ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            assertEquals("config.json", zip.getNextEntry().getName());
            com.google.gson.JsonObject safe = P2SJson.parse(new String(P2SBackport.readAllBytes(zip), StandardCharsets.UTF_8)).getAsJsonObject();
            assertEquals("***", safe.get("apiKey").getAsString());
            assertEquals(4096, safe.get("maxTokens").getAsInt());
            assertEquals("***", safe.get("headers").getAsString());
            assertEquals("session.json", zip.getNextEntry().getName());
            com.google.gson.JsonObject json = P2SJson.parse(new String(P2SBackport.readAllBytes(zip), StandardCharsets.UTF_8)).getAsJsonObject();
            assertEquals("password=***, *** *** ***", json.get("content").getAsString());
            assertEquals("He said \"abc\"", json.get("quoted").getAsString());
            assertEquals("workspace/staged/_redacted_.toml", zip.getNextEntry().getName());
            assertEquals("x-api-key: ***\nBearer ***", new String(P2SBackport.readAllBytes(zip), StandardCharsets.UTF_8));
        }
    }

    @Test
    void redactsConfiguredProviderCredentialsAndInlineLogHeaders() {
        JsonObject config = P2SJson.parse("{\"llm\":{\"headers\":{\"X-Proxy-Custom\":\"opaque-proxy-value\"},\"providerOptions\":{\n"
                + "\"accessKeyId\":\"access-example\",\"secretAccessKey\":\"secret-example\",\"sessionToken\":\"session-example\"}}}\n").getAsJsonObject();
        DiagnosticArchive archive = new DiagnosticArchive(config, "");
        String safe = archive.clean(config).toString() + archive.clean(
                "opaque-proxy-value access-example secret-example session-example\n"
                + "[INFO] Cookie: SID=first-private; sessionid=second-private\n"
                + "[DEBUG] headers: {\n  \"X-Account\": \"unknown-private}value\"\n} status 200");
        for (String value : new String[]{"opaque-proxy-value","access-example","secret-example","session-example",
                "first-private","second-private","unknown-private"}) {
            assertFalse(safe.contains(value), safe);
        }
        assertTrue(safe.contains("status 200"));
        assertEquals("trace password=***", archive.clean("trace password=\"" + P2SBackport.repeat("z", 60_000) + "\""));
    }

    @Test
    void removesArbitraryNestedHeaderValuesFromBothSessionEntriesAndKeepsVisibleErrors() throws Exception {
        JsonObject snapshot = P2SJson.parse("{\"llmHistory\":[{\"role\":\"assistant\",\"tool_calls\":[{\"id\":\"a\",\"function\":{\"name\":\"read\"}}]},\n"
                + " {\"role\":\"assistant\",\"p2sRawAssistant\":{\"errorMessage\":\"upstream stream interrupted\"}}],\n"
                + " \"chatLog\":[{\"role\":\"assistant\",\"text\":\"HTTP 400 temperature setting rejected\",\"detail\":\"\"}]}\n").getAsJsonObject();
        JsonObject fn = snapshot.getAsJsonArray("llmHistory").get(0).getAsJsonObject()
                .getAsJsonArray("tool_calls").get(0).getAsJsonObject().getAsJsonObject("function");
        fn.addProperty("arguments", "{\"headers\":{\"Unusual-Header\":\"nested-opaque\"},\"limit\":7}");
        DiagnosticArchive archive = new DiagnosticArchive(new JsonObject(), "");
        java.io.ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (java.util.zip.ZipOutputStream zip = new ZipOutputStream(bytes)) {
            archive.writeSession(zip, snapshot);
        }
        try (java.util.zip.ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            for (String name : new String[]{"session.json","transcript.md"}) {
                assertEquals(name, zip.getNextEntry().getName());
                String content = new String(P2SBackport.readAllBytes(zip), StandardCharsets.UTF_8);
                assertFalse(content.contains("nested-opaque"));
                assertTrue(content.contains("HTTP 400 temperature setting rejected"));
                assertTrue(content.contains("upstream stream interrupted"));
                assertTrue(content.contains("limit"));
                assertFalse(content.contains("not executed"));
            }
        }
    }

    @Test
    void filtersLogAndIncludesOnlyRelatedContinuationLines(@TempDir Path dir) throws Exception {
        Path log = dir.resolve("latest.log");
        P2SBackport.writeString(log, "[Render/INFO] unrelated\n\tat uninteresting\n[x/ERROR] failure\n"
                + "\tat caller\n[Render/INFO] unrelated\n[x/INFO] (prompt2structure) compacted\n");
        String result = DiagnosticArchive.logExcerpt(log);
        assertTrue(result.contains("failure\n\tat caller"));
        assertTrue(result.contains("compacted"));
        assertFalse(result.contains("unrelated"));
        assertFalse(result.contains("uninteresting"));
    }

    @Test
    void transcriptIncludesToolArgumentsResultsAndClientErrors() {
        JsonObject session = P2SJson.parse("{\"llmHistory\":[{\"role\":\"user\",\"content\":\"build\"},{\"role\":\"assistant\",\"tool_calls\":[\n"
                + "    {\"id\":\"a\",\"function\":{\"name\":\"read\",\"arguments\":\"house.toml\"}}]},\n"
                + "    {\"role\":\"tool\",\"tool_call_id\":\"a\",\"content\":\"file contents\"}],\n"
                + " \"chatLog\":[{\"role\":\"system\",\"text\":\"request failed\",\"detail\":\"timeout\"}]}\n").getAsJsonObject();
        String text = DiagnosticArchive.transcript(session);
        for (String s : new String[]{"build","read (a)","house.toml","file contents","request failed","timeout"}) {
            assertTrue(text.contains(s), s);
        }
    }
}
