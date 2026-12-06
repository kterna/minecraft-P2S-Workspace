package com.p2s.structure;

import com.p2s.WorkspaceTomlCodec;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class StructureFileTest {

    // ---- tiny NBT writer for fixtures -----------------------------------------------------------

    private static byte[] nbt(Map<String, Object> root, boolean gzip) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(gzip ? new GZIPOutputStream(bytes) : bytes)) {
            out.writeByte(10);
            out.writeUTF("");
            writePayload(out, root);
        }
        return bytes.toByteArray();
    }

    private static int type(Object v) {
        if (v instanceof Byte) return 1;
        if (v instanceof Short) return 2;
        if (v instanceof Integer) return 3;
        if (v instanceof Long) return 4;
        if (v instanceof byte[]) return 7;
        if (v instanceof String) return 8;
        if (v instanceof List) return 9;
        if (v instanceof Map) return 10;
        if (v instanceof int[]) return 11;
        if (v instanceof long[]) return 12;
        throw new IllegalArgumentException(String.valueOf(v));
    }

    @SuppressWarnings("unchecked")
    private static void writePayload(DataOutputStream out, Object v) throws IOException {
        switch (type(v)) {
            case 1: out.writeByte((Byte) v); break;
            case 2: out.writeShort((Short) v); break;
            case 3: out.writeInt((Integer) v); break;
            case 4: out.writeLong((Long) v); break;
            case 7: out.writeInt(((byte[]) v).length); out.write((byte[]) v); break;
            case 8: out.writeUTF((String) v); break;
            case 9: {
                List<Object> list = (List<Object>) v;
                out.writeByte(list.isEmpty() ? 0 : type(list.get(0)));
                out.writeInt(list.size());
                for (Object o : list) writePayload(out, o);
                break;
            }
            case 10: {
                for (Map.Entry<String, Object> e : ((Map<String, Object>) v).entrySet()) {
                    out.writeByte(type(e.getValue()));
                    out.writeUTF(e.getKey());
                    writePayload(out, e.getValue());
                }
                out.writeByte(0);
                break;
            }
            case 11: out.writeInt(((int[]) v).length); for (int i : (int[]) v) out.writeInt(i); break;
            case 12: out.writeInt(((long[]) v).length); for (long l : (long[]) v) out.writeLong(l); break;
            default: throw new IllegalStateException();
        }
    }

    private static Map<String, Object> map(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    private static Map<String, Object> state(String name, Object... props) {
        return props.length == 0 ? map("Name", name) : map("Name", name, "Properties", map(props));
    }

    // ---- tests -----------------------------------------------------------------------------------

    @Test
    void litematicBitPackingSpansLongsAndNegativeSizesAreNormalised() throws Exception {
        // 5 palette entries → 3 bits per cell, so cells straddle long boundaries (21 per long, 1 bit left over).
        int sx = 5, sy = 3, sz = 4;
        int volume = sx * sy * sz;
        int[] ids = new int[volume];
        for (int i = 0; i < volume; i++) ids[i] = i % 5;
        long[] packed = new long[(volume * 3 + 63) / 64];
        for (int i = 0; i < volume; i++) {
            long bit = (long) i * 3;
            int idx = (int) (bit >> 6);
            int off = (int) (bit & 63);
            packed[idx] |= ((long) ids[i]) << off;
            if (off + 3 > 64) packed[idx + 1] |= ((long) ids[i]) >>> (64 - off);
        }
        List<Object> palette = new ArrayList<>(Arrays.asList(
                state("minecraft:air"), state("minecraft:stone"),
                state("minecraft:oak_stairs", "half", "bottom", "facing", "east"),
                state("minecraft:glass"), state("minecraft:dirt")));
        Map<String, Object> region = map(
                "Position", map("x", 10, "y", 0, "z", 10),
                // Negative x size: the region extends towards -x from Position.
                "Size", map("x", -sx, "y", sy, "z", sz),
                "BlockStatePalette", palette,
                "BlockStates", packed,
                "Entities", new ArrayList<>(Arrays.asList(map("id", "minecraft:item_frame"))),
                "TileEntities", new ArrayList<>());
        Map<String, Object> root = map("Version", 6, "MinecraftDataVersion", 3700,
                "Metadata", map("Name", "test", "Author", "me"),
                "Regions", map("main", region));
        StructureFile file = StructureFile.read(new ByteArrayInputStream(nbt(root, true)), "x.litematic");
        assertEquals("litematic", file.format);
        assertEquals(sx, file.sizeX);
        assertEquals(sy, file.sizeY);
        assertEquals(sz, file.sizeZ);
        assertEquals("test", file.name);
        assertEquals(1, file.entityCount);
        for (int i = 0; i < volume; i++) {
            int x = i % sx, z = (i / sx) % sz, y = i / (sx * sz);
            String expected = ((String) ((Map<?, ?>) palette.get(ids[i])).get("Name"));
            String actual = file.stateAt(x, y, z);
            if (ids[i] == 0) {
                assertEquals("minecraft:air", actual);
            } else {
                assertTrue(actual.startsWith(expected), i + ": " + actual);
            }
        }
        // Properties are canonical (sorted).
        assertTrue(file.palette.contains("minecraft:oak_stairs[facing=east,half=bottom]"), file.palette.toString());
    }

    @Test
    void spongeV2VarintsAboveOneByteDecode() throws Exception {
        Map<String, Object> paletteTag = new LinkedHashMap<>();
        paletteTag.put("minecraft:air", 0);
        for (int i = 1; i < 200; i++) paletteTag.put("minecraft:stone_" + i, i);
        int w = 3, h = 2, l = 2;
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        int[] values = {0, 1, 150, 199, 127, 128, 5, 0, 0, 3, 130, 2};
        for (int v : values) {
            while ((v & ~0x7f) != 0) {
                data.write((v & 0x7f) | 0x80);
                v >>>= 7;
            }
            data.write(v);
        }
        Map<String, Object> root = map("Version", 2, "DataVersion", 2586,
                "Width", (short) w, "Height", (short) h, "Length", (short) l,
                "Palette", paletteTag, "BlockData", data.toByteArray());
        StructureFile file = StructureFile.read(new ByteArrayInputStream(nbt(map("Schematic", root), false)), "a.schem");
        assertEquals("sponge-v2", file.format);
        for (int i = 0; i < values.length; i++) {
            int x = i % w, z = (i / w) % l, y = i / (w * l);
            String expected = values[i] == 0 ? "minecraft:air" : "minecraft:stone_" + values[i];
            assertEquals(expected, file.stateAt(x, y, z), "cell " + i);
        }
    }

    @Test
    void vanillaJigsawsBecomeTheirFinalState() throws Exception {
        Map<String, Object> root = map(
                "DataVersion", 3700,
                "size", new ArrayList<>(Arrays.asList(2, 1, 1)),
                "palette", new ArrayList<>(Arrays.asList(state("minecraft:jigsaw", "orientation", "up_north"),
                        state("minecraft:chest", "facing", "north"))),
                "blocks", new ArrayList<>(Arrays.asList(
                        map("state", 0, "pos", new ArrayList<>(Arrays.asList(0, 0, 0)),
                                "nbt", map("final_state", "minecraft:oak_planks")),
                        map("state", 1, "pos", new ArrayList<>(Arrays.asList(1, 0, 0)),
                                "nbt", map("LootTable", "x")))),
                "entities", new ArrayList<>());
        StructureFile file = StructureFile.read(new ByteArrayInputStream(nbt(root, true)), "a.nbt");
        assertEquals("minecraft:oak_planks", file.stateAt(0, 0, 0));
        assertEquals("minecraft:chest[facing=north]", file.stateAt(1, 0, 0));
        assertEquals(1, file.blockEntityCount);
    }

    @Test
    void realVanillaTemplatesDecodeAndConvertCompactly() throws Exception {
        String[] candidates = {
                "data/minecraft/structure/village/plains/houses/plains_small_house_1.nbt",
                "data/minecraft/structures/village/plains/houses/plains_small_house_1.nbt",
                "data/minecraft/structure/igloo/top.nbt",
                "data/minecraft/structures/igloo/top.nbt"};
        int decoded = 0;
        for (String path : candidates) {
            try (InputStream in = StructureFileTest.class.getClassLoader().getResourceAsStream(path)) {
                if (in == null) continue;
                StructureFile file = StructureFile.read(in, path);
                int nonAir = file.nonAirCount();
                assertTrue(nonAir > 20, path + " has " + nonAir + " blocks");
                StructureImport.Result result = StructureImport.convert(file, null, null, new int[]{4, 0, 4}, "layer", s -> s);
                assertEquals(nonAir, result.importedBlocks, path);
                assertTrue(result.actionCount < nonAir, path + ": " + result.actionCount + " actions for " + nonAir + " blocks");
                String toml = WorkspaceTomlCodec.write(result.document);
                WorkspaceTomlCodec.WorkspaceTomlDocument back = WorkspaceTomlCodec.parse(toml);
                assertEquals(result.document.parts.size(), back.parts.size());
                assertEquals(result.document.palette, back.palette);
                decoded++;
            }
        }
        org.junit.jupiter.api.Assumptions.assumeTrue(decoded > 0, "no vanilla structure templates on the test classpath");
    }

    @Test
    void conversionCropsOffsetsAndReportsUnknownBlocks() throws Exception {
        Map<String, Object> root = map(
                "size", new ArrayList<>(Arrays.asList(4, 2, 3)),
                "palette", new ArrayList<>(Arrays.asList(state("minecraft:stone"), state("minecraft:future_block"))),
                "blocks", new ArrayList<>(),
                "entities", new ArrayList<>());
        @SuppressWarnings("unchecked")
        List<Object> blocks = (List<Object>) root.get("blocks");
        for (int x = 0; x < 4; x++) for (int z = 0; z < 3; z++) {
            blocks.add(map("state", 0, "pos", new ArrayList<>(Arrays.asList(x, 0, z))));
        }
        blocks.add(map("state", 1, "pos", new ArrayList<>(Arrays.asList(2, 1, 1))));
        StructureFile file = StructureFile.read(new ByteArrayInputStream(nbt(root, false)), "a.nbt");

        StructureImport.Result whole = StructureImport.convert(file, null, null, new int[]{10, 5, 20}, "layer",
                s -> s.contains("future") ? null : s);
        assertEquals(12, whole.importedBlocks);
        assertEquals(1, whole.actionCount, "the 4x3 floor merges into one box");
        WorkspaceTomlCodec.WorkspaceAction box = whole.document.parts.get(0).actions.get(0);
        assertEquals(Arrays.asList(10, 5, 20), box.from);
        assertEquals(Arrays.asList(13, 5, 22), box.to);
        assertEquals("stone", box.block);
        assertEquals("minecraft:stone", whole.document.palette.get("stone"));
        assertEquals(Integer.valueOf(1), whole.skipped.get("minecraft:future_block"));

        StructureImport.Result cropped = StructureImport.convert(file, new int[]{1, 0, 1}, new int[]{1, 0, 1},
                new int[]{0, 0, 0}, "c", s -> s);
        assertEquals(1, cropped.importedBlocks);
        assertEquals("points", cropped.document.parts.get(0).actions.get(0).type);
        assertEquals("c_y0", cropped.document.parts.get(0).name);
    }

    @Test
    void legacyNumericSchematicsAreRejectedWithAHint() throws Exception {
        Map<String, Object> root = map("Width", (short) 1, "Height", (short) 1, "Length", (short) 1,
                "Materials", "Alpha", "Blocks", new byte[]{1}, "Data", new byte[]{0});
        IOException ex = assertThrows(IOException.class,
                () -> StructureFile.read(new ByteArrayInputStream(nbt(root, true)), "old.schematic"));
        assertTrue(ex.getMessage().contains("MCEdit"), ex.getMessage());
    }

    @Test
    void renamedBlocksResolveBothWaysAndKeepTheirProperties() {
        assertEquals(Arrays.asList("minecraft:chain"), BlockRenames.alternatives("minecraft:iron_chain"));
        assertEquals(Arrays.asList("minecraft:iron_chain"), BlockRenames.alternatives("minecraft:chain"));
        assertEquals(Arrays.asList("minecraft:short_grass"), BlockRenames.alternatives("minecraft:grass"));
        assertTrue(BlockRenames.alternatives("minecraft:stone").isEmpty());
        assertEquals("minecraft:iron_chain[axis=y,waterlogged=false]",
                BlockRenames.withId("minecraft:chain[axis=y,waterlogged=false]", "minecraft:iron_chain"));
        assertEquals("minecraft:dirt_path", BlockRenames.withId("minecraft:grass_path", "minecraft:dirt_path"));
    }
}
