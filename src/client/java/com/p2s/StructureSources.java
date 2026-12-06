package com.p2s;

import com.p2s.structure.StructureFile;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.InputStream;
import java.net.JarURLConnection;
import java.net.URL;
import java.net.URLConnection;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.stream.Stream;

/**
 * Where import_structure reads from: {@code config/p2s_schematics/} (files the player downloaded) and the
 * vanilla structure templates inside the running game jar. Vanilla templates are read from the player's own
 * installation at runtime and never copied into the mod.
 */
public final class StructureSources {
    public static final String FILES = "files:";
    public static final String VANILLA = "vanilla:";
    private static final String[] EXTENSIONS = {".litematic", ".schem", ".schematic", ".nbt"};
    /** 1.21+ uses data/minecraft/structure/, earlier versions data/minecraft/structures/. */
    private static final String[] VANILLA_DIRS = {"data/minecraft/structure/", "data/minecraft/structures/"};
    private static final String[] VANILLA_PROBES = {"igloo/top.nbt", "village/plains/houses/plains_small_house_1.nbt",
            "shipwreck/with_mast.nbt"};
    private static volatile List<String> vanillaCache;

    private StructureSources() {
    }

    public static Path filesRoot() {
        return FabricLoader.getInstance().getConfigDir().resolve("p2s_schematics");
    }

    public static List<String> listFiles() throws IOException {
        Path root = filesRoot();
        Files.createDirectories(root);
        List<String> out = new ArrayList<>();
        try (Stream<Path> walk = Files.walk(root, 6)) {
            walk.filter(Files::isRegularFile).forEach(p -> {
                String name = p.getFileName().toString().toLowerCase(Locale.ROOT);
                for (String ext : EXTENSIONS) {
                    if (name.endsWith(ext)) {
                        out.add(FILES + root.relativize(p).toString().replace('\\', '/'));
                        return;
                    }
                }
            });
        }
        java.util.Collections.sort(out);
        return out;
    }

    public static List<String> listVanilla() {
        List<String> cached = vanillaCache;
        if (cached != null) {
            return cached;
        }
        TreeSet<String> ids = new TreeSet<>();
        ClassLoader loader = StructureSources.class.getClassLoader();
        for (String dir : VANILLA_DIRS) {
            for (String probe : VANILLA_PROBES) {
                URL url = loader.getResource(dir + probe);
                if (url == null) continue;
                try {
                    collectVanilla(url, dir, ids);
                } catch (IOException | RuntimeException ex) {
                    P2SMod.LOGGER.warn("Could not list vanilla structures from {}: {}", url, ex.getMessage());
                }
                if (!ids.isEmpty()) break;
            }
            if (!ids.isEmpty()) break;
        }
        List<String> out = new ArrayList<>(ids);
        vanillaCache = out;
        return out;
    }

    private static void collectVanilla(URL probe, String dir, TreeSet<String> ids) throws IOException {
        URLConnection connection = probe.openConnection();
        if (connection instanceof JarURLConnection) {
            JarURLConnection jar = (JarURLConnection) connection;
            jar.setUseCaches(false);
            try (JarFile file = new JarFile(Paths.get(toUri(jar.getJarFileURL())).toFile())) {
                Enumeration<JarEntry> entries = file.entries();
                while (entries.hasMoreElements()) {
                    String name = entries.nextElement().getName();
                    if (name.startsWith(dir) && name.endsWith(".nbt")) {
                        ids.add(VANILLA + name.substring(dir.length(), name.length() - 4));
                    }
                }
            }
            return;
        }
        if ("file".equals(probe.getProtocol())) {
            // Exploded resources (some dev setups): walk up from the probe to the structure directory.
            Path probePath = Paths.get(toUri(probe));
            Path root = probePath;
            int depth = probePathDepth(probe.getPath(), dir);
            for (int i = 0; i < depth; i++) root = root.getParent();
            Path base = root;
            try (Stream<Path> walk = Files.walk(base)) {
                walk.filter(p -> p.toString().endsWith(".nbt")).forEach(p -> {
                    String rel = base.relativize(p).toString().replace('\\', '/');
                    ids.add(VANILLA + rel.substring(0, rel.length() - 4));
                });
            }
        }
    }

