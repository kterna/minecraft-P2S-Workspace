package com.p2s.workbench;

import com.p2s.TestBootstrap;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Every built-in prefab must render a knowledge-hub preview in all four rotations. */
class PrefabPreviewTest {
    private static final List<String> BUILTIN_IDS = Arrays.asList(
            "windows/medieval-bay-window",
            "doors/arch-oak-entry",
            "roofs/gable-truss-7w",
            "lamps/street-lamp-post",
            "fences/stone-pillar-wall",
            "furniture/fireplace-hearth",
            "gates/japanese-torii-gate");

    @Test
    void builtinPrefabsRenderPreview() throws Exception {
        Assumptions.assumeTrue(TestBootstrap.tryEnsureBootstrapped(), "Minecraft registries unavailable");
        for (String id : BUILTIN_IDS) {
            String raw = read("/p2s_default_prefabs/" + id + ".toml");
            for (int turns = 0; turns < 4; turns++) {
                int[] pixels = PrefabPreview.render(raw, turns);
                assertNotNull(pixels, id + " rotation " + turns);
                int opaque = 0;
                for (int argb : pixels) {
                    if ((argb >>> 24) != 0) opaque++;
                }
                assertTrue(opaque > 500, id + " rotation " + turns + " drew only " + opaque + " pixels");
            }
        }
    }

    @Test
    void builtinPrefabsHaveTranslatedNames() throws Exception {
        for (String lang : Arrays.asList("en_us", "zh_cn")) {
            com.google.gson.JsonObject keys = com.google.gson.JsonParser.parseString(
                    read("/assets/prompt2structure/lang/" + lang + ".json")).getAsJsonObject();
            for (String id : BUILTIN_IDS) {
                String base = "prefab.p2s." + id.replace('/', '.');
                assertTrue(keys.has(base + ".name"), lang + " misses " + base + ".name");
                assertTrue(keys.has(base + ".description"), lang + " misses " + base + ".description");
                String category = id.substring(0, id.indexOf('/'));
                assertTrue(keys.has("screen.p2s.wb.knowledge.prefab_cat_" + category),
                        lang + " misses category label " + category);
            }
        }
    }

    private static String read(String resource) throws Exception {
        try (InputStream in = PrefabPreviewTest.class.getResourceAsStream(resource)) {
            assertNotNull(in, resource);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }
}
