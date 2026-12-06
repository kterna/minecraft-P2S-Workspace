package com.p2s.structure;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * A structure file decoded into one dense block grid: vanilla structure templates ({@code .nbt}), Sponge /
 * WorldEdit schematics ({@code .schem}, versions 1–3) and Litematica schematics ({@code .litematic}, all regions
 * merged). Pure Java; block states are kept as canonical strings such as
 * {@code minecraft:oak_stairs[facing=east,half=bottom]} and resolved against the running game elsewhere.
 */
public final class StructureFile {
    /** Largest grid accepted (cells, including air). */
    public static final long MAX_VOLUME = 16L * 1024 * 1024;

    public final String format;
    public final int sizeX;
    public final int sizeY;
    public final int sizeZ;
    /** Palette of block-state strings; index 0 is always {@code minecraft:air}. */
    public final List<String> palette;
    /** Palette index per cell, x fastest then z then y: {@code (y * sizeZ + z) * sizeX + x}. */
    public final int[] cells;
    public final int dataVersion;
    public final String name;
    public final String author;
    /** Entities (item frames, armor stands, paintings, mobs) are not imported, only counted. */
    public final int entityCount;
    /** Block entities whose contents (chest items, sign text, banners' patterns) are not imported. */
    public final int blockEntityCount;
    public final List<String> notes;

    private StructureFile(String format, int sizeX, int sizeY, int sizeZ, List<String> palette, int[] cells,
                          int dataVersion, String name, String author, int entityCount, int blockEntityCount,
                          List<String> notes) {
        this.format = format;
        this.sizeX = sizeX;
        this.sizeY = sizeY;
        this.sizeZ = sizeZ;
        this.palette = palette;
        this.cells = cells;
        this.dataVersion = dataVersion;
        this.name = name;
        this.author = author;
        this.entityCount = entityCount;
        this.blockEntityCount = blockEntityCount;
        this.notes = notes;
    }

    public int index(int x, int y, int z) {
        return (y * sizeZ + z) * sizeX + x;
    }

    public String stateAt(int x, int y, int z) {
        return palette.get(cells[index(x, y, z)]);
    }

    public int nonAirCount() {
        int n = 0;
        for (int cell : cells) {
            if (cell != 0) n++;
        }
        return n;
    }

    /** Decodes by extension hint ({@code .nbt}, {@code .schem}, {@code .schematic}, {@code .litematic}), falling back to sniffing. */
    public static StructureFile read(InputStream in, String fileName) throws IOException {
        Map<String, Object> root = NbtReader.read(in);
        String lower = fileName == null ? "" : fileName.toLowerCase(java.util.Locale.ROOT);
        if (lower.endsWith(".litematic") || root.containsKey("Regions")) {
            return fromLitematic(root);
        }
        if (root.containsKey("blocks") && root.containsKey("size")) {
            return fromVanilla(root);
        }
        Map<String, Object> sponge = root.containsKey("Schematic") ? compound(root, "Schematic") : root;
        if (root.containsKey("Materials") || sponge.containsKey("Materials")) {
            throw new IOException("Legacy MCEdit .schematic (numeric block ids, pre-1.13) is not supported; "
                    + "re-save it as .schem with WorldEdit or as .litematic");
        }
        if (sponge.containsKey("Palette") || sponge.containsKey("Blocks")) {
            return fromSponge(sponge);
        }
        throw new IOException("Unrecognised structure file: expected a vanilla structure (.nbt), Sponge schematic "
                + "(.schem) or Litematica schematic (.litematic)");
    }

    // ---- vanilla structure template -------------------------------------------------------------

