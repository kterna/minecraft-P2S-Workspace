package com.p2s.structure;

import com.p2s.WorkspaceTomlCodec;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;

/**
 * Turns a {@link StructureFile} (or a sub-box of it) into workspace TOML: one palette key per distinct block
 * state, one part per Y layer, and same-state cells of a layer merged greedily into boxes (lone cells become
 * {@code points}), so a typical house stays far below the per-file action limit and remains readable.
 */
public final class StructureImport {
    public static final int MAX_ACTIONS = 20_000;

    /** Result of a conversion; {@code document} is null when nothing could be imported. */
    public static final class Result {
        public final WorkspaceTomlCodec.WorkspaceTomlDocument document;
        public final int importedBlocks;
        public final int actionCount;
        public final int[] size;
        /** Block states the running game does not know, with how many cells used them. */
        public final Map<String, Integer> skipped;
        /** States the game accepted only after dropping properties it does not have. */
        public final Map<String, String> adjusted;

        Result(WorkspaceTomlCodec.WorkspaceTomlDocument document, int importedBlocks, int actionCount, int[] size,
               Map<String, Integer> skipped, Map<String, String> adjusted) {
            this.document = document;
            this.importedBlocks = importedBlocks;
            this.actionCount = actionCount;
            this.size = size;
            this.skipped = skipped;
            this.adjusted = adjusted;
        }
    }

    private StructureImport() {
    }

