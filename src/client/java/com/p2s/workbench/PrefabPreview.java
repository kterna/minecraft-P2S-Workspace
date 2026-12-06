package com.p2s.workbench;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.p2s.BlockStateSupport;
import com.p2s.PrefabEngine;
import com.p2s.StructurePatchEngine;
import com.p2s.WorkspaceTomlCodec;
import net.minecraft.world.level.block.state.BlockState;

import javax.imageio.ImageIO;
import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Renders a prefab document as a textured isometric picture without placing any blocks.
 * Block textures and plant/cross models come from the vanilla blockstate and model JSON in the game jar (plain
 * resource reads, identical on every supported version); block shapes (stairs, slabs, panes, fences, walls, doors,
 * trapdoors, plants, ...) are approximated from the block id and state properties. When a texture cannot be found
 * (unit tests, modded blocks) the block falls back to a flat material color.
 */
final class PrefabPreview {
    static final int EDGE = 512;
    private static final double SHADE_TOP = 1.0;
    private static final double SHADE_EAST = 0.8;
    private static final double SHADE_SOUTH = 0.62;

    private PrefabPreview() {}

    // ------------------------------------------------------------------ block description

    /** One axis-aligned box inside a cell, in 0..1 block units. */
    private static final class Box {
        final double x0, y0, z0, x1, y1, z1;

        Box(double x0, double y0, double z0, double x1, double y1, double z1) {
            this.x0 = x0; this.y0 = y0; this.z0 = z0; this.x1 = x1; this.y1 = y1; this.z1 = z1;
        }

        static Box px(double x0, double y0, double z0, double x1, double y1, double z1) {
            return new Box(x0 / 16, y0 / 16, z0 / 16, x1 / 16, y1 / 16, z1 / 16);
        }

        /** Quarter turn about the cell's vertical center line, matching the cell rotation (x, z) -> (-z - 1, x). */
        Box rotated() {
            return new Box(1 - z1, y0, x0, 1 - z0, y1, x1);
        }

        boolean full() {
            return x0 <= 0 && y0 <= 0 && z0 <= 0 && x1 >= 1 && y1 >= 1 && z1 >= 1;
        }
    }

    /** Parsed block: id path, properties, shape boxes and textures. */
    private static final class Cell {
        final int x, y, z;
        final String path;
        final Map<String, String> props;
        List<Box> boxes;
        Textures textures;
        boolean opaqueFull;
        boolean axisSwapped;

        Cell(int x, int y, int z, String path, Map<String, String> props) {
            this.x = x; this.y = y; this.z = z; this.path = path; this.props = props;
        }
    }

    private static final class Texture {
        final int size;
        final int[] argb;
        final boolean translucent;

        Texture(int size, int[] argb) {
            this.size = size;
            this.argb = argb;
            boolean t = false;
            for (int p : argb) {
                if ((p >>> 24) < 250) { t = true; break; }
            }
            this.translucent = t;
        }

        static Texture flat(int rgb) {
            return new Texture(1, new int[]{0xFF000000 | rgb});
        }

        int sample(double u, double v) {
            int i = Math.min(size - 1, Math.max(0, (int) (u * size)));
            int j = Math.min(size - 1, Math.max(0, (int) (v * size)));
            return argb[j * size + i];
        }
    }

    private static final class Textures {
        final Texture top;
        final Texture side;
        final Texture bottom;
        final boolean cross;

        Textures(Texture top, Texture side, Texture bottom, boolean cross) {
            this.top = top; this.side = side; this.bottom = bottom; this.cross = cross;
        }
    }

    // ------------------------------------------------------------------ rendering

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