    static StructureFile fromVanilla(Map<String, Object> root) throws IOException {
        int[] size = intTriple(root.get("size"), "size");
        Builder b = new Builder("vanilla", size[0], size[1], size[2]);
        List<Object> paletteTag = list(root, "palette");
        if (paletteTag.isEmpty() && root.get("palettes") instanceof List) {
            List<Object> variants = list(root, "palettes");
            if (!variants.isEmpty() && variants.get(0) instanceof List) {
                @SuppressWarnings("unchecked")
                List<Object> first = (List<Object>) variants.get(0);
                paletteTag = first;
                b.notes.add("Structure has " + variants.size() + " palette variants; the first was imported");
            }
        }
        List<String> local = new ArrayList<>();
        for (Object entry : paletteTag) {
            local.add(stateFromCompound(entry));
        }
        for (Object element : list(root, "blocks")) {
            if (!(element instanceof Map)) continue;
            @SuppressWarnings("unchecked")
            Map<String, Object> block = (Map<String, Object>) element;
            int stateIndex = num(block.get("state"));
            if (stateIndex < 0 || stateIndex >= local.size()) continue;
            int[] pos = intTriple(block.get("pos"), "pos");
            String state = local.get(stateIndex);
            Object nbt = block.get("nbt");
            if (nbt instanceof Map) {
                @SuppressWarnings("unchecked")
                Map<String, Object> tag = (Map<String, Object>) nbt;
                if (baseId(state).equals("minecraft:jigsaw")) {
                    // Jigsaw blocks turn into their final_state once the structure generates.
                    Object finalState = tag.get("final_state");
                    state = finalState instanceof String ? (String) finalState : "minecraft:air";
                } else {
                    b.blockEntities++;
                }
            }
            b.set(pos[0], pos[1], pos[2], state);
        }
        b.entities = list(root, "entities").size();
        b.dataVersion = num(root.get("DataVersion"));
        return b.build("", "");
    }

    // ---- Sponge / WorldEdit -------------------------------------------------------------------------

    static StructureFile fromSponge(Map<String, Object> s) throws IOException {
        int version = num(s.get("Version"));
        int w = unsignedShort(s.get("Width"));
        int h = unsignedShort(s.get("Height"));
        int l = unsignedShort(s.get("Length"));
        Builder b = new Builder("sponge-v" + Math.max(1, version), w, h, l);
        Map<String, Object> blocks = s.containsKey("Blocks") ? compound(s, "Blocks") : s;
        Map<String, Object> paletteTag = compound(blocks, "Palette");
        Object rawData = blocks.containsKey("Data") ? blocks.get("Data") : blocks.get("BlockData");
        if (!(rawData instanceof byte[])) {
            throw new IOException("Sponge schematic has no block data");
        }
        Map<Integer, String> byId = new HashMap<>();
        for (Map.Entry<String, Object> e : paletteTag.entrySet()) {
            byId.put(num(e.getValue()), e.getKey());
        }
        byte[] data = (byte[]) rawData;
        int pos = 0;
        long volume = (long) w * h * l;
        for (long i = 0; i < volume; i++) {
            int value = 0;
            int shift = 0;
            while (true) {
                if (pos >= data.length) {
                    throw new IOException("Sponge block data ends early at cell " + i + " of " + volume);
                }
                int next = data[pos++] & 0xff;
                value |= (next & 0x7f) << shift;
                if ((next & 0x80) == 0) break;
                shift += 7;
                if (shift > 28) throw new IOException("Malformed varint in Sponge block data");
            }
            String state = byId.get(value);
            if (state == null) continue;
            int x = (int) (i % w);
            int z = (int) ((i / w) % l);
            int y = (int) (i / ((long) w * l));
            b.set(x, y, z, state);
        }
        Object entities = s.get("Entities");
        b.entities = entities instanceof List ? ((List<?>) entities).size() : 0;
        Object tileEntities = blocks.containsKey("BlockEntities") ? blocks.get("BlockEntities") : s.get("TileEntities");
        b.blockEntities = tileEntities instanceof List ? ((List<?>) tileEntities).size() : 0;
        b.dataVersion = num(s.get("DataVersion"));
        Map<String, Object> meta = s.get("Metadata") instanceof Map ? compound(s, "Metadata") : new HashMap<String, Object>();
        return b.build(str(meta.get("Name")), str(meta.get("Author")));
    }

    // ---- Litematica ---------------------------------------------------------------------------------

