package com.p2s;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.p2s.compat.P2SGameCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Read-only bulk world query behind the script sandbox's {@code world.scan()} ({@code scan_region}).
 * <p>
 * Returns every cell of a box in one response: a palette of distinct block states with the facts audits need
 * (air, collision, full cube, fluid, properties), one palette index per cell, cells whose block cannot survive
 * where it is, optional block light, and optionally which workspace file wrote each cell. Audit checks are
 * written in JavaScript on top of this (see the {@code build-audit} skill), so the rules stay editable.
 * <p>
 * Cell order is x fastest, then z, then y: {@code index = ((y - y0) * dz + (z - z0)) * dx + (x - x0)}.
 * Index strings use a fixed width of {@link #ALPHABET} digits per cell.
 */
final class WorldScanner {
    static final String ALPHABET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz-_";
    static final int MAX_PAD = 1;
    static final int MAX_LISTED = 20_000;

    private WorldScanner() {
    }

    static JsonObject scan(ServerPlayer player, ProjectPersistence.ProjectRecord project, JsonObject args) {
        if (project == null) {
            return error("No project is open");
        }
        String playerDim = P2SGameCompat.dimensionId(player);
        if (project.dimension != null && !P2SBackport.isBlank(project.dimension)
                && !P2SBackport.isBlank(playerDim) && !project.dimension.equals(playerDim)) {
            return error("Dimension mismatch: project belongs to '" + project.dimension + "', but you are in '" + playerDim + "'");
        }
        BuildAuditor.Region region;
        try {
            region = BuildAuditor.resolveRegion(project, args);
        } catch (IllegalArgumentException ex) {
            return error(ex.getMessage());
        }
        ServerLevel level = P2SGameCompat.serverLevel(player);
        if (level == null) {
            return error("Server world is unavailable");
        }
        int pad = Math.max(0, Math.min(MAX_PAD, intArg(args, "pad", 0)));
        boolean light = boolArg(args, "light");
        boolean owners = boolArg(args, "owners");

        int x0 = region.minX - pad;
        int y0 = region.minY - pad;
        int z0 = region.minZ - pad;
        int dx = region.maxX - region.minX + 1 + pad * 2;
        int dy = region.maxY - region.minY + 1 + pad * 2;
        int dz = region.maxZ - region.minZ + 1 + pad * 2;
        int total = dx * dy * dz;

        Map<BlockState, Integer> paletteIndex = new IdentityHashMap<>();
        List<BlockState> palette = new ArrayList<>();
        int[] cells = new int[total];
        char[] lightChars = light ? new char[total] : null;
        JsonArray unsupported = new JsonArray();
        int unsupportedCount = 0;
        int unloaded = 0;
        int nonAir = 0;
        // Palette slot 0 is reserved for unloaded cells so the script never mistakes them for air.
        palette.add(null);

        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int ly = 0; ly < dy; ly++) {
            for (int lz = 0; lz < dz; lz++) {
                for (int lx = 0; lx < dx; lx++) {
                    int idx = (ly * dz + lz) * dx + lx;
                    pos.set(x0 + lx, y0 + ly, z0 + lz);
                    if (!level.isLoaded(pos)) {
                        cells[idx] = 0;
                        unloaded++;
                        if (lightChars != null) {
                            lightChars[idx] = '0';
                        }
                        continue;
                    }
                    BlockState state = level.getBlockState(pos);
                    Integer id = paletteIndex.get(state);
                    if (id == null) {
                        id = palette.size();
                        palette.add(state);
                        paletteIndex.put(state, id);
                    }
                    cells[idx] = id;
                    if (lightChars != null) {
                        lightChars[idx] = Character.forDigit(Math.max(0, Math.min(15, P2SGameCompat.blockLight(level, pos))), 16);
                    }
                    if (state.isAir()) {
                        continue;
                    }
                    nonAir++;
                    if (!P2SGameCompat.canSurvive(state, level, pos)) {
                        unsupportedCount++;
                        if (unsupported.size() < MAX_LISTED) {
                            unsupported.add(idx);
                        }
                    }
                }
            }
        }

        JsonObject payload = new JsonObject();
        payload.addProperty("ok", true);
        payload.addProperty("tool", "scan_region");
        payload.add("from", arr(x0, y0, z0));
        payload.add("to", arr(x0 + dx - 1, y0 + dy - 1, z0 + dz - 1));
        payload.add("size", arr(dx, dy, dz));
        payload.addProperty("pad", pad);
        payload.add("core_from", arr(region.minX, region.minY, region.minZ));
        payload.add("core_to", arr(region.maxX, region.maxY, region.maxZ));
        payload.addProperty("non_air", nonAir);
        payload.addProperty("unloaded", unloaded);

        JsonArray paletteJson = new JsonArray();
        BlockPos.MutableBlockPos probe = new BlockPos.MutableBlockPos();
        probe.set(region.minX, region.minY, region.minZ);
        for (BlockState state : palette) {
            JsonObject entry = new JsonObject();
            if (state == null) {
                entry.addProperty("state", "unloaded");
                entry.addProperty("id", "unloaded");
                entry.addProperty("air", true);
                entry.addProperty("unloaded", true);
                paletteJson.add(entry);
                continue;
            }
            boolean air = state.isAir();
            entry.addProperty("state", P2SGameCompat.serializeBlockState(state));
            entry.addProperty("id", air ? "minecraft:air" : P2SGameCompat.blockId(state));
            entry.addProperty("air", air);
            if (!air) {
                // Shapes rarely depend on position; one probe position keeps the palette per-state.
                entry.addProperty("collision", P2SGameCompat.hasCollision(state, level, probe));
                entry.addProperty("full", P2SGameCompat.isFullCollisionBlock(state, level, probe));
                entry.addProperty("fluid", P2SGameCompat.hasFluid(state));
                Map<String, String> props = P2SGameCompat.statePropertyValues(state);
                if (props != null && !props.isEmpty()) {
                    JsonObject propsJson = new JsonObject();
                    for (Map.Entry<String, String> prop : props.entrySet()) {
                        propsJson.addProperty(prop.getKey(), prop.getValue());
                    }
                    entry.add("props", propsJson);
                }
            }
            paletteJson.add(entry);
        }
        payload.add("palette", paletteJson);
        int width = digitsFor(palette.size());
        payload.addProperty("width", width);
        payload.addProperty("cells", encode(cells, width));
        payload.add("unsupported", unsupported);
        payload.addProperty("unsupported_count", unsupportedCount);
        if (lightChars != null) {
            payload.addProperty("light", new String(lightChars));
        }
        if (owners) {
            try {
                addOwners(payload, project, x0, y0, z0, dx, dy, dz);
            } catch (IllegalArgumentException ex) {
                payload.addProperty("owners_error", ex.getMessage());
            }
        }
        return payload;
    }

    /**
     * {@code owners}: workspace paths; {@code owner}: per cell, 0 = no file writes it, otherwise 1 + index of the
     * file whose block wins; {@code overlaps}: {@code [cell, ownerIndex...]} for cells written by several files
     * (in precedence order, the last wins).
     */
    private static void addOwners(JsonObject payload, ProjectPersistence.ProjectRecord project,
                                  int x0, int y0, int z0, int dx, int dy, int dz) {
        Map<StructurePatchEngine.Int3, List<String>> writers = StructurePatchEngine.projectCellWriters(project);
        Map<String, Integer> ownerIndex = new HashMap<>();
        JsonArray ownerNames = new JsonArray();
        int[] owner = new int[dx * dy * dz];
        JsonArray overlaps = new JsonArray();
        int overlapCount = 0;
        for (Map.Entry<StructurePatchEngine.Int3, List<String>> entry : writers.entrySet()) {
            StructurePatchEngine.Int3 cell = entry.getKey();
            int lx = cell.x() - x0;
            int ly = cell.y() - y0;
            int lz = cell.z() - z0;
            if (lx < 0 || ly < 0 || lz < 0 || lx >= dx || ly >= dy || lz >= dz || entry.getValue().isEmpty()) {
                continue;
            }
            int idx = (ly * dz + lz) * dx + lx;
            List<String> paths = entry.getValue();
            int[] ids = new int[paths.size()];
            for (int i = 0; i < paths.size(); i++) {
                Integer id = ownerIndex.get(paths.get(i));
                if (id == null) {
                    id = ownerNames.size();
                    ownerIndex.put(paths.get(i), id);
                    ownerNames.add(paths.get(i));
                }
                ids[i] = id;
            }
            owner[idx] = ids[ids.length - 1] + 1;
            if (ids.length > 1) {
                overlapCount++;
                if (overlaps.size() < MAX_LISTED) {
                    JsonArray item = new JsonArray();
                    item.add(idx);
                    for (int id : ids) {
                        item.add(id);
                    }
                    overlaps.add(item);
                }
            }
        }
        int width = digitsFor(ownerNames.size() + 1);
        payload.add("owners", ownerNames);
        payload.addProperty("owner_width", width);
        payload.addProperty("owner", encode(owner, width));
        payload.add("overlaps", overlaps);
        payload.addProperty("overlap_count", overlapCount);
    }

    static int digitsFor(int values) {
        int width = 1;
        long capacity = ALPHABET.length();
        while (capacity < values) {
            width++;
            capacity *= ALPHABET.length();
        }
        return width;
    }

    static String encode(int[] values, int width) {
        char[] out = new char[values.length * width];
        int base = ALPHABET.length();
        for (int i = 0; i < values.length; i++) {
            int v = values[i];
            for (int d = width - 1; d >= 0; d--) {
                out[i * width + d] = ALPHABET.charAt(v % base);
                v /= base;
            }
        }
        return new String(out);
    }

    private static int intArg(JsonObject args, String key, int fallback) {
        try {
            return args != null && args.has(key) && !args.get(key).isJsonNull() ? args.get(key).getAsInt() : fallback;
        } catch (RuntimeException ex) {
            return fallback;
        }
    }

    private static boolean boolArg(JsonObject args, String key) {
        try {
            return args != null && args.has(key) && !args.get(key).isJsonNull() && args.get(key).getAsBoolean();
        } catch (RuntimeException ex) {
            return false;
        }
    }

    private static JsonArray arr(int x, int y, int z) {
        JsonArray a = new JsonArray();
        a.add(x);
        a.add(y);
        a.add(z);
        return a;
    }

    private static JsonObject error(String message) {
        JsonObject payload = new JsonObject();
        payload.addProperty("ok", false);
        payload.addProperty("tool", "scan_region");
        payload.addProperty("error", message);
        return payload;
    }
}
