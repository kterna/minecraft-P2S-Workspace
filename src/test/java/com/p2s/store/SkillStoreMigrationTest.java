package com.p2s.store;

import com.p2s.P2SBackport;
import com.p2s.WorkspaceTomlCodec;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

class SkillStoreMigrationTest {
    private static final Pattern TOML_FENCE = Pattern.compile("```toml\\R(.*?)\\R```", Pattern.DOTALL);

    @Test
    void legacyHashesRefreshOldDefaultsWithoutOverwritingPlayerEdits(@TempDir Path tempDir) throws Exception {
        Map<String, Set<String>> legacyHashes = SkillStore.loadLegacyTemplateHashes();
        assertFalse(legacyHashes.isEmpty(), "Expected legacy skill hash manifest on classpath");
        assertTrue(legacyHashes.containsKey("default-builder/SKILL.md"));
        assertTrue(legacyHashes.containsKey("component-library/subdocs/roof-gable.md"));

        Path missing = tempDir.resolve("missing.md");
        assertTrue(SkillStore.shouldOverwriteWithDefaultTemplate("default-builder/SKILL.md", missing, legacyHashes));

        String oldContent = "---\n"
                + "name: \"双坡屋顶\"\n"
                + "description: \"通过分层线与面近似实现双坡屋顶。\"\n"
                + "---\n\n"
                + "# 双坡屋顶\n\n"
                + "以下示例均为可直接写入 `patch_toml` 的 `[[operation]]` 片段。\n";
        // Simulate unmodified legacy file using an actual recorded legacy hash.
        String fakeHash = SkillStore.normalizedTemplateSha256(oldContent);
        Map<String, Set<String>> testManifest = P2SBackport.mapOf("component-library/subdocs/roof-gable.md", P2SBackport.setOf(fakeHash));
        Path unmodified = tempDir.resolve("roof-gable.md");
        Files.write(unmodified, (oldContent + "\r\n").getBytes(StandardCharsets.UTF_8));
        assertTrue(SkillStore.shouldOverwriteWithDefaultTemplate("component-library/subdocs/roof-gable.md", unmodified, testManifest));

        Path playerEdited = tempDir.resolve("roof-gable-custom.md");
        Files.write(playerEdited, (oldContent + "\n<!-- player custom note -->\n").getBytes(StandardCharsets.UTF_8));
        assertFalse(SkillStore.shouldOverwriteWithDefaultTemplate("component-library/subdocs/roof-gable.md", playerEdited, testManifest));
    }

    @Test
    void allBundledSkillTomlSnippetsParseCleanlyAsWorkspaceParts() throws Exception {
        Map<String, Set<String>> legacyHashes = SkillStore.loadLegacyTemplateHashes();
        int parsedSnippets = 0;
        for (String key : legacyHashes.keySet()) {
            try (InputStream in = getClass().getResourceAsStream("/p2s_default_skills/" + key)) {
                assertNotNull(in, "Missing bundled skill resource: " + key);
                String md = new String(P2SBackport.readAllBytes(in), StandardCharsets.UTF_8);
                assertFalse(md.contains("patch_toml"), "Legacy patch_toml reference in " + key);
                assertFalse(md.contains("[[operation"), "Legacy [[operation]] reference in " + key);
                if (!key.equals("subagent-orchestrator/SKILL.md")) {
                    assertFalse(md.contains("read_subdoc"), "Legacy read_subdoc reference in " + key);
                    assertFalse(md.contains("read_skill"), "Legacy read_skill reference in " + key);
                    assertFalse(md.contains("list_skills"), "Legacy list_skills reference in " + key);
                }
                Matcher matcher = TOML_FENCE.matcher(md);
                while (matcher.find()) {
                    String snippet = matcher.group(1);
                    String fullDoc = "format_version = 1\n\n[workspace]\nname = \"sample\"\ntype = \"manual\"\n\n" + snippet + "\n";
                    WorkspaceTomlCodec.WorkspaceTomlDocument parsed = WorkspaceTomlCodec.parse(fullDoc);
                    assertNotNull(parsed);
                    assertFalse(parsed.parts.isEmpty(), "Expected [[part]] entries in " + key);
                    parsedSnippets++;
                }
            }
        }
        assertTrue(parsedSnippets >= 150, "Expected >=150 parsed v2 TOML snippets, got " + parsedSnippets);
        assertFalse(SkillStore.isSafeSkillId("../escape"));
        assertFalse(SkillStore.isSafeSkillId("../../p2s_client"));
        assertFalse(SkillStore.isSafeSkillId("a/b"));
        assertFalse(SkillStore.isSafeSkillId("a\\b"));
        assertFalse(SkillStore.isSafeSkillId(".."));
        assertTrue(SkillStore.isSafeSkillId("default-builder"));
    }
}