    static StructureFile fromLitematic(Map<String, Object> root) throws IOException {
        Map<String, Object> regions = compound(root, "Regions");
        if (regions.isEmpty()) {
            throw new IOException("Litematic has no regions");
        }
        // Each region's minimum corner in schematic coordinates.
        List<int[]> boxes = new ArrayList<>();
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (Object value : regions.values()) {
            @SuppressWarnings("unchecked")
            Map<String, Object> region = (Map<String, Object>) value;
            int[] pos = xyz(compound(region, "Position"));
            int[] size = xyz(compound(region, "Size"));
            int[] box = new int[6];
            for (int a = 0; a < 3; a++) {
                box[a] = size[a] < 0 ? pos[a] + size[a] + 1 : pos[a];
                box[a + 3] = Math.abs(size[a]);
            }
            boxes.add(box);
            minX = Math.min(minX, box[0]);
            minY = Math.min(minY, box[1]);
            minZ = Math.min(minZ, box[2]);
            maxX = Math.max(maxX, box[0] + box[3]);
            maxY = Math.max(maxY, box[1] + box[4]);
            maxZ = Math.max(maxZ, box[2] + box[5]);
        }
        Builder b = new Builder("litematic", maxX - minX, maxY - minY, maxZ - minZ);
        int r = 0;
        for (Object value : regions.values()) {
            @SuppressWarnings("unchecked")
            Map<String, Object> region = (Map<String, Object>) value;
            int[] box = boxes.get(r++);
            List<String> local = new ArrayList<>();
            for (Object entry : list(region, "BlockStatePalette")) {
                local.add(stateFromCompound(entry));
            }
            Object packed = region.get("BlockStates");
            if (!(packed instanceof long[]) || local.isEmpty()) continue;
            long[] longs = (long[]) packed;
            int bits = Math.max(2, 32 - Integer.numberOfLeadingZeros(local.size() - 1));
            long mask = (1L << bits) - 1;
            int sx = box[3], sy = box[4], sz = box[5];
            long volume = (long) sx * sy * sz;
            if ((volume * bits + 63) / 64 > longs.length) {
                throw new IOException("Litematic region block data is shorter than its size");
            }
            for (long i = 0; i < volume; i++) {
                long startBit = i * bits;
                int startLong = (int) (startBit >> 6);
                int endLong = (int) (((i + 1) * bits - 1) >> 6);
                int offset = (int) (startBit & 63);
                long v = longs[startLong] >>> offset;
                if (startLong != endLong) {
                    v |= longs[endLong] << (64 - offset);
                }
                int id = (int) (v & mask);
                if (id <= 0 || id >= local.size()) continue;
                int x = (int) (i % sx);
                int z = (int) ((i / sx) % sz);
                int y = (int) (i / ((long) sx * sz));
                b.set(box[0] - minX + x, box[1] - minY + y, box[2] - minZ + z, local.get(id));
            }
            Object entities = region.get("Entities");
            b.entities += entities instanceof List ? ((List<?>) entities).size() : 0;
            Object tiles = region.get("TileEntities");
            b.blockEntities += tiles instanceof List ? ((List<?>) tiles).size() : 0;
        }
        if (regions.size() > 1) {
            b.notes.add(regions.size() + " regions were merged into one grid");
        }
        b.dataVersion = num(root.get("MinecraftDataVersion"));
        Map<String, Object> meta = root.get("Metadata") instanceof Map ? compound(root, "Metadata") : new HashMap<String, Object>();
        return b.build(str(meta.get("Name")), str(meta.get("Author")));
    }

    // ---- helpers ------------------------------------------------------------------------------------

    private static final class Builder {
        final String format;
        final int sx, sy, sz;
        final int[] cells;
        final List<String> palette = new ArrayList<>();
        final Map<String, Integer> ids = new HashMap<>();
        final List<String> notes = new ArrayList<>();
        int entities;
        int blockEntities;
        int dataVersion;

        Builder(String format, int sx, int sy, int sz) throws IOException {
            if (sx <= 0 || sy <= 0 || sz <= 0) {
                throw new IOException("Structure size must be positive, got " + sx + "x" + sy + "x" + sz);
            }
            long volume = (long) sx * sy * sz;
            if (volume > MAX_VOLUME) {
                throw new IOException("Structure is " + sx + "x" + sy + "x" + sz + " (" + volume
                        + " cells); the limit is " + MAX_VOLUME + " cells");
            }
            this.format = format;
            this.sx = sx;
            this.sy = sy;
            this.sz = sz;
            this.cells = new int[(int) volume];
            palette.add("minecraft:air");
            ids.put("minecraft:air", 0);
        }

        void set(int x, int y, int z, String state) {
            if (x < 0 || y < 0 || z < 0 || x >= sx || y >= sy || z >= sz || state == null) return;
            String canonical = canonical(state);
            if (isAir(canonical)) return;
            Integer id = ids.get(canonical);
            if (id == null) {
                id = palette.size();
                palette.add(canonical);
                ids.put(canonical, id);
            }
            cells[(y * sz + z) * sx + x] = id;
        }

