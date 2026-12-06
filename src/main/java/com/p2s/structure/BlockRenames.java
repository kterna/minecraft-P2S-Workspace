package com.p2s.structure;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Block IDs that Mojang renamed without changing the block, so a structure saved in one version can still be placed
 * in another. Each group lists every name the block has had; lookups go both ways (an old file into a new game and
 * a new file into an old game).
 */
public final class BlockRenames {
    private static final String[][] GROUPS = {
            {"minecraft:iron_chain", "minecraft:chain"},          // 1.21.9
            {"minecraft:short_grass", "minecraft:grass"},         // 1.20.3
            {"minecraft:dirt_path", "minecraft:grass_path"},      // 1.17
            {"minecraft:oak_sign", "minecraft:sign"},             // 1.14
            {"minecraft:oak_wall_sign", "minecraft:wall_sign"},   // 1.14
    };
    private static final Map<String, List<String>> ALTERNATIVES = new HashMap<>();

    static {
        for (String[] group : GROUPS) {
            for (String name : group) {
                List<String> others = new ArrayList<>();
                for (String other : group) {
                    if (!other.equals(name)) {
                        others.add(other);
                    }
                }
                ALTERNATIVES.put(name, Collections.unmodifiableList(others));
            }
        }
    }

    private BlockRenames() {
    }

    /** Other names of {@code blockId} (without properties), or an empty list. */
    public static List<String> alternatives(String blockId) {
        List<String> found = blockId == null ? null : ALTERNATIVES.get(blockId);
        return found == null ? Collections.<String>emptyList() : found;
    }

    /** {@code state} with its block ID replaced by {@code newId}, keeping any {@code [properties]}. */
    public static String withId(String state, String newId) {
        int bracket = state.indexOf('[');
        return bracket < 0 ? newId : newId + state.substring(bracket);
    }
}
