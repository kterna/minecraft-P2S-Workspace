package com.p2s.store;

import com.p2s.P2SBackport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class SkillStoreKnowledgeTest {
    @TempDir
    Path tempDir;

    @AfterEach
    void reset() {
        SkillStore.setRootForTests(null);
    }

    private Path skillsDir() {
        return tempDir.resolve("skills");
    }

    private static String read(Path file) throws Exception {
        return new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
    }

    private static Set<String> skillIds() {
        return SkillStore.listSkills().stream().map(SkillStore.SkillMeta::id).collect(Collectors.toSet());
    }

    private static Set<String> subdocPaths(String id) {
        return SkillStore.listSubdocs(id).stream().map(SkillStore.SubdocMeta::path).collect(Collectors.toSet());
    }

    @Test
    void legacyHashesNeverContainTheCurrentTemplateHash() throws Exception {
        Map<String, Set<String>> legacy = SkillStore.loadLegacyTemplateHashes();
        Map<String, String> templates = SkillStore.defaultTemplateResources();
        assertFalse(templates.isEmpty());
        for (Map.Entry<String, String> entry : templates.entrySet()) {
            try (InputStream in = SkillStore.class.getResourceAsStream(entry.getValue())) {
                assertNotNull(in, "Missing template resource " + entry.getValue());
                String text = new String(P2SBackport.readAllBytes(in), StandardCharsets.UTF_8);
                String current = SkillStore.normalizedTemplateSha256(text);
                Set<String> old = legacy.get(entry.getKey());
                assertTrue(old == null || !old.contains(current),
                        "Legacy hashes for " + entry.getKey() + " include the current template hash; it would be rewritten on every bootstrap");
            }
        }
    }

    @Test
    void deletedDefaultsStayHiddenAcrossBootstrapUntilRestored() throws Exception {
        SkillStore.setRootForTests(tempDir);
        assertTrue(skillIds().contains("size-planner"));
        assertTrue(SkillStore.isDefaultSkill("size-planner"));
        assertFalse(SkillStore.isDefaultSkill("mc-mechanics"));
        assertTrue(SkillStore.isDefaultSubdoc("size-planner", "subdocs/floor-height.md"));
        assertTrue(SkillStore.isDefaultSubdoc("size-planner", "skills/size-planner/subdocs/floor-height.md"));
        assertFalse(SkillStore.isDefaultSubdoc("size-planner", "SKILL.md"));
        assertFalse(SkillStore.isDefaultSubdoc("size-planner", "subdocs/custom.md"));

        long r0 = SkillStore.revision();
        assertTrue(SkillStore.deleteSubdoc("size-planner", "subdocs/floor-height.md"));
        assertTrue(SkillStore.revision() > r0);
        assertTrue(SkillStore.deleteSkill("style-knowledge"));
        assertTrue(Files.exists(tempDir.resolve("hidden_defaults.json")));

        // A fresh JVM-style bootstrap must not resurrect them.
        SkillStore.setRootForTests(tempDir);
        assertFalse(skillIds().contains("style-knowledge"));
        assertFalse(subdocPaths("size-planner").contains("subdocs/floor-height.md"));
        assertTrue(subdocPaths("size-planner").contains("subdocs/zoning-grids.md"));

        int restored = SkillStore.restoreDefaults();
        assertTrue(restored >= 2, "restored " + restored);
        assertTrue(skillIds().contains("style-knowledge"));
        assertTrue(subdocPaths("size-planner").contains("subdocs/floor-height.md"));
        assertFalse(Files.exists(tempDir.resolve("hidden_defaults.json")));
        assertEquals(0, SkillStore.restoreDefaults());
    }

    @Test
    void bootstrapDoesNotRewriteCurrentTemplatesOrPlayerEdits() throws Exception {
        SkillStore.setRootForTests(tempDir);
        SkillStore.listSkills();
        Path file = skillsDir().resolve("size-planner/subdocs/floor-height.md");
        String edited = read(file) + "\n<!-- player note -->\n";
        Files.write(file, edited.getBytes(StandardCharsets.UTF_8));
        SkillStore.setRootForTests(tempDir);
        long before = SkillStore.revision();
        SkillStore.listSkills();
        assertEquals(edited, read(file));
        assertEquals(before, SkillStore.revision(), "Re-bootstrap over current templates must not rewrite any file");
    }

    @Test
    void agentSubdocPathMustStayUnderSubdocs() {
        SkillStore.setRootForTests(tempDir);
        SkillStore.AgentSubdocWriteResult escape = SkillStore.upsertSubdocFromAgent(
                "component-library", "subdocs/../notes.md", "", "", "content", true, "", "");
        assertFalse(escape.ok());
        assertFalse(Files.exists(skillsDir().resolve("component-library/notes.md")));

        SkillStore.AgentSubdocWriteResult skillMd = SkillStore.upsertSubdocFromAgent(
                "component-library", "subdocs/../SKILL.md", "", "", "content", false, "", "");
        assertFalse(skillMd.ok());

        SkillStore.AgentSubdocWriteResult prefixed = SkillStore.upsertSubdocFromAgent(
                "component-library", "skills/component-library/subdocs/roof-notes.md", "Roof notes", "", "- rule", true, "", "");
        assertTrue(prefixed.ok(), prefixed.error());
        assertEquals("subdocs/roof-notes.md", prefixed.relativePath());
    }

    @Test
    void replaceIsRejectedOnDefaultSubdocsButAppendWorks() throws Exception {
        SkillStore.setRootForTests(tempDir);
        Path file = skillsDir().resolve("component-library/subdocs/roof-gable.md");
        SkillStore.listSkills();
        String original = read(file);

        SkillStore.AgentSubdocWriteResult replace = SkillStore.upsertSubdocFromAgent(
                "component-library", "subdocs/roof-gable.md", "", "", "overwrite", false, "", "");
        assertFalse(replace.ok());
        assertTrue(replace.error().contains("append"), replace.error());
        assertEquals(original, read(file));

        SkillStore.AgentSubdocWriteResult append = SkillStore.upsertSubdocFromAgent(
                "component-library", "subdocs/roof-gable.md", "", "",
                "---\nname: \"Injected\"\ndescription: \"x\"\n---\n\n- Stair facing points down-slope.", true, "", "");
        assertTrue(append.ok(), append.error());
        String after = read(file);
        assertTrue(after.startsWith(original.replace("\r\n", "\n").trim()) || after.contains("- Stair facing points down-slope."));
        assertTrue(after.trim().endsWith("- Stair facing points down-slope."));
        assertFalse(after.contains("Injected"), "Frontmatter of appended content must be stripped");
    }

    @Test
    void appendUnchangedRequiresWholeBlockMatch() throws Exception {
        SkillStore.setRootForTests(tempDir);
        SkillStore.AgentSubdocWriteResult first = SkillStore.upsertSubdocFromAgent(
                "mc-mechanics", "subdocs/agriculture.md", "Farming", "Crop rules",
                "- Sugar cane needs sand or dirt next to water.", true, "MC mechanics", "Mechanics");
        assertTrue(first.ok(), first.error());
        assertTrue(first.createdSkill());

        SkillStore.AgentSubdocWriteResult shortWord = SkillStore.upsertSubdocFromAgent(
                "mc-mechanics", "subdocs/agriculture.md", "", "", "water", true, "", "");
        assertEquals("applied", shortWord.status(), "A substring of an existing line is new content");

        SkillStore.AgentSubdocWriteResult duplicate = SkillStore.upsertSubdocFromAgent(
                "mc-mechanics", "subdocs/agriculture.md", "", "", "- Sugar cane needs sand or dirt next to water.", true, "", "");
        assertEquals("unchanged", duplicate.status());
        SkillStore.AgentSubdocWriteResult tail = SkillStore.upsertSubdocFromAgent(
                "mc-mechanics", "subdocs/agriculture.md", "", "", "water", true, "", "");
        assertEquals("unchanged", tail.status());
    }

    @Test
    void replaceWithoutNameKeepsExistingFrontmatterLabels() throws Exception {
        SkillStore.setRootForTests(tempDir);
        assertTrue(SkillStore.upsertSubdocFromAgent("mc-mechanics", "subdocs/redstone.md", "红石机制", "红石元件规则",
                "- Repeaters delay 1-4 ticks.", true, "", "").ok());
        SkillStore.AgentSubdocWriteResult replaced = SkillStore.upsertSubdocFromAgent(
                "mc-mechanics", "subdocs/redstone.md", "", "", "- Comparators compare signal strength.", false, "", "");
        assertTrue(replaced.ok(), replaced.error());
        String text = read(skillsDir().resolve("mc-mechanics/subdocs/redstone.md"));
        assertTrue(text.contains("name: \"红石机制\""), text);
        assertTrue(text.contains("description: \"红石元件规则\""), text);
        assertFalse(text.contains("Repeaters"));
    }

    @Test
    void newSkillLabelsAreSingleLineAndErrorsLeaveNoOrphanSkill() throws Exception {
        SkillStore.setRootForTests(tempDir);
        StringBuilder huge = new StringBuilder();
        while (huge.length() < 40_000) {
            huge.append("- line of knowledge that is far too long for one subdoc\n");
        }
        SkillStore.AgentSubdocWriteResult tooBig = SkillStore.upsertSubdocFromAgent(
                "orphan-check", "subdocs/big.md", "", "", huge.toString(), true, "Orphan", "");
        assertFalse(tooBig.ok());
        assertFalse(Files.exists(skillsDir().resolve("orphan-check")));
        assertFalse(skillIds().contains("orphan-check"));

        SkillStore.AgentSubdocWriteResult created = SkillStore.upsertSubdocFromAgent(
                "multi-line", "subdocs/a.md", "", "", "- rule", true, "Name\nname: injected", "Desc\r\nline two");
        assertTrue(created.ok(), created.error());
        SkillStore.SkillDocument doc = SkillStore.readSkill("multi-line");
        assertNotNull(doc);
        assertEquals("Name name: injected", doc.meta().name());
        assertEquals("Desc line two", doc.meta().description());
    }

    @Test
    void frontmatterIsParsedDespiteUtf8Bom() throws Exception {
        SkillStore.setRootForTests(tempDir);
        Path dir = skillsDir().resolve("bom-skill");
        Files.createDirectories(dir);
        Files.write(dir.resolve("SKILL.md"),
                ("\uFEFF---\nname: \"BOM Skill\"\ndescription: \"With BOM\"\n---\n\n# Body\n").getBytes(StandardCharsets.UTF_8));
        SkillStore.SkillDocument doc = SkillStore.readSkill("bom-skill");
        assertNotNull(doc);
        assertEquals("BOM Skill", doc.meta().name());
        assertEquals("With BOM", doc.meta().description());
    }

    @Test
    void defaultIndexCoversEveryBundledDocAndOnlyPointsAtExistingDocs() {
        SkillStore.setRootForTests(tempDir);
        String index = SkillStore.readIndex();
        assertFalse(index.trim().isEmpty(), "INDEX.md is bootstrapped");
        int targets = 0;
        for (String line : index.split("\n")) {
            String target = SkillStore.indexLineTarget(line);
            if (target != null) {
                targets++;
                assertTrue(SkillStore.skillDocExists(target), "Index line points at a missing doc: " + line);
            }
        }
        int docs = 0;
        for (String key : SkillStore.defaultTemplateResources().keySet()) {
            if (SkillStore.isScriptSubdoc(key)) {
                assertFalse(SkillStore.indexMentions("skills/" + key), "Scripts are run, not indexed: " + key);
                continue;
            }
            docs++;
            assertTrue(SkillStore.indexMentions("skills/" + key), "Bundled doc has no index line: " + key);
        }
        assertEquals(docs, targets);
    }

    @Test
    void indexLinesAreAddedReplacedAndDeduplicated() throws Exception {
        SkillStore.setRootForTests(tempDir);
        SkillStore.saveIndex("# Skills 索引\n\n- old → skills/a/subdocs/x.md\n- dup → skills/a/subdocs/x.md\n");

        SkillStore.IndexUpdate updated = SkillStore.upsertIndexLine("skills/a/subdocs/x.md", "窗台放花盆");
        assertTrue(updated.ok(), updated.error());
        assertEquals("updated", updated.status());
        String text = SkillStore.readIndex();
        assertTrue(text.contains("- 窗台放花盆 → skills/a/subdocs/x.md"), text);
        assertFalse(text.contains("dup →"), "Duplicate lines for the same doc collapse into one");

        assertEquals("unchanged", SkillStore.upsertIndexLine("skills/a/subdocs/x.md", "- 窗台放花盆").status());

        SkillStore.IndexUpdate added = SkillStore.upsertIndexLine("skills/b/subdocs/y.md", "玻璃板连接 -> skills/old.md");
        assertEquals("added", added.status());
        assertEquals("- 玻璃板连接 → skills/b/subdocs/y.md", added.line());
        assertTrue(SkillStore.readIndex().endsWith("- 玻璃板连接 → skills/b/subdocs/y.md\n"));

        assertFalse(SkillStore.upsertIndexLine("skills/b/subdocs/y.md", "  ").ok());
        assertFalse(SkillStore.upsertIndexLine("workspace/main.toml", "x").ok());
        assertEquals("skills/a/subdocs/x.md", SkillStore.indexLineTarget("- 窗台 -> skills/a/subdocs/x.md"));
        assertNull(SkillStore.indexLineTarget("# heading"));
    }
}