        StructureFile build(String name, String author) {
            return new StructureFile(format, sx, sy, sz, palette, cells, dataVersion, name, author,
                    entities, blockEntities, notes);
        }
    }

    static boolean isAir(String state) {
        String id = baseId(state);
        return id.equals("minecraft:air") || id.equals("minecraft:cave_air") || id.equals("minecraft:void_air")
                || id.equals("minecraft:structure_void");
    }

    static String baseId(String state) {
        int bracket = state.indexOf('[');
        String id = (bracket < 0 ? state : state.substring(0, bracket)).trim();
        return id.indexOf(':') < 0 ? "minecraft:" + id : id;
    }

    /** {@code name[b=2,a=1]} → {@code minecraft:name[a=1,b=2]}: namespaced, properties sorted. */
    static String canonical(String state) {
        String trimmed = state.trim();
        int bracket = trimmed.indexOf('[');
        String id = baseId(trimmed);
        if (bracket < 0 || !trimmed.endsWith("]")) {
            return id;
        }
        TreeMap<String, String> props = new TreeMap<>();
        for (String pair : trimmed.substring(bracket + 1, trimmed.length() - 1).split(",")) {
            int eq = pair.indexOf('=');
            if (eq > 0) {
                props.put(pair.substring(0, eq).trim(), pair.substring(eq + 1).trim());
            }
        }
        return withProps(id, props);
    }

    private static String withProps(String id, Map<String, String> props) {
        if (props.isEmpty()) {
            return id;
        }
        StringBuilder sb = new StringBuilder(id).append('[');
        boolean first = true;
        for (Map.Entry<String, String> e : props.entrySet()) {
            if (!first) sb.append(',');
            sb.append(e.getKey()).append('=').append(e.getValue());
            first = false;
        }
        return sb.append(']').toString();
    }

    private static String stateFromCompound(Object entry) throws IOException {
        if (!(entry instanceof Map)) {
            throw new IOException("Palette entry is not a compound");
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> tag = (Map<String, Object>) entry;
        // Palette entries are {Name, Properties} up to 1.21 and {id, properties} in newer templates.
        String name = str(tag.containsKey("Name") ? tag.get("Name") : tag.get("id"));
        if (name.isEmpty()) {
            throw new IOException("Palette entry has no Name/id");
        }
        TreeMap<String, String> props = new TreeMap<>();
        Object propsTag = tag.containsKey("Properties") ? tag.get("Properties") : tag.get("properties");
        if (propsTag instanceof Map) {
            @SuppressWarnings("unchecked")
            Map<String, Object> p = (Map<String, Object>) propsTag;
            for (Map.Entry<String, Object> e : p.entrySet()) {
                props.put(e.getKey(), String.valueOf(e.getValue()));
            }
        }
        return withProps(baseId(name), props);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> compound(Map<String, Object> parent, String key) throws IOException {
        Object v = parent.get(key);
        if (v == null) {
            return new LinkedHashMap<>();
        }
        if (!(v instanceof Map)) {
            throw new IOException("Expected compound " + key);
        }
        return (Map<String, Object>) v;
    }

    @SuppressWarnings("unchecked")
    private static List<Object> list(Map<String, Object> parent, String key) {
        Object v = parent.get(key);
        return v instanceof List ? (List<Object>) v : new ArrayList<Object>();
    }

    private static int[] intTriple(Object v, String what) throws IOException {
        if (v instanceof int[] && ((int[]) v).length == 3) {
            return (int[]) v;
        }
        if (v instanceof List && ((List<?>) v).size() == 3) {
            List<?> l = (List<?>) v;
            return new int[]{num(l.get(0)), num(l.get(1)), num(l.get(2))};
        }
        throw new IOException("Expected three integers for " + what);
    }

    private static int[] xyz(Map<String, Object> tag) {
        return new int[]{num(tag.get("x")), num(tag.get("y")), num(tag.get("z"))};
    }

    private static int num(Object v) {
        return v instanceof Number ? ((Number) v).intValue() : 0;
    }

    private static int unsignedShort(Object v) {
        if (v instanceof Short) {
            return ((Short) v) & 0xffff;
        }
        return num(v);
    }

    private static String str(Object v) {
        return v instanceof String ? (String) v : "";
    }
}
