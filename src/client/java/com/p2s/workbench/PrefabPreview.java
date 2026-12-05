package com.p2s.workbench;

import com.p2s.BlockStateSupport;
import com.p2s.PrefabEngine;
import com.p2s.StructurePatchEngine;
import com.p2s.WorkspaceTomlCodec;
import com.p2s.compat.P2SGameCompat;
import net.minecraft.world.level.block.state.BlockState;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Renders a prefab document without placing any blocks in the player's world. */
final class PrefabPreview {
    static final int EDGE = 384;
    private static final double[] TOP_X = {0, 0, 1, 1};
    private static final double[] TOP_Z = {0, 1, 1, 0};

    private static final class Cell {
        final double x, y, z;
        final boolean slabTop, slabBottom;
        final int color;

        Cell(double x, double y, double z, BlockState state, int color) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.color = color;
            String specification = BlockStateSupport.formatCanonical(state);
            slabTop = specification.contains("_slab[") && specification.contains("type=top");
            slabBottom = specification.contains("_slab[") && specification.contains("type=bottom");
        }

        double depth() {
            return x + z + y;
        }
    }

    private PrefabPreview() {}

    static int[] render(String raw, int quarterTurns) {
        PrefabEngine.PrefabDocument prefab = PrefabEngine.parsePrefabToml(raw);
        WorkspaceTomlCodec.WorkspaceTomlDocument workspace = new WorkspaceTomlCodec.WorkspaceTomlDocument();
        workspace.palette.putAll(prefab.palette);
        // Prefabs may write "key[prop=value]" (palette key plus state overrides), which only place_prefab
        // understands; resolve those to plain block states the way placement does.
        for (WorkspaceTomlCodec.WorkspacePart part : prefab.parts) {
            if (part == null || part.actions == null) continue;
            for (WorkspaceTomlCodec.WorkspaceAction action : part.actions) {
                if (action != null && action.block != null && !prefab.palette.containsKey(action.block.trim())) {
                    action.block = PrefabEngine.resolveBlockExpression(action.block, prefab.palette);
                }
            }
        }
        workspace.parts.addAll(prefab.parts);
        Map<StructurePatchEngine.Int3, BlockState> blocks = StructurePatchEngine.materialize(
                WorkspaceTomlCodec.toScript(workspace), PrefabEngine.MAX_EXTRACT_VOLUME);
        Map<BlockState, Integer> colors = new HashMap<>();
        List<Cell> cells = new ArrayList<>();
        double minX = Double.POSITIVE_INFINITY, maxX = Double.NEGATIVE_INFINITY;
        double minY = Double.POSITIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY;
        for (Map.Entry<StructurePatchEngine.Int3, BlockState> entry : blocks.entrySet()) {
            BlockState state = entry.getValue();
            if (state.isAir()) continue;
            StructurePatchEngine.Int3 pos = entry.getKey();
            double x = pos.x();
            double z = pos.z();
            for (int i = 0; i < quarterTurns; i++) {
                double previousX = x;
                x = -z - 1;
                z = previousX;
            }
            cells.add(new Cell(x, pos.y(), z, state, colors.computeIfAbsent(state, PrefabPreview::blockColor)));
            minX = Math.min(minX, x - z - 1);
            maxX = Math.max(maxX, x - z + 1);
            minY = Math.min(minY, (x + z) * 0.5 - pos.y() - 1);
            maxY = Math.max(maxY, (x + z) * 0.5 - pos.y() + 1);
        }
        if (cells.isEmpty()) return null;
        cells.sort(Comparator.comparingDouble(Cell::depth).thenComparingDouble(c -> c.y));
        double scale = (EDGE - 28.0) / Math.max(maxX - minX, maxY - minY);
        double offsetX = (EDGE - (minX + maxX) * scale) * 0.5;
        double offsetY = (EDGE - (minY + maxY) * scale) * 0.5;
        BufferedImage image = new BufferedImage(EDGE, EDGE, BufferedImage.TYPE_INT_ARGB);
        Graphics2D gfx = image.createGraphics();
        try {
            gfx.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
            int[] px = new int[4], py = new int[4];
            for (Cell cell : cells) {
                double bottom = cell.y + (cell.slabTop ? 0.5 : 0);
                double top = cell.y + (cell.slabBottom ? 0.5 : 1);
                // Camera sees the positive X and Z faces and the top.
                for (int face = 0; face < 3; face++) {
                    for (int i = 0; i < 4; i++) {
                        double x = cell.x + (face == 0 ? TOP_X[i] : face == 1 ? 1 : i < 2 ? 0 : 1);
                        double z = cell.z + (face == 0 ? TOP_Z[i] : face == 1 ? i < 2 ? 0 : 1 : 1);
                        double y = face == 0 || i == 1 || i == 2 ? top : bottom;
                        px[i] = (int) Math.round(offsetX + (x - z) * scale);
                        py[i] = (int) Math.round(offsetY + ((x + z) * 0.5 - y) * scale);
                    }
                    gfx.setColor(shade(cell.color, face == 0 ? 1.0 : face == 1 ? 0.76 : 0.59));
                    gfx.fillPolygon(px, py, 4);
                }
            }
        } finally {
            gfx.dispose();
        }
        return image.getRGB(0, 0, EDGE, EDGE, null, 0, EDGE);
    }

    private static Color shade(int rgb, double scale) {
        return new Color((int) (((rgb >> 16) & 255) * scale),
                (int) (((rgb >> 8) & 255) * scale), (int) ((rgb & 255) * scale));
    }

    private static int blockColor(BlockState state) {
        String id = P2SGameCompat.blockId(state);
        String path = id.substring(id.indexOf(':') + 1);
        if (path.contains("oxidized") || path.contains("weathered_copper") || path.contains("prismarine")) return 0x62a591;
        if (path.contains("copper") || path.contains("granite") || path.equals("terracotta")) return 0xb27654;
        if (path.contains("lantern") || path.contains("gold") || path.contains("glowstone")) return 0xf2c454;
        if (path.contains("glass") || path.contains("ice")) return 0x88b7c8;
        if (path.contains("sandstone") || path.contains("birch")) return 0xddc69a;
        if (path.contains("quartz") || path.contains("calcite") || path.contains("diorite")) return 0xdcd7ce;
        if (path.contains("deepslate") || path.contains("blackstone")) return 0x606371;
        if (path.contains("brick") && !path.contains("stone") && !path.contains("mud")) return 0xa45b4c;
        if (path.contains("cherry")) return 0xce9d98;
        if (path.contains("crimson")) return 0x7b3e58;
        if (path.contains("warped")) return 0x5a9a91;
        if (path.contains("jungle") || path.contains("acacia")) return 0xa97551;
        if (path.contains("oak") || path.contains("spruce") || path.contains("wood") || path.contains("barrel")) {
            return path.contains("dark_oak") ? 0x725039 : path.contains("spruce") ? 0x916941 : 0xb08b5d;
        }
        if (path.contains("leaves") || path.contains("grass") || path.contains("moss")) return 0x7d9953;
        if (path.contains("water")) return 0x568bb8;
        if (path.startsWith("white_")) return 0xe4dfd4;
        if (path.startsWith("black_")) return 0x41404a;
        if (path.startsWith("blue_") || path.startsWith("cyan_")) return 0x648cac;
        if (path.startsWith("red_")) return 0xb6514a;
        if (path.startsWith("green_") || path.startsWith("lime_")) return 0x749353;
        return 0xa39f99;
    }
}