    private static int probePathDepth(String path, String dir) {
        int at = path.lastIndexOf(dir);
        String rest = at < 0 ? "" : path.substring(at + dir.length());
        int depth = 0;
        for (char c : rest.toCharArray()) {
            if (c == '/') depth++;
        }
        return depth + 1;
    }

    private static java.net.URI toUri(URL url) throws IOException {
        try {
            return url.toURI();
        } catch (java.net.URISyntaxException ex) {
            throw new IOException(ex.getMessage(), ex);
        }
    }

    /** Opens and decodes a structure by id. */
    public static StructureFile load(String id) throws IOException {
        if (id == null || id.trim().isEmpty()) {
            throw new IOException("id is required (see list_structures)");
        }
        String trimmed = id.trim();
        if (trimmed.startsWith(VANILLA)) {
            String rel = trimmed.substring(VANILLA.length()).replace('\\', '/');
            if (rel.contains("..") || rel.startsWith("/")) {
                throw new IOException("Invalid vanilla structure id: " + id);
            }
            if (rel.endsWith(".nbt")) rel = rel.substring(0, rel.length() - 4);
            ClassLoader loader = StructureSources.class.getClassLoader();
            for (String dir : VANILLA_DIRS) {
                InputStream in = loader.getResourceAsStream(dir + rel + ".nbt");
                if (in != null) {
                    try (InputStream stream = in) {
                        return StructureFile.read(stream, rel + ".nbt");
                    }
                }
            }
            throw new IOException("Vanilla structure not found: " + id + " (call list_structures with source=vanilla)");
        }
        String rel = trimmed.startsWith(FILES) ? trimmed.substring(FILES.length()) : trimmed;
        Path root = filesRoot().toAbsolutePath().normalize();
        Path file = root.resolve(rel.replace('\\', '/')).normalize();
        if (!file.startsWith(root) || file.equals(root)) {
            throw new IOException("Structure files must stay inside config/p2s_schematics/: " + id);
        }
        if (!Files.isRegularFile(file)) {
            throw new IOException("Structure file not found: " + id + " (put files in config/p2s_schematics/ and "
                    + "call list_structures)");
        }
        try (InputStream in = Files.newInputStream(file)) {
            return StructureFile.read(in, file.getFileName().toString());
        }
    }

    /**
     * The state the running game accepts for a canonical structure state: unchanged when valid, with unknown
     * properties dropped when only those fail, under the block's other name when Mojang renamed it (e.g. chain →
     * iron_chain), or null when the block itself does not exist in this version.
     */
    public static String resolveState(String state) {
        String resolved = resolveExact(state);
        if (resolved != null) {
            return resolved;
        }
        int bracket = state.indexOf('[');
        for (String other : com.p2s.structure.BlockRenames.alternatives(bracket < 0 ? state : state.substring(0, bracket))) {
            resolved = resolveExact(com.p2s.structure.BlockRenames.withId(state, other));
            if (resolved != null) {
                return resolved;
            }
        }
        return null;
    }

    private static String resolveExact(String state) {
        net.minecraft.world.level.block.state.BlockState parsed = BlockStateSupport.parseOrNull(state);
        if (parsed != null) {
            return BlockStateSupport.formatCanonical(parsed);
        }
        int bracket = state.indexOf('[');
        String base = bracket < 0 ? state : state.substring(0, bracket);
        net.minecraft.world.level.block.state.BlockState plain = BlockStateSupport.parseOrNull(base);
        if (plain == null) {
            return null;
        }
        if (bracket < 0 || !state.endsWith("]")) {
            return BlockStateSupport.formatCanonical(plain);
        }
        StringBuilder kept = new StringBuilder();
        for (String pair : state.substring(bracket + 1, state.length() - 1).split(",")) {
            String candidate = base + "[" + (kept.length() == 0 ? "" : kept + ",") + pair + "]";
            if (BlockStateSupport.parseOrNull(candidate) != null) {
                if (kept.length() > 0) kept.append(',');
                kept.append(pair);
            }
        }
        net.minecraft.world.level.block.state.BlockState best = BlockStateSupport.parseOrNull(
                kept.length() == 0 ? base : base + "[" + kept + "]");
        return BlockStateSupport.formatCanonical(best == null ? plain : best);
    }
}
