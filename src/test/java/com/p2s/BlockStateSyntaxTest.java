package com.p2s;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Pure-Java BlockState syntax and bracket transformation tests (run unconditionally on all MC versions). */
class BlockStateSyntaxTest {
    @Test
    void extractsBaseBlockIdAndExplicitPropertyKeys() {
        assertEquals("minecraft:oak_stairs", BlockStateSupport.extractBaseBlockId("minecraft:oak_stairs[facing=east,half=top]"));
        assertEquals("oak_stairs", BlockStateSupport.extractBaseBlockId("  oak_stairs  "));
        assertEquals("minecraft:chest", BlockStateSupport.extractBaseBlockId("minecraft:chest[facing=north]{Items:[]}"));

        Set<String> keys = BlockStateSupport.extractExplicitPropertyKeys("minecraft:oak_stairs[facing = east, half = top]");
        assertEquals(P2SBackport.setOf("facing", "half"), keys);
        assertTrue(BlockStateSupport.extractExplicitPropertyKeys("minecraft:stone").isEmpty());
    }

    @Test
    void transformsInlineBracketPropertiesForAllVersions() {
        assertEquals("minecraft:oak_stairs[facing=east,half=top]",
                BlockStateSupport.transformBracketFallbackRotateY("minecraft:oak_stairs[facing=north,half=top]", 1));
        assertEquals("minecraft:oak_log[axis=z]",
                BlockStateSupport.transformBracketFallbackRotateY("minecraft:oak_log[axis=x]", 1));
        assertEquals("minecraft:cobblestone_wall[east=true,south=false]",
                BlockStateSupport.transformBracketFallbackMirror("minecraft:cobblestone_wall[west=true,south=false]", "x"));
        assertEquals("minecraft:oak_stairs[facing=west,half=top]",
                BlockStateSupport.transformBracketFallbackMirror("minecraft:oak_stairs[facing=east,half=top]", "x"));
        assertEquals("minecraft:oak_slab[type=top]",
                BlockStateSupport.transformBracketFallbackMirror("minecraft:oak_slab[type=bottom]", "y"));
    }
}