    /**
     * @param from     inclusive structure-local minimum of the box to import, or null for the whole structure
     * @param to       inclusive structure-local maximum, or null
     * @param offset   workspace-relative position of the box's minimum corner
     * @param resolver maps a canonical state to the state the running game accepts (possibly with properties
     *                 dropped), or null when the block does not exist in this version
     */
    public static Result convert(StructureFile file, int[] from, int[] to, int[] offset, String partPrefix,
                                 Function<String, String> resolver) {
        int[] lo = from == null ? new int[]{0, 0, 0} : clampBox(from, file);
        int[] hi = to == null ? new int[]{file.sizeX - 1, file.sizeY - 1, file.sizeZ - 1} : clampBox(to, file);
        for (int a = 0; a < 3; a++) {
            if (lo[a] > hi[a]) {
                int t = lo[a];
                lo[a] = hi[a];
                hi[a] = t;
            }
        }
        int[] off = offset == null ? new int[]{0, 0, 0} : offset;
        String prefix = partPrefix == null || partPrefix.trim().isEmpty() ? "layer" : partPrefix.trim();

        // Resolve every palette entry once.
        int n = file.palette.size();
        String[] resolved = new String[n];
        Map<String, Integer> skipped = new TreeMap<>();
        Map<String, String> adjusted = new TreeMap<>();
        for (int i = 1; i < n; i++) {
            String original = file.palette.get(i);
            String state = resolver == null ? original : resolver.apply(original);
            resolved[i] = state;
            if (state != null && !state.equals(original)) {
                adjusted.put(original, state);
            }
        }

        // Palette keys: block path, then path_2, path_3 for further variants of the same block.
        Map<String, String> keyByState = new LinkedHashMap<>();
        Map<String, Integer> variantsPerPath = new HashMap<>();
        WorkspaceTomlCodec.WorkspaceTomlDocument doc = new WorkspaceTomlCodec.WorkspaceTomlDocument();
        doc.formatVersion = WorkspaceTomlCodec.FORMAT_VERSION;

        int sx = hi[0] - lo[0] + 1;
        int sz = hi[2] - lo[2] + 1;
        int imported = 0;
        int actions = 0;
        int width = String.valueOf(hi[1] - lo[1]).length();
        boolean[] done = new boolean[sx * sz];
        for (int y = lo[1]; y <= hi[1]; y++) {
            Arrays.fill(done, false);
            WorkspaceTomlCodec.WorkspacePart part = new WorkspaceTomlCodec.WorkspacePart();
            part.name = prefix + "_y" + pad(y - lo[1], width);
            Map<String, WorkspaceTomlCodec.WorkspaceAction> singles = new LinkedHashMap<>();
            for (int z = 0; z < sz; z++) {
                for (int x = 0; x < sx; x++) {
                    if (done[z * sx + x]) continue;
                    int id = file.cells[file.index(lo[0] + x, y, lo[2] + z)];
                    if (id == 0) continue;
                    String state = resolved[id];
                    if (state == null) {
                        Integer c = skipped.get(file.palette.get(id));
                        skipped.put(file.palette.get(id), c == null ? 1 : c + 1);
                        done[z * sx + x] = true;
                        continue;
                    }
                    int x2 = x;
                    while (x2 + 1 < sx && !done[z * sx + x2 + 1]
                            && file.cells[file.index(lo[0] + x2 + 1, y, lo[2] + z)] == id) {
                        x2++;
                    }
                    int z2 = z;
                    outer:
                    while (z2 + 1 < sz) {
                        for (int xi = x; xi <= x2; xi++) {
                            if (done[(z2 + 1) * sx + xi] || file.cells[file.index(lo[0] + xi, y, lo[2] + z2 + 1)] != id) {
                                break outer;
                            }
                        }
                        z2++;
                    }
                    for (int zi = z; zi <= z2; zi++) {
                        for (int xi = x; xi <= x2; xi++) {
                            done[zi * sx + xi] = true;
                        }
                    }
                    imported += (x2 - x + 1) * (z2 - z + 1);
                    String key = keyByState.get(state);
                    if (key == null) {
                        key = paletteKey(state, variantsPerPath);
                        keyByState.put(state, key);
                        doc.palette.put(key, state);
                    }
                    int wy = off[1] + y - lo[1];
                    if (x2 == x && z2 == z) {
                        WorkspaceTomlCodec.WorkspaceAction points = singles.get(key);
                        if (points == null) {
                            points = new WorkspaceTomlCodec.WorkspaceAction();
                            points.type = "points";
                            points.block = key;
                            points.at = new ArrayList<>();
                            singles.put(key, points);
                        }
                        points.at.add(Arrays.asList(off[0] + x, wy, off[2] + z));
                    } else {
                        WorkspaceTomlCodec.WorkspaceAction box = new WorkspaceTomlCodec.WorkspaceAction();
                        box.type = "box";
                        box.block = key;
                        box.from = Arrays.asList(off[0] + x, wy, off[2] + z);
                        box.to = Arrays.asList(off[0] + x2, wy, off[2] + z2);
                        part.actions.add(box);
                    }
                }
            }
            part.actions.addAll(singles.values());
            if (!part.actions.isEmpty()) {
                actions += part.actions.size();
                doc.parts.add(part);
            }
        }
        int[] size = {sx, hi[1] - lo[1] + 1, sz};
        return new Result(imported == 0 ? null : doc, imported, actions, size, skipped, adjusted);
    }

    private static int[] clampBox(int[] p, StructureFile file) {
        return new int[]{
                Math.max(0, Math.min(file.sizeX - 1, p[0])),
                Math.max(0, Math.min(file.sizeY - 1, p[1])),
                Math.max(0, Math.min(file.sizeZ - 1, p[2]))};
    }

    private static String pad(int value, int width) {
        StringBuilder sb = new StringBuilder(String.valueOf(value));
        while (sb.length() < width) sb.insert(0, '0');
        return sb.toString();
    }

    private static String paletteKey(String state, Map<String, Integer> variantsPerPath) {
        String id = StructureFile.baseId(state);
        String path = id.substring(id.indexOf(':') + 1).replaceAll("[^a-z0-9_]", "_");
        if (!id.startsWith("minecraft:")) {
            path = id.substring(0, id.indexOf(':')).replaceAll("[^a-z0-9_]", "_") + "_" + path;
        }
        Integer seen = variantsPerPath.get(path);
        int count = seen == null ? 1 : seen + 1;
        variantsPerPath.put(path, count);
        return count == 1 ? path : path + "_" + count;
    }
}