        // 1. Parse cells in prefab space (connections look at prefab-space neighbours).
        Map<Long, Cell> byPos = new HashMap<>();
        List<Cell> cells = new ArrayList<>();
        for (Map.Entry<StructurePatchEngine.Int3, BlockState> entry : blocks.entrySet()) {
            BlockState state = entry.getValue();
            if (state == null || state.isAir()) continue;
            String spec = BlockStateSupport.formatCanonical(state);
            int bracket = spec.indexOf('[');
            String id = bracket < 0 ? spec : spec.substring(0, bracket);
            Map<String, String> props = new HashMap<>();
            if (bracket >= 0 && spec.endsWith("]")) {
                for (String pair : spec.substring(bracket + 1, spec.length() - 1).split(",")) {
                    int eq = pair.indexOf('=');
                    if (eq > 0) props.put(pair.substring(0, eq).trim(), pair.substring(eq + 1).trim());
                }
            }
            String path = id.substring(id.indexOf(':') + 1);
            StructurePatchEngine.Int3 pos = entry.getKey();
            Cell cell = new Cell(pos.x(), pos.y(), pos.z(), path, props);
            cells.add(cell);
            byPos.put(key(cell.x, cell.y, cell.z), cell);
        }
        if (cells.isEmpty()) return null;
        for (Cell cell : cells) {
            cell.textures = textures(cell.path, cell.props);
            cell.boxes = shape(cell, byPos);
        }
        for (Cell cell : cells) {
            cell.opaqueFull = cell.boxes.size() == 1 && cell.boxes.get(0).full() && !cell.textures.cross
                    && !cell.textures.side.translucent && !cell.textures.top.translucent;
        }

        // 2. Rotate into view space.
        int turns = ((quarterTurns % 4) + 4) % 4;
        Map<Long, Cell> view = new HashMap<>();
        List<Cell> viewCells = new ArrayList<>();
        for (Cell cell : cells) {
            int x = cell.x, z = cell.z;
            List<Box> boxes = cell.boxes;
            for (int i = 0; i < turns; i++) {
                int px = x;
                x = -z - 1;
                z = px;
                List<Box> next = new ArrayList<>(boxes.size());
                for (Box b : boxes) next.add(b.rotated());
                boxes = next;
            }
            Cell rotated = new Cell(x, cell.y, z, cell.path, cell.props);
            rotated.boxes = boxes;
            rotated.textures = cell.textures;
            rotated.opaqueFull = cell.opaqueFull;
            rotated.axisSwapped = (turns & 1) == 1;
            viewCells.add(rotated);
            view.put(key(x, cell.y, z), rotated);
        }

        // 3. Fit the projection: screen x = (x - z), screen y = (x + z) / 2 - y.
        double minX = Double.POSITIVE_INFINITY, maxX = Double.NEGATIVE_INFINITY;
        double minY = Double.POSITIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY;
        for (Cell c : viewCells) {
            minX = Math.min(minX, c.x - c.z - 1);
            maxX = Math.max(maxX, c.x - c.z + 1);
            minY = Math.min(minY, (c.x + c.z) * 0.5 - c.y - 1);
            maxY = Math.max(maxY, (c.x + c.z) * 0.5 - c.y + 1);
        }
        double scale = (EDGE - 24.0) / Math.max(maxX - minX, maxY - minY);
        double offsetX = (EDGE - (minX + maxX) * scale) * 0.5;
        double offsetY = (EDGE - (minY + maxY) * scale) * 0.5;
        // Texels per block edge: full 16 when blocks are big on screen, fewer when they are tiny.
        int texels = Math.max(2, Math.min(16, (int) Math.round(scale * 0.7)));

        // 4. Painter's order: far cells first (smaller x + z + y), boxes inside a cell far to near.
        viewCells.sort((a, b) -> {
            int da = a.x + a.z + a.y, db = b.x + b.z + b.y;
            if (da != db) return Integer.compare(da, db);
            return Integer.compare(a.y, b.y);
        });

