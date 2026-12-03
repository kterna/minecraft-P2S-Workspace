package com.p2s.store;

import com.p2s.P2SBackport;
import com.p2s.P2SMod;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public final class SkillStore {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Pattern FRONTMATTER_PATTERN = Pattern.compile("(?s)^---\\s*\\R(.*?)\\R---\\s*\\R?(.*)$");
    private static final String SKILL_FILE_NAME = "SKILL.md";
    private static final String ACTIVE_FILE_NAME = "active.json";
    private static final List<DefaultSkillTemplate> DEFAULT_SKILL_TEMPLATES = com.p2s.P2SBackport.listOf(new DefaultSkillTemplate("default-builder", com.p2s.P2SBackport.listOf(new TemplateFile("SKILL.md", "/p2s_default_skills/default-builder/SKILL.md"))), new DefaultSkillTemplate("size-planner", com.p2s.P2SBackport.listOf(new TemplateFile("SKILL.md", "/p2s_default_skills/size-planner/SKILL.md"), new TemplateFile("subdocs/footprint-presets.md", "/p2s_default_skills/size-planner/subdocs/footprint-presets.md"), new TemplateFile("subdocs/floor-height.md", "/p2s_default_skills/size-planner/subdocs/floor-height.md"), new TemplateFile("subdocs/proportion-rules.md", "/p2s_default_skills/size-planner/subdocs/proportion-rules.md"), new TemplateFile("subdocs/zoning-grids.md", "/p2s_default_skills/size-planner/subdocs/zoning-grids.md"), new TemplateFile("subdocs/scaling-and-fit.md", "/p2s_default_skills/size-planner/subdocs/scaling-and-fit.md"), new TemplateFile("subdocs/quick-size-recipes.md", "/p2s_default_skills/size-planner/subdocs/quick-size-recipes.md"))), new DefaultSkillTemplate("style-knowledge", com.p2s.P2SBackport.listOf(new TemplateFile("SKILL.md", "/p2s_default_skills/style-knowledge/SKILL.md"), new TemplateFile("subdocs/modern-minimalist.md", "/p2s_default_skills/style-knowledge/subdocs/modern-minimalist.md"), new TemplateFile("subdocs/modern-skyscraper.md", "/p2s_default_skills/style-knowledge/subdocs/modern-skyscraper.md"), new TemplateFile("subdocs/modern-eco.md", "/p2s_default_skills/style-knowledge/subdocs/modern-eco.md"), new TemplateFile("subdocs/medieval-castle.md", "/p2s_default_skills/style-knowledge/subdocs/medieval-castle.md"), new TemplateFile("subdocs/medieval-rustic.md", "/p2s_default_skills/style-knowledge/subdocs/medieval-rustic.md"), new TemplateFile("subdocs/medieval-gothic.md", "/p2s_default_skills/style-knowledge/subdocs/medieval-gothic.md"), new TemplateFile("subdocs/japanese-general.md", "/p2s_default_skills/style-knowledge/subdocs/japanese-general.md"), new TemplateFile("subdocs/japanese-shrine.md", "/p2s_default_skills/style-knowledge/subdocs/japanese-shrine.md"), new TemplateFile("subdocs/japanese-castle.md", "/p2s_default_skills/style-knowledge/subdocs/japanese-castle.md"), new TemplateFile("subdocs/japanese-vernacular.md", "/p2s_default_skills/style-knowledge/subdocs/japanese-vernacular.md"), new TemplateFile("subdocs/chinese-royal.md", "/p2s_default_skills/style-knowledge/subdocs/chinese-royal.md"), new TemplateFile("subdocs/chinese-garden.md", "/p2s_default_skills/style-knowledge/subdocs/chinese-garden.md"), new TemplateFile("subdocs/classical-roman.md", "/p2s_default_skills/style-knowledge/subdocs/classical-roman.md"), new TemplateFile("subdocs/nordic-viking.md", "/p2s_default_skills/style-knowledge/subdocs/nordic-viking.md"), new TemplateFile("subdocs/cyberpunk.md", "/p2s_default_skills/style-knowledge/subdocs/cyberpunk.md"), new TemplateFile("subdocs/steampunk-industrial.md", "/p2s_default_skills/style-knowledge/subdocs/steampunk-industrial.md"), new TemplateFile("subdocs/desert-egyptian.md", "/p2s_default_skills/style-knowledge/subdocs/desert-egyptian.md"), new TemplateFile("subdocs/rustic-farmhouse.md", "/p2s_default_skills/style-knowledge/subdocs/rustic-farmhouse.md"), new TemplateFile("subdocs/gothic-noir.md", "/p2s_default_skills/style-knowledge/subdocs/gothic-noir.md"), new TemplateFile("subdocs/fantasy-floating.md", "/p2s_default_skills/style-knowledge/subdocs/fantasy-floating.md"), new TemplateFile("subdocs/fantasy-magic.md", "/p2s_default_skills/style-knowledge/subdocs/fantasy-magic.md"), new TemplateFile("subdocs/fantasy-nature.md", "/p2s_default_skills/style-knowledge/subdocs/fantasy-nature.md"), new TemplateFile("subdocs/underwater-atlantis.md", "/p2s_default_skills/style-knowledge/subdocs/underwater-atlantis.md"), new TemplateFile("subdocs/type-landscape.md", "/p2s_default_skills/style-knowledge/subdocs/type-landscape.md"), new TemplateFile("subdocs/type-statue.md", "/p2s_default_skills/style-knowledge/subdocs/type-statue.md"), new TemplateFile("subdocs/type-vehicle.md", "/p2s_default_skills/style-knowledge/subdocs/type-vehicle.md"))), new DefaultSkillTemplate("interior-furniture", com.p2s.P2SBackport.listOf(new TemplateFile("SKILL.md", "/p2s_default_skills/interior-furniture/SKILL.md"), new TemplateFile("subdocs/table.md", "/p2s_default_skills/interior-furniture/subdocs/table.md"), new TemplateFile("subdocs/chair.md", "/p2s_default_skills/interior-furniture/subdocs/chair.md"), new TemplateFile("subdocs/bed.md", "/p2s_default_skills/interior-furniture/subdocs/bed.md"), new TemplateFile("subdocs/sofa.md", "/p2s_default_skills/interior-furniture/subdocs/sofa.md"), new TemplateFile("subdocs/storage.md", "/p2s_default_skills/interior-furniture/subdocs/storage.md"), new TemplateFile("subdocs/kitchen.md", "/p2s_default_skills/interior-furniture/subdocs/kitchen.md"), new TemplateFile("subdocs/bathroom.md", "/p2s_default_skills/interior-furniture/subdocs/bathroom.md"), new TemplateFile("subdocs/lighting.md", "/p2s_default_skills/interior-furniture/subdocs/lighting.md"), new TemplateFile("subdocs/outdoor.md", "/p2s_default_skills/interior-furniture/subdocs/outdoor.md"))), new DefaultSkillTemplate("component-library", com.p2s.P2SBackport.listOf(new TemplateFile("SKILL.md", "/p2s_default_skills/component-library/SKILL.md"), new TemplateFile("subdocs/box-modes.md", "/p2s_default_skills/component-library/subdocs/box-modes.md"), new TemplateFile("subdocs/plane-modes.md", "/p2s_default_skills/component-library/subdocs/plane-modes.md"), new TemplateFile("subdocs/line-and-points.md", "/p2s_default_skills/component-library/subdocs/line-and-points.md"), new TemplateFile("subdocs/hollow-frame.md", "/p2s_default_skills/component-library/subdocs/hollow-frame.md"), new TemplateFile("subdocs/solid-frame.md", "/p2s_default_skills/component-library/subdocs/solid-frame.md"), new TemplateFile("subdocs/window-module.md", "/p2s_default_skills/component-library/subdocs/window-module.md"), new TemplateFile("subdocs/door-module.md", "/p2s_default_skills/component-library/subdocs/door-module.md"), new TemplateFile("subdocs/roof-gable.md", "/p2s_default_skills/component-library/subdocs/roof-gable.md"), new TemplateFile("subdocs/roof-hip.md", "/p2s_default_skills/component-library/subdocs/roof-hip.md"), new TemplateFile("subdocs/stairs-spiral.md", "/p2s_default_skills/component-library/subdocs/stairs-spiral.md"), new TemplateFile("subdocs/geometry-cylinder.md", "/p2s_default_skills/component-library/subdocs/geometry-cylinder.md"), new TemplateFile("subdocs/geometry-sphere.md", "/p2s_default_skills/component-library/subdocs/geometry-sphere.md"), new TemplateFile("subdocs/geometry-pyramid.md", "/p2s_default_skills/component-library/subdocs/geometry-pyramid.md"), new TemplateFile("subdocs/geometry-polygon.md", "/p2s_default_skills/component-library/subdocs/geometry-polygon.md"), new TemplateFile("subdocs/geometry-torus.md", "/p2s_default_skills/component-library/subdocs/geometry-torus.md"), new TemplateFile("subdocs/curve-bezier.md", "/p2s_default_skills/component-library/subdocs/curve-bezier.md"), new TemplateFile("subdocs/scatter-patterns.md", "/p2s_default_skills/component-library/subdocs/scatter-patterns.md"), new TemplateFile("subdocs/geometry-ellipsoid.md", "/p2s_default_skills/component-library/subdocs/geometry-ellipsoid.md"), new TemplateFile("subdocs/hanging-decor.md", "/p2s_default_skills/component-library/subdocs/hanging-decor.md"), new TemplateFile("subdocs/roof-poly.md", "/p2s_default_skills/component-library/subdocs/roof-poly.md"))), new DefaultSkillTemplate("subagent-orchestrator", com.p2s.P2SBackport.listOf(new TemplateFile("SKILL.md", "/p2s_default_skills/subagent-orchestrator/SKILL.md"))));
    // Client-global root, resolved lazily so pure unit tests don't require FabricLoader at class init.
    private static Path cachedRoot;
    private static Path cachedSkillsRoot;

    private SkillStore() {
    }

    public static synchronized List<SkillMeta> listSkills() {
        ensureBootstrap();
        Path root = skillsRoot();
        List<SkillMeta> result = new ArrayList<>();
        try (Stream<Path> stream = Files.list(root)) {
            for (Path dir : stream
                    .filter(Files::isDirectory)
                    .filter(path -> !path.getFileName().toString().startsWith("."))
                    .collect(Collectors.toList())) {
                SkillDocument doc = readSkillInternal(dir.getFileName().toString(), false);
                if (doc != null) {
                    result.add(doc.meta());
                }
            }
        } catch (Exception e) {
            P2SMod.LOGGER.warn("Failed listing skills in {}: {}", root, e.getMessage());
        }
        result.sort(Comparator.comparing(SkillMeta::id));
        return result;
    }

    public static synchronized SkillDocument readSkill(String id) {
        if (id == null || com.p2s.P2SBackport.isBlank(id)) {
            return null;
        }
        return readSkillInternal(id.trim(), true);
    }

    public static synchronized List<SubdocMeta> listSubdocs(String id) {
        ensureBootstrap();
        if (id == null || com.p2s.P2SBackport.isBlank(id)) {
            return com.p2s.P2SBackport.listOf();
        }
        String skillId = id.trim();
        if (!existsSkill(skillId)) {
            return com.p2s.P2SBackport.listOf();
        }
        Path root = skillDir(skillId);
        List<SubdocMeta> result = new ArrayList<>();
        try (Stream<Path> stream = Files.walk(root)) {
            for (Path file : stream.filter(Files::isRegularFile).collect(Collectors.toList())) {
                String rel = normalizeRelativePath(root, file);
                if (!isSubdocPath(rel)) {
                    continue;
                }
                long updatedAt = Files.getLastModifiedTime(file).toMillis();
                result.add(new SubdocMeta(skillId, rel, updatedAt));
            }
        } catch (Exception e) {
            P2SMod.LOGGER.warn("Failed listing subdocs for skill {}: {}", skillId, e.getMessage());
            return com.p2s.P2SBackport.listOf();
        }
        result.sort(Comparator.comparing(SubdocMeta::path));
        return result;
    }

    public static synchronized SubdocDocument readSubdoc(String id, String path) {
        ensureBootstrap();
        if (id == null || com.p2s.P2SBackport.isBlank(id) || path == null || com.p2s.P2SBackport.isBlank(path)) {
            return null;
        }
        String skillId = id.trim();
        if (!existsSkill(skillId)) {
            return null;
        }
        Path root = skillDir(skillId);
        Path resolved = resolveSubdocPath(root, path);
        if (resolved == null || !Files.exists(resolved) || !Files.isRegularFile(resolved)) {
            return null;
        }
        String rel = normalizeRelativePath(root, resolved);
        if (!isSubdocPath(rel)) {
            return null;
        }
        try {
            String body = com.p2s.P2SBackport.readString(resolved);
            long updatedAt = Files.getLastModifiedTime(resolved).toMillis();
            return new SubdocDocument(skillId, rel, body, updatedAt);
        } catch (Exception e) {
            P2SMod.LOGGER.warn("Failed reading subdoc {} for skill {}: {}", path, skillId, e.getMessage());
            return null;
        }
    }

    public static synchronized SubdocDocument saveSubdoc(String id, String path, String body) {
        ensureBootstrap();
        if (P2SBackport.isBlank(id) || P2SBackport.isBlank(path)) {
            return null;
        }
        String skillId = id.trim();
        if (!existsSkill(skillId)) {
            return null;
        }
        String normalizedPath = normalizeSubdocWritePath(path);
        if (normalizedPath == null) {
            return null;
        }
        Path root = skillDir(skillId);
        Path resolved = resolveSubdocPath(root, normalizedPath);
        if (resolved == null) {
            return null;
        }
        String rel = normalizeRelativePath(root, resolved);
        if (!isSubdocPath(rel)) {
            return null;
        }
        try {
            ensureDir(resolved.getParent());
            String content = body == null ? "" : body.replace("\r\n", "\n");
            if (!content.endsWith("\n")) {
                content = content + "\n";
            }
            writeFileAtomic(resolved, content);
            long updatedAt = Files.getLastModifiedTime(resolved).toMillis();
            return new SubdocDocument(skillId, rel, content, updatedAt);
        } catch (Exception e) {
            P2SMod.LOGGER.warn("Failed saving subdoc {} for skill {}: {}", path, skillId, e.getMessage());
            return null;
        }
    }

    public static final class AgentSubdocWriteResult {
        private final boolean ok;
        private final String status; // applied | unchanged | error
        private final String skillId;
        private final String relativePath;
        private final boolean createdSkill;
        private final int sizeChars;
        private final String error;

        public AgentSubdocWriteResult(
                boolean ok, String status, String skillId, String relativePath,
                boolean createdSkill, int sizeChars, String error
        ) {
            this.ok = ok;
            this.status = status == null ? "" : status;
            this.skillId = skillId == null ? "" : skillId;
            this.relativePath = relativePath == null ? "" : relativePath;
            this.createdSkill = createdSkill;
            this.sizeChars = Math.max(0, sizeChars);
            this.error = error == null ? "" : error;
        }

        public boolean ok() { return ok; }
        public String status() { return status; }
        public String skillId() { return skillId; }
        public String relativePath() { return relativePath; }
        public boolean createdSkill() { return createdSkill; }
        public int sizeChars() { return sizeChars; }
        public String error() { return error; }
    }

    private static final Pattern SAFE_SKILL_ID = Pattern.compile("^[a-z0-9][a-z0-9_-]{0,47}$");
    private static final int MAX_AGENT_SUBDOC_CHARS = 32_768;

    /**
     * Controlled write entry for the main agent to create or update a topic subdoc
     * under {@code skills/<skillId>/subdocs/<topic>.md} following Skills frontmatter rules.
     */
    public static synchronized AgentSubdocWriteResult upsertSubdocFromAgent(
            String rawSkillId,
            String rawSubdocPath,
            String title,
            String description,
            String rawContent,
            boolean append,
            String skillName,
            String skillDescription
    ) {
        ensureBootstrap();
        String skillId = rawSkillId == null ? "" : rawSkillId.trim().toLowerCase(Locale.ROOT);
        if (!SAFE_SKILL_ID.matcher(skillId).matches()) {
            return new AgentSubdocWriteResult(false, "error", skillId, "", false, 0,
                    "Invalid skill_id (use lowercase letters, digits, '-' or '_')");
        }
        String contentBody = rawContent == null ? "" : rawContent.replace("\r\n", "\n").replace('\r', '\n').trim();
        if (P2SBackport.isBlank(contentBody)) {
            return new AgentSubdocWriteResult(false, "error", skillId, "", false, 0, "Subdoc content must not be empty");
        }
        String normalizedPath = normalizeSubdocWritePath(rawSubdocPath);
        if (normalizedPath == null || !normalizedPath.startsWith("subdocs/")) {
            return new AgentSubdocWriteResult(false, "error", skillId, "", false, 0,
                    "Subdoc path must resolve under subdocs/<topic>.md");
        }

        boolean createdSkill = false;
        if (!existsSkill(skillId)) {
            Path dir = skillDir(skillId);
            ensureDir(dir);
            String finalSkillName = normalizeLabel(skillName, skillId);
            String finalSkillDesc = normalizeLabel(skillDescription, "Custom Minecraft knowledge skill");
            String initialBody = "# " + finalSkillName + "\n\n"
                    + "## Usage\n"
                    + "- Query topic subdocs under `subdocs/` via `ls`, `find`, `grep`, and `read` before applying rules.\n";
            writeSkillFile(dir.resolve(SKILL_FILE_NAME), finalSkillName, finalSkillDesc, initialBody);
            createdSkill = true;
        }

        Path root = skillDir(skillId);
        Path resolved = resolveSubdocPath(root, normalizedPath);
        if (resolved == null) {
            return new AgentSubdocWriteResult(false, "error", skillId, normalizedPath, createdSkill, 0,
                    "Invalid subdoc path outside skill directory");
        }
        String rel = normalizeRelativePath(root, resolved);
        if (!isSubdocPath(rel)) {
            return new AgentSubdocWriteResult(false, "error", skillId, rel, createdSkill, 0,
                    "Target must be a .md subdoc (cannot overwrite SKILL.md)");
        }
        try {
            Path realRoot = root.toRealPath();
            ensureDir(resolved.getParent());
            Path realParent = resolved.getParent().toRealPath();
            if (!realParent.startsWith(realRoot)) {
                return new AgentSubdocWriteResult(false, "error", skillId, rel, createdSkill, 0,
                        "Subdoc path escapes skill root via symlink");
            }
            String existing = Files.isRegularFile(resolved)
                    ? P2SBackport.readString(resolved).replace("\r\n", "\n")
                    : "";
            String finalText;
            if (append && !P2SBackport.isBlank(existing)) {
                if (existing.contains(contentBody)) {
                    return new AgentSubdocWriteResult(true, "unchanged", skillId, rel, createdSkill, existing.length(), "");
                }
                String base = existing.endsWith("\n") ? existing : (existing + "\n");
                if (!base.endsWith("\n\n")) {
                    base = base + "\n";
                }
                finalText = base + contentBody + "\n";
            } else {
                finalText = formatSubdocWithFrontmatter(title, description, rel, contentBody);
                if (finalText.equals(existing)) {
                    return new AgentSubdocWriteResult(true, "unchanged", skillId, rel, createdSkill, existing.length(), "");
                }
            }
            if (finalText.length() > MAX_AGENT_SUBDOC_CHARS) {
                return new AgentSubdocWriteResult(false, "error", skillId, rel, createdSkill, finalText.length(),
                        "Subdoc exceeds 32768 character limit; split into separate topic subdocs");
            }
            writeFileAtomic(resolved, finalText);
            return new AgentSubdocWriteResult(true, "applied", skillId, rel, createdSkill, finalText.length(), "");
        } catch (Exception e) {
            P2SMod.LOGGER.warn("Failed agent upsert subdoc {} for skill {}: {}", rel, skillId, e.getMessage());
            return new AgentSubdocWriteResult(false, "error", skillId, rel, createdSkill, 0, e.getMessage());
        }
    }

    private static String formatSubdocWithFrontmatter(String title, String description, String relPath, String body) {
        if (FRONTMATTER_PATTERN.matcher(body).matches()) {
            return body.endsWith("\n") ? body : (body + "\n");
        }
        String fallbackName = relPath.substring(relPath.lastIndexOf('/') + 1);
        if (fallbackName.endsWith(".md")) {
            fallbackName = fallbackName.substring(0, fallbackName.length() - 3);
        }
        String finalTitle = normalizeLabel(title, fallbackName);
        String finalDesc = normalizeLabel(description, finalTitle);
        StringBuilder sb = new StringBuilder();
        sb.append("---\n");
        sb.append("name: ").append(yamlQuote(finalTitle)).append('\n');
        sb.append("description: ").append(yamlQuote(finalDesc)).append('\n');
        sb.append("---\n\n");
        if (!body.startsWith("#")) {
            sb.append("# ").append(finalTitle).append("\n\n");
        }
        sb.append(body);
        if (!body.endsWith("\n")) {
            sb.append('\n');
        }
        return sb.toString();
    }

    private static String yamlQuote(String raw) {
        String s = raw == null ? "" : raw.replace("\r", " ").replace("\n", " ").trim();
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    private static void writeFileAtomic(Path target, String content) throws Exception {
        ensureDir(target.getParent());
        Path tmp = target.resolveSibling(target.getFileName().toString() + ".tmp");
        try {
            P2SBackport.writeString(tmp, content);
            try {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (Exception atomicFallback) {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (Exception e) {
            try {
                Files.deleteIfExists(tmp);
            } catch (Exception ignored) {
            }
            throw e;
        }
    }

    public static synchronized boolean deleteSubdoc(String id, String path) {
        ensureBootstrap();
        if (P2SBackport.isBlank(id) || P2SBackport.isBlank(path)) {
            return false;
        }
        String skillId = id.trim();
        if (!existsSkill(skillId)) {
            return false;
        }
        Path root = skillDir(skillId);
        Path resolved = resolveSubdocPath(root, path);
        if (resolved == null || !Files.exists(resolved) || !Files.isRegularFile(resolved)) {
            return false;
        }
        String rel = normalizeRelativePath(root, resolved);
        if (!isSubdocPath(rel)) {
            return false;
        }
        try {
            return Files.deleteIfExists(resolved);
        } catch (Exception e) {
            P2SMod.LOGGER.warn("Failed deleting subdoc {} for skill {}: {}", path, skillId, e.getMessage());
            return false;
        }
    }

    private static String normalizeSubdocWritePath(String rawPath) {
        if (rawPath == null) {
            return null;
        }
        String cleaned = rawPath.trim().replace('\\', '/');
        while (cleaned.startsWith("/")) {
            cleaned = cleaned.substring(1);
        }
        if (P2SBackport.isBlank(cleaned)) {
            return null;
        }
        if (!cleaned.toLowerCase(Locale.ROOT).endsWith(".md")) {
            cleaned = cleaned + ".md";
        }
        if (!cleaned.contains("/")) {
            cleaned = "subdocs/" + cleaned;
        }
        if (SKILL_FILE_NAME.equalsIgnoreCase(cleaned)) {
            return null;
        }
        return cleaned;
    }

    public static synchronized SkillDocument readActiveSkill() {
        String active = activeSkillId();
        if (active == null || com.p2s.P2SBackport.isBlank(active)) {
            return null;
        }
        return readSkill(active);
    }

    public static synchronized String activeSkillId() {
        ensureBootstrap();
        ActiveIndex idx = readActiveIndex();
        if (idx.activeSkillId == null || com.p2s.P2SBackport.isBlank(idx.activeSkillId)) {
            return "";
        }
        if (!existsSkill(idx.activeSkillId)) {
            return "";
        }
        return idx.activeSkillId;
    }

    public static synchronized boolean setActiveSkill(String id) {
        if (id == null || com.p2s.P2SBackport.isBlank(id) || !existsSkill(id)) {
            return false;
        }
        ActiveIndex idx = new ActiveIndex();
        idx.activeSkillId = id;
        idx.updatedAt = Instant.now().toEpochMilli();
        writeActiveIndex(idx);
        return true;
    }

    public static synchronized SkillDocument createSkill(String name, String description, String body) {
        String slug = uniqueSlug(slugify(name == null ? "" : name), "");
        if (com.p2s.P2SBackport.isBlank(slug)) {
            slug = uniqueSlug("skill", "");
        }

        String finalName = normalizeLabel(name, slug);
        String finalDesc = normalizeLabel(description, "Player custom skill");
        String finalBody = body == null ? "" : body;

        Path dir = skillDir(slug);
        ensureDir(dir);
        writeSkillFile(dir.resolve(SKILL_FILE_NAME), finalName, finalDesc, finalBody);

        String active = activeSkillId();
        if (com.p2s.P2SBackport.isBlank(active)) {
            setActiveSkill(slug);
        }
        return readSkill(slug);
    }

    public static synchronized SkillDocument updateSkill(String id, String name, String description, String body) {
        if (id == null || com.p2s.P2SBackport.isBlank(id)) {
            return null;
        }
        String skillId = id.trim();
        if (!existsSkill(skillId)) {
            return null;
        }
        String finalName = normalizeLabel(name, skillId);
        String finalDesc = normalizeLabel(description, "Player custom skill");
        String finalBody = body == null ? "" : body;
        Path file = skillDir(skillId).resolve(SKILL_FILE_NAME);
        writeSkillFile(file, finalName, finalDesc, finalBody);
        return readSkill(skillId);
    }

    public static synchronized SkillDocument renameSkill(String id, String newName) {
        if (id == null || com.p2s.P2SBackport.isBlank(id) || !existsSkill(id)) {
            return null;
        }
        String activeBefore = activeSkillId();
        SkillDocument existing = readSkill(id);
        if (existing == null) {
            return null;
        }
        String targetSlugBase = slugify(newName == null ? "" : newName);
        String targetSlug = uniqueSlug(targetSlugBase, id);
        if (com.p2s.P2SBackport.isBlank(targetSlug)) {
            targetSlug = uniqueSlug("skill", id);
        }
        if (targetSlug.equals(id)) {
            return updateSkill(id, newName, existing.meta().description(), existing.body());
        }

        Path from = skillDir(id);
        Path to = skillDir(targetSlug);
        ensureDir(skillsRoot());
        try {
            Files.move(from, to);
        } catch (Exception e) {
            P2SMod.LOGGER.warn("Failed renaming skill {} -> {}: {}", id, targetSlug, e.getMessage());
            return null;
        }

        if (id.equals(activeBefore)) {
            setActiveSkill(targetSlug);
        }
        updateSkill(targetSlug, newName, existing.meta().description(), existing.body());
        return readSkill(targetSlug);
    }

    public static synchronized boolean deleteSkill(String id) {
        if (id == null || com.p2s.P2SBackport.isBlank(id) || !existsSkill(id)) {
            return false;
        }
        String activeBefore = activeSkillId();
        Path dir = skillDir(id);
        try (Stream<Path> stream = Files.walk(dir)) {
            stream.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            });
        } catch (RuntimeException e) {
            Throwable cause = e.getCause() == null ? e : e.getCause();
            P2SMod.LOGGER.warn("Failed deleting skill {}: {}", id, cause.getMessage());
            return false;
        } catch (Exception e) {
            P2SMod.LOGGER.warn("Failed deleting skill {}: {}", id, e.getMessage());
            return false;
        }

        if (id.equals(activeBefore)) {
            List<SkillMeta> skills = listSkills();
            if (skills.isEmpty()) {
                ActiveIndex idx = new ActiveIndex();
                idx.activeSkillId = "";
                idx.updatedAt = Instant.now().toEpochMilli();
                writeActiveIndex(idx);
            } else {
                setActiveSkill(skills.get(0).id());
            }
        }
        return true;
    }

    public static synchronized List<SearchHit> searchSkill(String id, String query, int limit) {
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        if (com.p2s.P2SBackport.isBlank(q)) {
            return com.p2s.P2SBackport.listOf();
        }
        int max = Math.max(1, Math.min(limit <= 0 ? 10 : limit, 50));

        List<SkillDocument> docs = new ArrayList<>();
        if (id != null && !com.p2s.P2SBackport.isBlank(id)) {
            SkillDocument doc = readSkill(id);
            if (doc != null) {
                docs.add(doc);
            }
        } else {
            String active = activeSkillId();
            if (!com.p2s.P2SBackport.isBlank(active)) {
                SkillDocument doc = readSkill(active);
                if (doc != null) {
                    docs.add(doc);
                }
            }
            if (docs.isEmpty()) {
                for (SkillMeta meta : listSkills()) {
                    SkillDocument doc = readSkill(meta.id());
                    if (doc != null) {
                        docs.add(doc);
                    }
                }
            }
        }

        List<SearchHit> hits = new ArrayList<>();
        for (SkillDocument doc : docs) {
            String[] lines = doc.body().split("\\R");
            for (int i = 0; i < lines.length; i++) {
                String line = lines[i] == null ? "" : lines[i];
                if (line.toLowerCase(Locale.ROOT).contains(q)) {
                    hits.add(new SearchHit(doc.meta().id(), i + 1, line.trim()));
                    if (hits.size() >= max) {
                        return hits;
                    }
                }
            }
            String metaText = (doc.meta().name() + " " + doc.meta().description()).toLowerCase(Locale.ROOT);
            if (metaText.contains(q) && hits.size() < max) {
                hits.add(new SearchHit(doc.meta().id(), 0, doc.meta().name() + " | " + doc.meta().description()));
            }
            if (hits.size() >= max) {
                return hits;
            }

            for (SubdocMeta meta : listSubdocs(doc.meta().id())) {
                if (hits.size() >= max) {
                    return hits;
                }
                SubdocDocument subdoc = readSubdoc(doc.meta().id(), meta.path());
                if (subdoc == null || subdoc.body() == null) {
                    continue;
                }
                String[] subLines = subdoc.body().split("\\R");
                for (int i = 0; i < subLines.length; i++) {
                    String line = subLines[i] == null ? "" : subLines[i];
                    if (line.toLowerCase(Locale.ROOT).contains(q)) {
                        String text = "[" + meta.path() + "] " + line.trim();
                        hits.add(new SearchHit(doc.meta().id(), i + 1, text));
                        if (hits.size() >= max) {
                            return hits;
                        }
                    }
                }
            }
        }
        return hits;
    }

    private static String normalizeRelativePath(Path root, Path file) {
        if (root == null || file == null) {
            return "";
        }
        try {
            Path rel = root.relativize(file);
            String normalized = rel.toString().replace('\\', '/');
            while (normalized.startsWith("/")) {
                normalized = normalized.substring(1);
            }
            return normalized;
        } catch (Exception e) {
            return "";
        }
    }

    private static boolean isSubdocPath(String relativePath) {
        if (relativePath == null || com.p2s.P2SBackport.isBlank(relativePath)) {
            return false;
        }
        String normalized = relativePath.replace('\\', '/').trim();
        if (com.p2s.P2SBackport.isBlank(normalized)) {
            return false;
        }
        if (SKILL_FILE_NAME.equalsIgnoreCase(normalized)) {
            return false;
        }
        return normalized.toLowerCase(Locale.ROOT).endsWith(".md");
    }

    private static Path resolveSubdocPath(Path root, String rawPath) {
        if (root == null || rawPath == null || com.p2s.P2SBackport.isBlank(rawPath)) {
            return null;
        }
        String cleaned = rawPath.trim().replace('\\', '/');
        try {
            Path rel = java.nio.file.Paths.get(cleaned).normalize();
            if (rel.isAbsolute()) {
                return null;
            }
            String normalizedRel = rel.toString().replace('\\', '/');
            if (normalizedRel.startsWith("..")) {
                return null;
            }
            Path resolved = root.resolve(rel).normalize();
            if (!resolved.startsWith(root)) {
                return null;
            }
            return resolved;
        } catch (InvalidPathException e) {
            return null;
        }
    }

    private static SkillDocument readSkillInternal(String id, boolean strict) {
        Path dir = skillDir(id);
        if (dir == null) {
            return null;
        }
        Path file = dir.resolve(SKILL_FILE_NAME);
        if (!Files.exists(file)) {
            return null;
        }
        try {
            String text = com.p2s.P2SBackport.readString(file);
            long updatedAt = Files.getLastModifiedTime(file).toMillis();
            return parseSkillMarkdown(id, text, updatedAt);
        } catch (Exception e) {
            if (strict) {
                P2SMod.LOGGER.warn("Failed reading skill {}: {}", id, e.getMessage());
            }
            return null;
        }
    }

    private static SkillDocument parseSkillMarkdown(String id, String markdown, long updatedAt) {
        String text = markdown == null ? "" : markdown;
        String name = id;
        String description = "";
        String body = text;

        Matcher matcher = FRONTMATTER_PATTERN.matcher(text);
        if (matcher.matches()) {
            String front = matcher.group(1) == null ? "" : matcher.group(1);
            body = matcher.group(2) == null ? "" : matcher.group(2);
            String[] lines = front.split("\\R");
            for (String line : lines) {
                if (line == null || com.p2s.P2SBackport.isBlank(line) || !line.contains(":")) {
                    continue;
                }
                int idx = line.indexOf(':');
                String key = line.substring(0, idx).trim();
                String value = line.substring(idx + 1).trim();
                value = unquoteYaml(value);
                if ("name".equals(key)) {
                    name = value;
                } else if ("description".equals(key)) {
                    description = value;
                }
            }
        }

        SkillMeta meta = new SkillMeta(id, normalizeLabel(name, id), normalizeLabel(description, ""), updatedAt);
        return new SkillDocument(meta, body);
    }

    private static void writeSkillFile(Path file, String name, String description, String body) {
        try {
            ensureDir(file.getParent());
            StringBuilder sb = new StringBuilder();
            sb.append("---\n");
            sb.append("name: ").append(quoteYaml(name)).append("\n");
            sb.append("description: ").append(quoteYaml(description)).append("\n");
            sb.append("---\n\n");
            if (body != null) {
                sb.append(body);
            }
            if (sb.length() == 0 || sb.charAt(sb.length() - 1) != '\n') {
                sb.append('\n');
            }
            com.p2s.P2SBackport.writeString(file, sb.toString());
        } catch (Exception e) {
            throw new IllegalStateException("Failed writing skill file: " + e.getMessage(), e);
        }
    }

    private static ActiveIndex readActiveIndex() {
        Path file = activeIndexFile();
        if (!Files.exists(file)) {
            return new ActiveIndex();
        }
        try {
            JsonObject root = com.p2s.P2SJson.parse(com.p2s.P2SBackport.readString(file)).getAsJsonObject();
            ActiveIndex idx = new ActiveIndex();
            idx.activeSkillId = root.has("activeSkillId") ? root.get("activeSkillId").getAsString() : "";
            idx.updatedAt = root.has("updatedAt") ? root.get("updatedAt").getAsLong() : 0L;
            return idx;
        } catch (Exception e) {
            P2SMod.LOGGER.warn("Failed reading active skill index: {}", e.getMessage());
            return new ActiveIndex();
        }
    }

    private static void writeActiveIndex(ActiveIndex idx) {
        Path file = activeIndexFile();
        try {
            ensureDir(file.getParent());
            JsonObject root = new JsonObject();
            root.addProperty("activeSkillId", idx.activeSkillId == null ? "" : idx.activeSkillId);
            root.addProperty("updatedAt", idx.updatedAt);
            com.p2s.P2SBackport.writeString(file, GSON.toJson(root));
        } catch (Exception e) {
            P2SMod.LOGGER.warn("Failed writing active skill index: {}", e.getMessage());
        }
    }

    private static String normalizeLabel(String value, String fallback) {
        if (value == null || com.p2s.P2SBackport.isBlank(value)) {
            return fallback == null ? "" : fallback;
        }
        return value.trim();
    }

    private static String quoteYaml(String value) {
        String v = value == null ? "" : value;
        v = v.replace("\\", "\\\\").replace("\"", "\\\"");
        return "\"" + v + "\"";
    }

    private static String unquoteYaml(String value) {
        if (value == null) {
            return "";
        }
        String trimmed = value.trim();
        if (trimmed.length() >= 2 && trimmed.startsWith("\"") && trimmed.endsWith("\"")) {
            String inner = trimmed.substring(1, trimmed.length() - 1);
            inner = inner.replace("\\\"", "\"").replace("\\\\", "\\");
            return inner;
        }
        return trimmed;
    }

    private static String slugify(String raw) {
        String value = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
        value = value.replaceAll("[^a-z0-9]+", "-");
        value = value.replaceAll("-{2,}", "-");
        value = value.replaceAll("^-+", "");
        value = value.replaceAll("-+$", "");
        return value;
    }

    private static String uniqueSlug(String base, String keepId) {
        String normalized = base == null || com.p2s.P2SBackport.isBlank(base) ? "skill" : base;
        String candidate = normalized;
        int suffix = 2;
        while (true) {
            if (candidate.equals(keepId) || !existsSkill(candidate)) {
                return candidate;
            }
            candidate = normalized + "-" + suffix;
            suffix += 1;
        }
    }

    public static boolean isSafeSkillId(String id) {
        if (id == null || com.p2s.P2SBackport.isBlank(id)) {
            return false;
        }
        String trimmed = id.trim();
        if (!trimmed.equals(id) || ".".equals(trimmed) || "..".equals(trimmed) || trimmed.length() > 128) {
            return false;
        }
        if (trimmed.indexOf('/') >= 0 || trimmed.indexOf('\\') >= 0 || trimmed.contains("..") || trimmed.indexOf('\0') >= 0) {
            return false;
        }
        return true;
    }

    private static boolean existsSkill(String id) {
        Path dir = skillDir(id);
        return dir != null && Files.exists(dir.resolve(SKILL_FILE_NAME));
    }

    private static Path skillDir(String id) {
        if (!isSafeSkillId(id)) {
            return null;
        }
        try {
            Path root = skillsRoot().toAbsolutePath().normalize();
            Path resolved = root.resolve(id).normalize();
            return resolved.getParent() != null && resolved.getParent().equals(root) ? resolved : null;
        } catch (InvalidPathException e) {
            return null;
        }
    }

    public static synchronized void setRootForTests(Path customRoot) {
        cachedRoot = customRoot;
        cachedSkillsRoot = customRoot == null ? null : customRoot.resolve("skills");
    }

    private static Path rootDir() {
        if (cachedRoot == null) {
            cachedRoot = FabricLoader.getInstance().getConfigDir().resolve("p2s_skills");
        }
        return cachedRoot;
    }

    private static Path skillsRoot() {
        if (cachedSkillsRoot == null) {
            cachedSkillsRoot = rootDir().resolve("skills");
        }
        return cachedSkillsRoot;
    }

    private static Path activeIndexFile() {
        return rootDir().resolve(ACTIVE_FILE_NAME);
    }

    private static void ensureBootstrap() {
        ensureDir(rootDir());
        ensureDir(skillsRoot());
        ensureDefaultSkillDocuments();
    }

    private static final String LEGACY_HASHES_RESOURCE = "/p2s_default_skills_hashes.json";
    private static volatile java.util.Map<String, java.util.Set<String>> legacyTemplateHashes;

    private static void ensureDefaultSkillDocuments() {
        java.util.Map<String, java.util.Set<String>> legacyHashes = loadLegacyTemplateHashes();
        for (DefaultSkillTemplate template : DEFAULT_SKILL_TEMPLATES) {
            for (TemplateFile templateFile : template.files()) {
                Path targetFile = skillDir(template.id()).resolve(templateFile.relativePath());
                String templateKey = template.id() + "/" + templateFile.relativePath();
                if (!shouldOverwriteWithDefaultTemplate(templateKey, targetFile, legacyHashes)) {
                    continue;
                }
                try {
                    ensureDir(targetFile.getParent());
                    String content = loadTemplate(templateFile.resourcePath());
                    if (!content.endsWith("\n")) {
                        content = content + "\n";
                    }
                    com.p2s.P2SBackport.writeString(targetFile, content);
                } catch (Exception e) {
                    throw new IllegalStateException("Failed writing default skill template (" + templateKey + "): " + e.getMessage(), e);
                }
            }
        }
    }

    static boolean shouldOverwriteWithDefaultTemplate(String templateKey, Path targetFile,
                                                    java.util.Map<String, java.util.Set<String>> legacyHashes) {
        if (targetFile == null || !Files.exists(targetFile)) {
            return true;
        }
        java.util.Set<String> oldHashes = legacyHashes == null ? null : legacyHashes.get(templateKey);
        if (oldHashes == null || oldHashes.isEmpty()) {
            return false;
        }
        try {
            String existing = com.p2s.P2SBackport.readString(targetFile);
            String hash = normalizedTemplateSha256(existing);
            return oldHashes.contains(hash);
        } catch (Exception e) {
            return false;
        }
    }

    static String normalizedTemplateSha256(String text) {
        String normalized = com.p2s.P2SBackport.strip((text == null ? "" : text).replace("\r\n", "\n"));
        return com.p2s.P2SHex.sha256(normalized.getBytes(StandardCharsets.UTF_8));
    }

    static java.util.Map<String, java.util.Set<String>> loadLegacyTemplateHashes() {
        java.util.Map<String, java.util.Set<String>> cached = legacyTemplateHashes;
        if (cached != null) {
            return cached;
        }
        java.util.Map<String, java.util.Set<String>> parsed = new java.util.LinkedHashMap<>();
        try (InputStream in = SkillStore.class.getResourceAsStream(LEGACY_HASHES_RESOURCE)) {
            if (in != null) {
                String raw = new String(com.p2s.P2SBackport.readAllBytes(in), StandardCharsets.UTF_8);
                com.google.gson.JsonObject root = com.p2s.P2SJson.parse(raw).getAsJsonObject();
                for (java.util.Map.Entry<String, com.google.gson.JsonElement> entry : root.entrySet()) {
                    if (!entry.getValue().isJsonArray()) {
                        continue;
                    }
                    java.util.Set<String> hashes = new java.util.LinkedHashSet<>();
                    for (com.google.gson.JsonElement item : entry.getValue().getAsJsonArray()) {
                        if (item.isJsonPrimitive()) {
                            hashes.add(item.getAsString());
                        }
                    }
                    parsed.put(entry.getKey(), hashes);
                }
            }
        } catch (Exception e) {
            P2SMod.LOGGER.warn("Failed reading legacy skill hashes from {}: {}", LEGACY_HASHES_RESOURCE, e.getMessage());
        }
        legacyTemplateHashes = java.util.Collections.unmodifiableMap(parsed);
        return legacyTemplateHashes;
    }

    private static String loadTemplate(String resourcePath) {
        try (InputStream in = SkillStore.class.getResourceAsStream(resourcePath)) {
            if (in != null) {
                return new String(com.p2s.P2SBackport.readAllBytes(in), StandardCharsets.UTF_8);
            }
            throw new IllegalStateException("Missing default skill template resource: " + resourcePath);
        } catch (Exception e) {
            throw new IllegalStateException("Failed reading default skill template resource: " + resourcePath, e);
        }
    }

    private static void ensureDir(Path dir) {
        if (dir == null) {
            return;
        }
        try {
            if (!Files.exists(dir)) {
                Files.createDirectories(dir);
            }
        } catch (Exception e) {
            throw new IllegalStateException("Cannot create directory " + dir + ": " + e.getMessage(), e);
        }
    }

    private static final class ActiveIndex {
        String activeSkillId = "";
        long updatedAt = 0L;
    }

    private static final class DefaultSkillTemplate {
        private final String id;
        private final List<TemplateFile> files;

        private DefaultSkillTemplate(String id, List<TemplateFile> files) {
            this.id = id;
            this.files = files;
        }

        public String id() {
            return id;
        }

        public List<TemplateFile> files() {
            return files;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof DefaultSkillTemplate)) return false;
            DefaultSkillTemplate other = (DefaultSkillTemplate) o;
            return java.util.Objects.equals(this.id, other.id) && java.util.Objects.equals(this.files, other.files);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(id, files);
        }

        @Override
        public String toString() {
            return "DefaultSkillTemplate[id=" + this.id + ", files=" + this.files + "]";
        }
    }

    private static final class TemplateFile {
        private final String relativePath;
        private final String resourcePath;

        private TemplateFile(String relativePath, String resourcePath) {
            this.relativePath = relativePath;
            this.resourcePath = resourcePath;
        }

        public String relativePath() {
            return relativePath;
        }

        public String resourcePath() {
            return resourcePath;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof TemplateFile)) return false;
            TemplateFile other = (TemplateFile) o;
            return java.util.Objects.equals(this.relativePath, other.relativePath) && java.util.Objects.equals(this.resourcePath, other.resourcePath);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(relativePath, resourcePath);
        }

        @Override
        public String toString() {
            return "TemplateFile[relativePath=" + this.relativePath + ", resourcePath=" + this.resourcePath + "]";
        }
    }

    public static final class SkillMeta {
        private final String id;
        private final String name;
        private final String description;
        private final long updatedAt;

        public SkillMeta(String id, String name, String description, long updatedAt) {
            this.id = id;
            this.name = name;
            this.description = description;
            this.updatedAt = updatedAt;
        }

        public String id() {
            return id;
        }

        public String name() {
            return name;
        }

        public String description() {
            return description;
        }

        public long updatedAt() {
            return updatedAt;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof SkillMeta)) return false;
            SkillMeta other = (SkillMeta) o;
            return java.util.Objects.equals(this.id, other.id) && java.util.Objects.equals(this.name, other.name) && java.util.Objects.equals(this.description, other.description) && this.updatedAt == other.updatedAt;
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(id, name, description, updatedAt);
        }

        @Override
        public String toString() {
            return "SkillMeta[id=" + this.id + ", name=" + this.name + ", description=" + this.description + ", updatedAt=" + this.updatedAt + "]";
        }
    }

    public static final class SkillDocument {
        private final SkillMeta meta;
        private final String body;

        public SkillDocument(SkillMeta meta, String body) {
            this.meta = meta;
            this.body = body;
        }

        public SkillMeta meta() {
            return meta;
        }

        public String body() {
            return body;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof SkillDocument)) return false;
            SkillDocument other = (SkillDocument) o;
            return java.util.Objects.equals(this.meta, other.meta) && java.util.Objects.equals(this.body, other.body);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(meta, body);
        }

        @Override
        public String toString() {
            return "SkillDocument[meta=" + this.meta + ", body=" + this.body + "]";
        }
    }

    public static final class SubdocMeta {
        private final String skillId;
        private final String path;
        private final long updatedAt;

        public SubdocMeta(String skillId, String path, long updatedAt) {
            this.skillId = skillId;
            this.path = path;
            this.updatedAt = updatedAt;
        }

        public String skillId() {
            return skillId;
        }

        public String path() {
            return path;
        }

        public long updatedAt() {
            return updatedAt;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof SubdocMeta)) return false;
            SubdocMeta other = (SubdocMeta) o;
            return java.util.Objects.equals(this.skillId, other.skillId) && java.util.Objects.equals(this.path, other.path) && this.updatedAt == other.updatedAt;
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(skillId, path, updatedAt);
        }

        @Override
        public String toString() {
            return "SubdocMeta[skillId=" + this.skillId + ", path=" + this.path + ", updatedAt=" + this.updatedAt + "]";
        }
    }

    public static final class SubdocDocument {
        private final String skillId;
        private final String path;
        private final String body;
        private final long updatedAt;

        public SubdocDocument(String skillId, String path, String body, long updatedAt) {
            this.skillId = skillId;
            this.path = path;
            this.body = body;
            this.updatedAt = updatedAt;
        }

        public String skillId() {
            return skillId;
        }

        public String path() {
            return path;
        }

        public String body() {
            return body;
        }

        public long updatedAt() {
            return updatedAt;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof SubdocDocument)) return false;
            SubdocDocument other = (SubdocDocument) o;
            return java.util.Objects.equals(this.skillId, other.skillId) && java.util.Objects.equals(this.path, other.path) && java.util.Objects.equals(this.body, other.body) && this.updatedAt == other.updatedAt;
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(skillId, path, body, updatedAt);
        }

        @Override
        public String toString() {
            return "SubdocDocument[skillId=" + this.skillId + ", path=" + this.path + ", body=" + this.body + ", updatedAt=" + this.updatedAt + "]";
        }
    }

    public static final class SearchHit {
        private final String skillId;
        private final int line;
        private final String text;

        public SearchHit(String skillId, int line, String text) {
            this.skillId = skillId;
            this.line = line;
            this.text = text;
        }

        public String skillId() {
            return skillId;
        }

        public int line() {
            return line;
        }

        public String text() {
            return text;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof SearchHit)) return false;
            SearchHit other = (SearchHit) o;
            return java.util.Objects.equals(this.skillId, other.skillId) && this.line == other.line && java.util.Objects.equals(this.text, other.text);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(skillId, line, text);
        }

        @Override
        public String toString() {
            return "SearchHit[skillId=" + this.skillId + ", line=" + this.line + ", text=" + this.text + "]";
        }
    }
}