        BufferedImage image = new BufferedImage(EDGE, EDGE, BufferedImage.TYPE_INT_ARGB);
        Graphics2D gfx = image.createGraphics();
        try {
            gfx.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
            gfx.setComposite(AlphaComposite.SrcOver);
            Projector projector = new Projector(gfx, scale, offsetX, offsetY, texels);
            for (Cell cell : viewCells) {
                List<Box> boxes = new ArrayList<>(cell.boxes);
                boxes.sort((a, b) -> Double.compare(a.x0 + a.z0 + a.y0 + a.x1 + a.z1 + a.y1,
                        b.x0 + b.z0 + b.y0 + b.x1 + b.z1 + b.y1));
                for (Box box : boxes) {
                    drawBox(projector, cell, box, view);
                }
            }
        } finally {
            gfx.dispose();
        }
        return image.getRGB(0, 0, EDGE, EDGE, null, 0, EDGE);
    }

    private static long key(int x, int y, int z) {
        return (((long) x & 0x1FFFFF) << 42) | (((long) y & 0x1FFFFF) << 21) | ((long) z & 0x1FFFFF);
    }

    private static boolean hides(Map<Long, Cell> view, int x, int y, int z) {
        Cell n = view.get(key(x, y, z));
        return n != null && n.opaqueFull;
    }

    private static final class Projector {
        final Graphics2D gfx;
        final double scale, offsetX, offsetY;
        final int texels;

        Projector(Graphics2D gfx, double scale, double offsetX, double offsetY, int texels) {
            this.gfx = gfx; this.scale = scale; this.offsetX = offsetX; this.offsetY = offsetY; this.texels = texels;
        }

        double sx(double x, double z) {
            return offsetX + (x - z) * scale;
        }

        double sy(double x, double y, double z) {
            return offsetY + ((x + z) * 0.5 - y) * scale;
        }
    }

    private static void drawBox(Projector p, Cell cell, Box b, Map<Long, Cell> view) {
        boolean cross = cell.textures.cross;
        boolean axisX = "x".equals(cell.props.get("axis"));
        boolean axisZ = "z".equals(cell.props.get("axis"));
        if (cell.axisSwapped) {
            boolean t = axisX; axisX = axisZ; axisZ = t;
        }
        Texture end = cell.textures.top;
        Texture side = cell.textures.side;
        // East (+x) face
        if (b.y1 > b.y0 && b.z1 > b.z0 && !(b.x1 >= 1 && hides(view, cell.x + 1, cell.y, cell.z))) {
            drawFace(p, cell, axisX ? end : side, SHADE_EAST, 1, b);
        }
        // South (+z) face
        if (b.y1 > b.y0 && b.x1 > b.x0 && !(b.z1 >= 1 && hides(view, cell.x, cell.y, cell.z + 1))) {
            drawFace(p, cell, axisZ ? end : side, SHADE_SOUTH, 2, b);
        }
        // Top face
        if (!cross && b.x1 > b.x0 && b.z1 > b.z0 && !(b.y1 >= 1 && hides(view, cell.x, cell.y + 1, cell.z))) {
            drawFace(p, cell, (axisX || axisZ) ? side : end, SHADE_TOP, 0, b);
        }
    }

    /** face 0 = top (y = y1), 1 = east (x = x1), 2 = south (z = z1). Texture is UV-locked to block coordinates. */
    private static void drawFace(Projector p, Cell cell, Texture tex, double shade, int face, Box b) {
        double ua, ub, va, vb;
        if (face == 0) { ua = b.x0; ub = b.x1; va = b.z0; vb = b.z1; }
        else if (face == 1) { ua = 1 - b.z1; ub = 1 - b.z0; va = 1 - b.y1; vb = 1 - b.y0; }
        else { ua = b.x0; ub = b.x1; va = 1 - b.y1; vb = 1 - b.y0; }
        int n = tex.size == 1 ? 1 : p.texels;
        int i0 = (int) Math.floor(ua * n + 1e-9), i1 = (int) Math.ceil(ub * n - 1e-9);
        int j0 = (int) Math.floor(va * n + 1e-9), j1 = (int) Math.ceil(vb * n - 1e-9);
        Path2D.Double quad = new Path2D.Double();
        for (int i = i0; i < Math.max(i1, i0 + 1); i++) {
            double u0 = Math.max(ua, (double) i / n), u1 = Math.min(ub, (double) (i + 1) / n);
            for (int j = j0; j < Math.max(j1, j0 + 1); j++) {
                double v0 = Math.max(va, (double) j / n), v1 = Math.min(vb, (double) (j + 1) / n);
                if (u1 <= u0 || v1 <= v0) continue;
                int argb = tex.sample((u0 + u1) * 0.5, (v0 + v1) * 0.5);
                int alpha = argb >>> 24;
                if (alpha < 8) continue;
                double[][] corners = new double[4][];
                corners[0] = facePoint(cell, face, b, u0, v0);
                corners[1] = facePoint(cell, face, b, u1, v0);
                corners[2] = facePoint(cell, face, b, u1, v1);
                corners[3] = facePoint(cell, face, b, u0, v1);
                quad.reset();
                for (int k = 0; k < 4; k++) {
                    double sx = p.sx(corners[k][0], corners[k][2]);
                    double sy = p.sy(corners[k][0], corners[k][1], corners[k][2]);
                    if (k == 0) quad.moveTo(sx, sy); else quad.lineTo(sx, sy);
                }
                quad.closePath();
                int r = (int) (((argb >> 16) & 255) * shade);
                int g = (int) (((argb >> 8) & 255) * shade);
                int bl = (int) ((argb & 255) * shade);
                p.gfx.setColor(new Color(r, g, bl, alpha));
                p.gfx.fill(quad);
                if (alpha >= 250) {
                    // Seal hairline gaps between neighbouring texels.
                    p.gfx.draw(quad);
                }
            }
        }
    }

    /** World point on a face for texture coordinates (u, v). */
    private static double[] facePoint(Cell cell, int face, Box b, double u, double v) {
        if (face == 0) return new double[]{cell.x + u, cell.y + b.y1, cell.z + v};
        if (face == 1) return new double[]{cell.x + b.x1, cell.y + 1 - v, cell.z + 1 - u};
        return new double[]{cell.x + u, cell.y + 1 - v, cell.z + b.z1};
    }

    // ------------------------------------------------------------------ shapes

    private static List<Box> shape(Cell c, Map<Long, Cell> byPos) {
        String p = c.path;
        Map<String, String> s = c.props;
        List<Box> out = new ArrayList<>();
        if (c.textures.cross) {
            out.add(new Box(0.5, 0, 0.1, 0.5, 1, 0.9));
            out.add(new Box(0.1, 0, 0.5, 0.9, 1, 0.5));
            return out;
        }
        if (p.endsWith("_stairs")) {
            stairs(out, s);
        } else if (p.endsWith("_slab")) {
            String type = s.getOrDefault("type", "bottom");
            out.add("double".equals(type) ? new Box(0, 0, 0, 1, 1, 1)
                    : "top".equals(type) ? new Box(0, 0.5, 0, 1, 1, 1) : new Box(0, 0, 0, 1, 0.5, 1));
        } else if (p.endsWith("_pane") || p.equals("iron_bars")) {
            out.add(Box.px(7, 0, 7, 9, 16, 9));
            for (String dir : DIRS) {
                if (connects(c, dir, byPos, "pane")) out.add(arm(dir, 7, 9, 0, 16));
            }
        } else if (p.endsWith("_fence_gate")) {
            boolean alongX = "north".equals(s.get("facing")) || "south".equals(s.get("facing"));
            if ("true".equals(s.get("open"))) {
                out.add(alongX ? Box.px(0, 5, 7, 2, 16, 9) : Box.px(7, 5, 0, 9, 16, 2));
                out.add(alongX ? Box.px(14, 5, 7, 16, 16, 9) : Box.px(7, 5, 14, 9, 16, 16));
            } else {
                out.add(alongX ? Box.px(0, 5, 7, 16, 15, 9) : Box.px(7, 5, 0, 9, 15, 16));
            }
        } else if (p.endsWith("_fence")) {
            out.add(Box.px(6, 0, 6, 10, 16, 10));
            for (String dir : DIRS) {
                if (connects(c, dir, byPos, "fence")) {
                    out.add(arm(dir, 7, 9, 6, 9));
                    out.add(arm(dir, 7, 9, 12, 15));
                }
            }
        } else if (p.endsWith("_wall") && !p.contains("_wall_")) {
            out.add(Box.px(4, 0, 4, 12, 16, 12));
            for (String dir : DIRS) {
                if (connects(c, dir, byPos, "wall")) out.add(arm(dir, 5, 11, 0, 14));
            }
        } else if (p.endsWith("_door") && !p.endsWith("_trapdoor")) {
            out.add(plate(doorSide(s), 3));
        } else if (p.endsWith("_trapdoor")) {
            if ("true".equals(s.get("open"))) {
                out.add(plate(opposite(s.getOrDefault("facing", "north")), 3));
            } else {
                out.add("top".equals(s.get("half")) ? Box.px(0, 13, 0, 16, 16, 16) : Box.px(0, 0, 0, 16, 3, 16));
            }
        } else if (p.endsWith("_carpet") || p.endsWith("_pressure_plate") || p.endsWith("rail")
                || p.equals("redstone_wire") || p.equals("lily_pad")) {
            out.add(Box.px(0, 0, 0, 16, 1, 16));
        } else if (p.equals("snow")) {
            int layers = parseInt(s.get("layers"), 1);
            out.add(new Box(0, 0, 0, 1, layers / 8.0, 1));
        } else if (p.endsWith("torch")) {
            out.add(Box.px(7, 0, 7, 9, 10, 9));
        } else if (p.endsWith("lantern")) {
            out.add("true".equals(s.get("hanging")) ? Box.px(5, 1, 5, 11, 8, 11) : Box.px(5, 0, 5, 11, 7, 11));
        } else if (p.equals("chain") || p.endsWith("_chain") || p.equals("end_rod") || p.equals("lightning_rod")) {
            out.add(Box.px(7, 0, 7, 9, 16, 9));
        } else if (p.equals("ladder") || p.endsWith("_wall_sign") || p.endsWith("_wall_banner")) {
            out.add(plate(opposite(s.getOrDefault("facing", "north")), 2));
        } else if (p.endsWith("_sign") || p.endsWith("_banner")) {
            out.add(Box.px(7, 0, 7, 9, 16, 9));
        } else if (p.endsWith("_bed")) {
            out.add(Box.px(0, 0, 0, 16, 9, 16));
        } else if (p.contains("chest")) {
            out.add(Box.px(1, 0, 1, 15, 14, 15));
        } else if (p.endsWith("campfire")) {
            out.add(Box.px(0, 0, 0, 16, 7, 16));
        } else if (p.endsWith("_head") || p.endsWith("_skull")) {
            out.add(Box.px(4, 0, 4, 12, 8, 12));
        } else if (p.equals("flower_pot") || p.startsWith("potted_")) {
            out.add(Box.px(5, 0, 5, 11, 6, 11));
        } else if (p.endsWith("_button") || p.equals("lever")) {
            out.add(Box.px(5, 0, 6, 11, 2, 10));
        } else if (p.equals("water") || p.equals("lava")) {
            out.add(new Box(0, 0, 0, 1, 0.875, 1));
        } else if (p.equals("farmland") || p.equals("dirt_path") || p.equals("grass_path")) {
            out.add(Box.px(0, 0, 0, 16, 15, 16));
        } else if (p.equals("cake")) {
            out.add(Box.px(1, 0, 1, 15, 8, 15));
        } else {
            out.add(new Box(0, 0, 0, 1, 1, 1));
        }
        return out;
    }

    private static final String[] DIRS = {"north", "east", "south", "west"};

    private static String opposite(String dir) {
        switch (dir) {
            case "north": return "south";
            case "south": return "north";
            case "east": return "west";
            default: return "east";
        }
    }

    private static String leftOf(String facing) {
        switch (facing) {
            case "north": return "west";
            case "west": return "south";
            case "south": return "east";
            default: return "north";
        }
    }

    /** The half of a cell toward {@code dir} (xz), between heights y0..y1 (0..1). */
    private static Box half(String dir, double y0, double y1) {
        switch (dir) {
            case "north": return new Box(0, y0, 0, 1, y1, 0.5);
            case "south": return new Box(0, y0, 0.5, 1, y1, 1);
            case "west": return new Box(0, y0, 0, 0.5, y1, 1);
            default: return new Box(0.5, y0, 0, 1, y1, 1);
        }
    }

    private static Box quarter(String a, String b, double y0, double y1) {
        Box h1 = half(a, y0, y1), h2 = half(b, y0, y1);
        return new Box(Math.max(h1.x0, h2.x0), y0, Math.max(h1.z0, h2.z0), Math.min(h1.x1, h2.x1), y1, Math.min(h1.z1, h2.z1));
    }

    private static void stairs(List<Box> out, Map<String, String> s) {
        String facing = s.getOrDefault("facing", "north");
        boolean top = "top".equals(s.get("half"));
        String shape = s.getOrDefault("shape", "straight");
        double baseY0 = top ? 0.5 : 0, baseY1 = top ? 1 : 0.5;
        double stepY0 = top ? 0 : 0.5, stepY1 = top ? 0.5 : 1;
        out.add(new Box(0, baseY0, 0, 1, baseY1, 1));
        String left = leftOf(facing), right = opposite(left);
        switch (shape) {
            case "outer_left":
                out.add(quarter(facing, left, stepY0, stepY1));
                break;
            case "outer_right":
                out.add(quarter(facing, right, stepY0, stepY1));
                break;
            case "inner_left":
                out.add(half(facing, stepY0, stepY1));
                out.add(quarter(opposite(facing), left, stepY0, stepY1));
                break;
            case "inner_right":
                out.add(half(facing, stepY0, stepY1));
                out.add(quarter(opposite(facing), right, stepY0, stepY1));
                break;
            default:
                out.add(half(facing, stepY0, stepY1));
        }
    }

    /** A thin slab of {@code thick} pixels against the cell side {@code side}. */
    private static Box plate(String side, double thick) {
        switch (side) {
            case "north": return Box.px(0, 0, 0, 16, 16, thick);
            case "south": return Box.px(0, 0, 16 - thick, 16, 16, 16);
            case "west": return Box.px(0, 0, 0, thick, 16, 16);
            default: return Box.px(16 - thick, 0, 0, 16, 16, 16);
        }
    }

    /** The side a door panel sits against (vanilla DoorBlock shapes). */
    private static String doorSide(Map<String, String> s) {
        String facing = s.getOrDefault("facing", "north");
        if (!"true".equals(s.get("open"))) {
            return opposite(facing);
        }
        boolean rightHinge = "right".equals(s.get("hinge"));
        String left = leftOf(facing);
        // e.g. facing north, open: right hinge -> panel on the east side, left hinge -> west side.
        return rightHinge ? opposite(left) : left;
    }

    /** Arm from the cell center toward {@code dir}, {@code a..b} pixels wide, {@code y0..y1} pixels tall. */
    private static Box arm(String dir, double a, double b, double y0, double y1) {
        switch (dir) {
            case "north": return Box.px(a, y0, 0, b, y1, 8);
            case "south": return Box.px(a, y0, 8, b, y1, 16);
            case "west": return Box.px(0, y0, a, 8, y1, b);
            default: return Box.px(8, y0, a, 16, y1, b);
        }
    }

    private static boolean connects(Cell c, String dir, Map<Long, Cell> byPos, String family) {
        String prop = c.props.get(dir);
        if (prop != null && !"false".equals(prop) && !"none".equals(prop)) {
            return true;
        }
        int dx = "east".equals(dir) ? 1 : "west".equals(dir) ? -1 : 0;
        int dz = "south".equals(dir) ? 1 : "north".equals(dir) ? -1 : 0;
        Cell n = byPos.get(key(c.x + dx, c.y, c.z + dz));
        if (n == null) return false;
        String np = n.path;
        switch (family) {
            case "pane":
                if (np.endsWith("_pane") || np.equals("iron_bars") || np.endsWith("_wall")) return true;
                break;
            case "fence":
                if (np.endsWith("_fence") || np.endsWith("_fence_gate")) return true;
                break;
            default:
                if ((np.endsWith("_wall") && !np.contains("_wall_")) || np.endsWith("_pane") || np.equals("iron_bars")
                        || np.endsWith("_fence_gate")) return true;
        }
        return n.boxes != null ? n.boxes.size() == 1 && n.boxes.get(0).full() && !n.textures.cross
                : isSolidName(np);
    }

    private static boolean isSolidName(String path) {
        return !(path.endsWith("_stairs") || path.endsWith("_slab") || path.endsWith("_fence") || path.endsWith("_pane")
                || path.endsWith("_wall") || path.endsWith("door") || path.contains("torch") || path.contains("lantern")
                || path.endsWith("_carpet") || path.equals("iron_bars") || path.contains("glass") || path.endsWith("_leaves"));
    }

    private static int parseInt(String value, int fallback) {
        try {
            return value == null ? fallback : Integer.parseInt(value.trim());
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    // ------------------------------------------------------------------ textures from vanilla model JSON

    private static final Map<String, Textures> TEXTURES = new ConcurrentHashMap<>();
    private static final Map<String, Texture> IMAGES = new ConcurrentHashMap<>();
    private static final Texture MISSING = Texture.flat(0);

    private static Textures textures(String path, Map<String, String> props) {
        String cacheKey = path + "|" + props.getOrDefault("half", "") + "|" + props.getOrDefault("type", "");
        Textures cached = TEXTURES.get(cacheKey);
        if (cached != null) return cached;
        Textures resolved = resolveTextures(path, props);
        TEXTURES.put(cacheKey, resolved);
        return resolved;
    }

    private static Textures resolveTextures(String path, Map<String, String> props) {
        Texture fallback = Texture.flat(blockColor(path));
        String modelId = modelFor(path, props);
        if (modelId == null) {
            return new Textures(fallback, fallback, fallback, false);
        }
        Map<String, String> vars = new LinkedHashMap<>();
        boolean cross = false;
        String current = modelId;
        for (int depth = 0; depth < 12 && current != null; depth++) {
            String modelPath = resourcePath(current, "models", ".json");
            if (modelPath.endsWith("/cross.json") || modelPath.endsWith("/tinted_cross.json")
                    || modelPath.endsWith("/flower_pot_cross.json") || modelPath.endsWith("/crop.json")) {
                cross = true;
            }
            JsonObject model = readJson(modelPath);
            if (model == null) break;
            if (model.has("textures") && model.get("textures").isJsonObject()) {
                for (Map.Entry<String, JsonElement> e : model.getAsJsonObject("textures").entrySet()) {
                    if (!vars.containsKey(e.getKey()) && e.getValue().isJsonPrimitive()) {
                        vars.put(e.getKey(), e.getValue().getAsString());
                    }
                }
            }
            current = model.has("parent") ? model.get("parent").getAsString() : null;
        }
        String topRef = pick(vars, "top", "end", "up", "all", "texture", "pane", "wall", "lantern", "torch", "cross", "particle", "side");
        String sideRef = pick(vars, "side", "all", "texture", "pane", "wall", "lantern", "torch", "cross", "front", "north", "bottom", "particle", "top");
        if (path.endsWith("_door") && !path.endsWith("_trapdoor")) {
            String half = "upper".equals(props.get("half")) ? "top" : "bottom";
            sideRef = pick(vars, half, "bottom", "top");
            topRef = sideRef;
        }
        String bottomRef = pick(vars, "bottom", "down", "end", "all", "texture", "side");
        int tint = tintFor(path);
        Texture top = image(topRef, tint, fallback);
        // The grass block side texture is already colored (its green edge lives in an overlay); do not tint it.
        Texture side = image(sideRef, path.equals("grass_block") ? -1 : tint, fallback);
        Texture bottom = image(bottomRef, tint, fallback);
        return new Textures(top, side, bottom, cross);
    }

    private static String pick(Map<String, String> vars, String... keys) {
        for (String key : keys) {
            String value = resolveVar(vars, vars.get(key));
            if (value != null) return value;
        }
        for (String value : vars.values()) {
            String resolved = resolveVar(vars, value);
            if (resolved != null) return resolved;
        }
        return null;
    }

    private static String resolveVar(Map<String, String> vars, String value) {
        for (int i = 0; i < 8 && value != null && value.startsWith("#"); i++) {
            value = vars.get(value.substring(1));
        }
        return value == null || value.startsWith("#") ? null : value;
    }

    /** Model id of the blockstate variant that best matches {@code props}. */
    private static String modelFor(String path, Map<String, String> props) {
        JsonObject blockstate = readJson("assets/minecraft/blockstates/" + path + ".json");
        if (blockstate == null) return null;
        if (blockstate.has("variants") && blockstate.get("variants").isJsonObject()) {
            String first = null;
            for (Map.Entry<String, JsonElement> e : blockstate.getAsJsonObject("variants").entrySet()) {
                String model = modelOf(e.getValue());
                if (model == null) continue;
                if (first == null) first = model;
                if (matches(e.getKey(), props)) return model;
            }
            return first;
        }
        if (blockstate.has("multipart") && blockstate.get("multipart").isJsonArray()) {
            for (JsonElement part : blockstate.getAsJsonArray("multipart")) {
                if (part.isJsonObject() && part.getAsJsonObject().has("apply")) {
                    String model = modelOf(part.getAsJsonObject().get("apply"));
                    if (model != null) return model;
                }
            }
        }
        return null;
    }

    private static String modelOf(JsonElement variant) {
        if (variant == null) return null;
        if (variant.isJsonArray() && variant.getAsJsonArray().size() > 0) variant = variant.getAsJsonArray().get(0);
        if (variant.isJsonObject() && variant.getAsJsonObject().has("model")) {
            return variant.getAsJsonObject().get("model").getAsString();
        }
        return null;
    }

    private static boolean matches(String variantKey, Map<String, String> props) {
        if (variantKey.isEmpty() || variantKey.equals("normal")) return true;
        for (String pair : variantKey.split(",")) {
            int eq = pair.indexOf('=');
            if (eq <= 0) continue;
            String actual = props.get(pair.substring(0, eq));
            if (actual != null && !actual.equals(pair.substring(eq + 1))) return false;
        }
        return true;
    }

    private static String resourcePath(String id, String kind, String ext) {
        String ns = "minecraft";
        String p = id;
        int colon = id.indexOf(':');
        if (colon >= 0) {
            ns = id.substring(0, colon);
            p = id.substring(colon + 1);
        }
        if (!p.contains("/")) p = "block/" + p;
        return "assets/" + ns + "/" + kind + "/" + p + ext;
    }

    @SuppressWarnings("deprecation")
    private static JsonObject readJson(String resource) {
        try (InputStream in = open(resource)) {
            if (in == null) return null;
            JsonElement root = new com.google.gson.JsonParser().parse(new InputStreamReader(in, StandardCharsets.UTF_8));
            return root.isJsonObject() ? root.getAsJsonObject() : null;
        } catch (Exception ex) {
            return null;
        }
    }

    private static InputStream open(String resource) {
        ClassLoader loader = PrefabPreview.class.getClassLoader();
        InputStream in = loader == null ? null : loader.getResourceAsStream(resource);
        if (in == null) {
            in = PrefabPreview.class.getResourceAsStream("/" + resource);
        }
        return in;
    }

    private static Texture image(String ref, int tint, Texture fallback) {
        if (ref == null) return fallback;
        String key = ref + "|" + tint;
        Texture cached = IMAGES.get(key);
        if (cached != null) return cached == MISSING ? fallback : cached;
        Texture loaded = null;
        try (InputStream in = open(resourcePath(ref, "textures", ".png"))) {
            if (in != null) {
                BufferedImage img = ImageIO.read(in);
                if (img != null && img.getWidth() > 0) {
                    int size = img.getWidth();
                    // Animated textures are vertical strips; the first frame is the top square.
                    int[] argb = img.getRGB(0, 0, size, Math.min(size, img.getHeight()), null, 0, size);
                    if (img.getHeight() < size) {
                        argb = java.util.Arrays.copyOf(argb, size * size);
                    }
                    if (tint >= 0) {
                        for (int i = 0; i < argb.length; i++) argb[i] = multiply(argb[i], tint);
                    }
                    loaded = new Texture(size, argb);
                }
            }
        } catch (Exception ignored) {
            // fall back to the flat color
        }
        IMAGES.put(key, loaded == null ? MISSING : loaded);
        return loaded == null ? fallback : loaded;
    }

    private static int multiply(int argb, int rgb) {
        int r = ((argb >> 16) & 255) * ((rgb >> 16) & 255) / 255;
        int g = ((argb >> 8) & 255) * ((rgb >> 8) & 255) / 255;
        int b = (argb & 255) * (rgb & 255) / 255;
        return (argb & 0xFF000000) | (r << 16) | (g << 8) | b;
    }

    /** Biome-style tints for grayscale vanilla textures (plains colors); -1 for none. */
    private static int tintFor(String path) {
        if (path.equals("spruce_leaves")) return 0x619961;
        if (path.equals("birch_leaves")) return 0x80a755;
        if (path.endsWith("_leaves") && !path.startsWith("cherry") && !path.startsWith("azalea")
                && !path.startsWith("flowering")) return 0x59ae30;
        if (path.equals("grass_block") || path.equals("grass") || path.equals("short_grass") || path.equals("tall_grass")
                || path.equals("fern") || path.equals("large_fern") || path.equals("vine") || path.equals("lily_pad")
                || path.equals("sugar_cane")) return 0x7cbd6b;
        if (path.equals("water")) return 0x3f76e4;
        return -1;
    }

    private static int blockColor(String path) {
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
