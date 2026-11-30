package com.p2s;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.p2s.compat.P2SGameCompat;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Shared multi-version BlockState parsing, strict validation, compact serialization,
 * runtime property introspection, and geometric state transforms across MC 1.13.2 - 26.3.
 */
public final class BlockStateSupport {
    private static final int MAX_DESCRIBE_BATCH = 20;
    private static final String[] COMPASS = {"north", "east", "south", "west"};

    private BlockStateSupport() {
    }

    public static final class RawParseResult {
        private final BlockState state;
        private final String error;

        private RawParseResult(BlockState state, String error) {
            this.state = state;
            this.error = error;
        }

        public BlockState state() {
            return state;
        }

        public String error() {
            return error;
        }
    }

    public static RawParseResult rawOk(BlockState state) {
        return new RawParseResult(state, null);
    }

    public static RawParseResult rawFail(String error) {
        return new RawParseResult(null, P2SBackport.isBlank(error) ? "Invalid block state" : error);
    }

    public static final class FacingResult {
        private final BlockState state;
        private final String error;

        private FacingResult(BlockState state, String error) {
            this.state = state;
            this.error = error;
        }

        public boolean ok() {
            return state != null && error == null;
        }

        public BlockState state() {
            return state;
        }

        public String error() {
            return error;
        }
    }

    public static FacingResult facingOk(BlockState state) {
        return new FacingResult(state, null);
    }

    public static FacingResult facingFail(String error) {
        return new FacingResult(null, P2SBackport.isBlank(error) ? "Invalid facing" : error);
    }

    public static final class PropertySpec {
        private final String name;
        private final String type;
        private final List<String> values;
        private final String defaultValue;

        public PropertySpec(String name, String type, List<String> values, String defaultValue) {
            this.name = name == null ? "" : name;
            this.type = type == null ? "" : type;
            this.values = values == null ? P2SBackport.listOf() : P2SBackport.listCopyOf(values);
            this.defaultValue = defaultValue == null ? "" : defaultValue;
        }

        public String name() {
            return name;
        }

        public String type() {
            return type;
        }

        public List<String> values() {
            return values;
        }

        public String defaultValue() {
            return defaultValue;
        }

        public JsonObject toJson() {
            JsonObject obj = new JsonObject();
            obj.addProperty("name", name);
            obj.addProperty("type", type);
            JsonArray arr = new JsonArray();
            for (String v : values) {
                arr.add(v);
            }
            obj.add("values", arr);
            obj.addProperty("default", defaultValue);
            return obj;
        }
    }

    public static final class ParsedSpec {
        private final BlockState state;
        private final String blockId;
        private final String error;
        private final Set<String> explicitProperties;
        private final List<PropertySpec> validProperties;
        private final List<String> suggestions;

        private ParsedSpec(BlockState state,
                           String blockId,
                           String error,
                           Set<String> explicitProperties,
                           List<PropertySpec> validProperties,
                           List<String> suggestions) {
            this.state = state;
            this.blockId = blockId == null ? "" : blockId;
            this.error = error;
            this.explicitProperties = explicitProperties == null
                    ? Collections.emptySet()
                    : Collections.unmodifiableSet(new LinkedHashSet<>(explicitProperties));
            this.validProperties = validProperties == null ? P2SBackport.listOf() : P2SBackport.listCopyOf(validProperties);
            this.suggestions = suggestions == null ? P2SBackport.listOf() : P2SBackport.listCopyOf(suggestions);
        }

        public boolean ok() {
            return state != null && error == null;
        }

        public BlockState state() {
            return state;
        }

        public String blockId() {
            return blockId;
        }

        public String error() {
            return error;
        }

        public Set<String> explicitProperties() {
            return explicitProperties;
        }

        public List<PropertySpec> validProperties() {
            return validProperties;
        }

        public List<String> suggestions() {
            return suggestions;
        }
    }

    public static final class ActionResolution {
        private final BlockState state;
        private final String error;

        private ActionResolution(BlockState state, String error) {
            this.state = state;
            this.error = error;
        }

        public boolean ok() {
            return state != null && error == null;
        }

        public BlockState state() {
            return state;
        }

        public String error() {
            return error;
        }
    }

    public static String currentMcVersion() {
        try {
            FabricLoader loader = FabricLoader.getInstance();
            if (loader != null) {
                return loader.getModContainer("minecraft")
                        .map(mod -> mod.getMetadata().getVersion().getFriendlyString())
                        .orElse("unknown");
            }
        } catch (Throwable ignored) {
        }
        return "unknown";
    }

    public static BlockState parseOrNull(String rawSpec) {
        if (rawSpec == null || P2SBackport.isBlank(rawSpec)) {
            return null;
        }
        RawParseResult raw = P2SGameCompat.parseBlockStateRaw(P2SBackport.strip(rawSpec));
        return raw == null ? null : raw.state();
    }

    public static ParsedSpec parseDetailed(String rawSpec) {
        if (rawSpec == null || P2SBackport.isBlank(rawSpec)) {
            return new ParsedSpec(null, "", "Block specification is blank", Collections.emptySet(),
                    P2SBackport.listOf(), P2SBackport.listOf());
        }
        String trimmed = P2SBackport.strip(rawSpec);
        RawParseResult raw = P2SGameCompat.parseBlockStateRaw(trimmed);
        if (raw != null && raw.state() != null) {
            String blockId = P2SGameCompat.blockId(raw.state());
            return new ParsedSpec(raw.state(), blockId, null, extractExplicitPropertyKeys(trimmed),
                    P2SBackport.listOf(), P2SBackport.listOf());
        }

        String rawError = raw == null || P2SBackport.isBlank(raw.error())
                ? "Invalid block state '" + trimmed + "'"
                : raw.error();
        String baseId = extractBaseBlockId(trimmed);
        Block block = findBlockLoose(baseId);
        if (block != null) {
            String resolvedId = P2SGameCompat.blockId(block);
            List<PropertySpec> props = P2SGameCompat.describeBlockProperties(block);
            String enriched = "Invalid block state '" + trimmed + "': " + rawError
                    + ". Valid properties for '" + resolvedId + "' (MC " + currentMcVersion() + "): "
                    + formatPropertySummary(props);
            return new ParsedSpec(null, resolvedId, enriched, extractExplicitPropertyKeys(trimmed),
                    props, P2SBackport.listOf());
        }

        List<String> suggestions = P2SBackport.isBlank(baseId)
                ? P2SBackport.listOf()
                : StructureBuilder.searchBlockIds(baseId, 5);
        StringBuilder msg = new StringBuilder();
        msg.append("Unknown block '").append(P2SBackport.isBlank(baseId) ? trimmed : baseId)
                .append("' in Minecraft ").append(currentMcVersion()).append(": ").append(rawError);
        if (!suggestions.isEmpty()) {
            msg.append(". Did you mean: ").append(String.join(", ", suggestions));
        }
        return new ParsedSpec(null, baseId, msg.toString(), Collections.emptySet(),
                P2SBackport.listOf(), suggestions);
    }

    private static Block findBlockLoose(String rawId) {
        if (P2SBackport.isBlank(rawId)) {
            return null;
        }
        Block direct = P2SGameCompat.findBlock(rawId);
        if (direct != null) {
            return direct;
        }
        return P2SGameCompat.findBlock(rawId.trim().toLowerCase(Locale.ROOT));
    }

    /**
     * Strict resolution of a {@code palette} reference or inline {@code id[prop=val]} plus optional {@code facing}.
     * Never falls back to similar blocks or {@code minecraft:stone}.
     */
    public static ActionResolution resolveActionStrict(Map<String, String> rawPalette, String blockRef, String actionFacing) {
        if (blockRef == null || P2SBackport.isBlank(blockRef)) {
            return new ActionResolution(null, "Action is missing 'block'");
        }
        String trimmedRef = P2SBackport.strip(blockRef);
        ParsedSpec parsed;
        String resolvedFrom;
        if (rawPalette != null && rawPalette.containsKey(trimmedRef)) {
            String paletteValue = rawPalette.get(trimmedRef);
            if (paletteValue == null || P2SBackport.isBlank(paletteValue)) {
                return new ActionResolution(null, "Palette key '" + trimmedRef + "' maps to an empty block value");
            }
            parsed = parseDetailed(paletteValue);
            resolvedFrom = "palette['" + trimmedRef + "'] = '" + P2SBackport.strip(paletteValue) + "'";
            if (!parsed.ok()) {
                return new ActionResolution(null, "Invalid " + resolvedFrom + ": " + parsed.error());
            }
        } else {
            parsed = parseDetailed(trimmedRef);
            resolvedFrom = "'" + trimmedRef + "'";
            if (!parsed.ok()) {
                return new ActionResolution(null,
                        "Block reference '" + trimmedRef + "' is neither a defined [palette] key nor a valid block state: "
                                + parsed.error());
            }
        }

        BlockState state = parsed.state();
        if (actionFacing != null && !P2SBackport.isBlank(actionFacing)) {
            String trimmedFacing = P2SBackport.strip(actionFacing);
            if (parsed.explicitProperties().contains("facing")) {
                return new ActionResolution(null,
                        "Ambiguous facing: action sets facing='" + trimmedFacing + "' while " + resolvedFrom
                                + " already sets [facing=...]; remove one");
            }
            FacingResult facingResult = P2SGameCompat.applyFacingStrict(state, trimmedFacing);
            if (facingResult == null || !facingResult.ok()) {
                String err = facingResult == null ? "Unsupported facing '" + trimmedFacing + "'" : facingResult.error();
                return new ActionResolution(null, err);
            }
            state = facingResult.state();
        }
        return new ActionResolution(state, null);
    }

    public static FacingResult buildFacingMismatchError(BlockState state, String facing, String propName, List<String> allowedValues) {
        String id = P2SGameCompat.blockId(state);
        if (propName == null) {
            List<PropertySpec> props = state == null ? P2SBackport.listOf()
                    : P2SGameCompat.describeBlockProperties(state.getBlock());
            return facingFail("Block '" + id + "' does not accept facing='" + facing
                    + "' (no direction property; properties: " + formatPropertySummary(props) + ")");
        }
        return facingFail("Block '" + id + "' does not accept facing='" + facing
                + "' (allowed values for '" + propName + "': [" + String.join(", ", allowedValues) + "])");
    }

    public static String formatCompact(BlockState state) {
        if (state == null) {
            return "";
        }
        String id = P2SGameCompat.blockId(state);
        Map<String, String> actual = P2SGameCompat.statePropertyValues(state);
        if (actual == null || actual.isEmpty()) {
            return id;
        }
        Map<String, String> defaults = P2SGameCompat.statePropertyValues(state.getBlock().defaultBlockState());
        List<String> diffs = new ArrayList<>();
        for (Map.Entry<String, String> entry : actual.entrySet()) {
            String defVal = defaults == null ? null : defaults.get(entry.getKey());
            if (!Objects.equals(entry.getValue(), defVal)) {
                diffs.add(entry.getKey() + "=" + entry.getValue());
            }
        }
        if (diffs.isEmpty()) {
            return id;
        }
        return id + "[" + String.join(",", diffs) + "]";
    }

    public static String formatCanonical(BlockState state) {
        if (state == null) {
            return "";
        }
        return P2SGameCompat.serializeBlockState(state);
    }

    public static BlockState mirrorVertical(BlockState state) {
        if (state == null) {
            return null;
        }
        Map<String, String> props = P2SGameCompat.statePropertyValues(state);
        if (props == null || props.isEmpty()) {
            return state;
        }
        BlockState next = state;
        next = flipIfPresent(next, props, "half", "top", "bottom");
        next = flipIfPresent(next, props, "type", "top", "bottom");
        next = flipIfPresent(next, props, "facing", "up", "down");
        next = flipIfPresent(next, props, "face", "ceiling", "floor");
        next = flipIfPresent(next, props, "vertical_direction", "up", "down");
        next = flipIfPresent(next, props, "attachment", "ceiling", "floor");
        return next;
    }

    private static BlockState flipIfPresent(BlockState state, Map<String, String> props, String key, String a, String b) {
        String current = props.get(key);
        if (current == null) {
            return state;
        }
        String target = null;
        if (a.equals(current)) {
            target = b;
        } else if (b.equals(current)) {
            target = a;
        }
        if (target == null) {
            return state;
        }
        BlockState updated = P2SGameCompat.setBlockPropertyValue(state, key, target);
        return updated != null ? updated : state;
    }

    public static String extractBaseBlockId(String rawSpec) {
        if (rawSpec == null) {
            return "";
        }
        String trimmed = P2SBackport.strip(rawSpec);
        int bracket = trimmed.indexOf('[');
        int brace = trimmed.indexOf('{');
        int cut = trimmed.length();
        if (bracket >= 0 && bracket < cut) {
            cut = bracket;
        }
        if (brace >= 0 && brace < cut) {
            cut = brace;
        }
        String head = P2SBackport.strip(trimmed.substring(0, cut));
        int ws = -1;
        for (int i = 0; i < head.length(); i++) {
            if (Character.isWhitespace(head.charAt(i))) {
                ws = i;
                break;
            }
        }
        if (ws >= 0) {
            head = head.substring(0, ws);
        }
        return head;
    }

    public static Set<String> extractExplicitPropertyKeys(String rawSpec) {
        if (rawSpec == null) {
            return Collections.emptySet();
        }
        int open = rawSpec.indexOf('[');
        int close = rawSpec.lastIndexOf(']');
        if (open < 0 || close <= open) {
            return Collections.emptySet();
        }
        String inner = rawSpec.substring(open + 1, close);
        Set<String> keys = new LinkedHashSet<>();
        for (String pair : inner.split(",")) {
            int eq = pair.indexOf('=');
            String key = eq >= 0 ? pair.substring(0, eq) : pair;
            String normalized = P2SBackport.strip(key).toLowerCase(Locale.ROOT);
            if (!normalized.isEmpty()) {
                keys.add(normalized);
            }
        }
        return keys;
    }

    public static String formatPropertySummary(List<PropertySpec> props) {
        if (props == null || props.isEmpty()) {
            return "(no blockstate properties)";
        }
        List<String> parts = new ArrayList<>();
        for (PropertySpec prop : props) {
            parts.add(prop.name() + "=[" + String.join(", ", prop.values()) + "] (default=" + prop.defaultValue() + ")");
        }
        return String.join("; ", parts);
    }

    /**
     * Transforms an inline BlockState specification string (containing optional {@code [k=v,...]})
     * under 90-degree Y rotation or axis mirror. Uses the live game registry when available, and falls
     * back to pure-Java property transformation in unbootstrapped unit test environments.
     */
    public static String transformBlockSpecRotateY(String spec, int quarterTurns) {
        int turns = ((quarterTurns % 4) + 4) % 4;
        if (turns == 0 || spec == null || P2SBackport.isBlank(spec)) {
            return spec;
        }
        try {
            RawParseResult parsed = P2SGameCompat.parseBlockStateRaw(P2SBackport.strip(spec));
            if (parsed != null && parsed.state() != null) {
                BlockState rotated = P2SGameCompat.rotateBlockState(parsed.state(), turns);
                return serializePreservingExplicit(spec, parsed.state(), rotated);
            }
        } catch (Throwable ignored) {
            // Pure unit test environment without Minecraft Registry bootstrap: use bracket fallback below.
        }
        return transformBracketFallbackRotateY(spec, turns);
    }

    public static String transformBlockSpecMirror(String spec, String axis) {
        if (spec == null || P2SBackport.isBlank(spec) || axis == null) {
            return spec;
        }
        String normAxis = P2SBackport.strip(axis).toLowerCase(Locale.ROOT);
        try {
            RawParseResult parsed = P2SGameCompat.parseBlockStateRaw(P2SBackport.strip(spec));
            if (parsed != null && parsed.state() != null) {
                BlockState mirrored = P2SGameCompat.mirrorBlockState(parsed.state(), normAxis);
                return serializePreservingExplicit(spec, parsed.state(), mirrored);
            }
        } catch (Throwable ignored) {
            // Unbootstrapped unit test fallback below.
        }
        return transformBracketFallbackMirror(spec, normAxis);
    }

    private static String serializePreservingExplicit(String originalSpec, BlockState before, BlockState after) {
        if (after == null) {
            return originalSpec;
        }
        if (after.equals(before)) {
            return originalSpec;
        }
        Set<String> explicit = extractExplicitPropertyKeys(originalSpec);
        String id = P2SGameCompat.blockId(after);
        Map<String, String> values = P2SGameCompat.statePropertyValues(after);
        if (values == null || values.isEmpty()) {
            return id;
        }
        Map<String, String> defaults = P2SGameCompat.statePropertyValues(after.getBlock().defaultBlockState());
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, String> entry : values.entrySet()) {
            String key = entry.getKey();
            String val = entry.getValue();
            String def = defaults == null ? null : defaults.get(key);
            boolean isEdge = "north".equals(key) || "east".equals(key) || "south".equals(key) || "west".equals(key);
            if ((!isEdge && explicit.contains(key)) || !Objects.equals(val, def)) {
                out.add(key + "=" + val);
            }
        }
        return out.isEmpty() ? id : id + "[" + String.join(",", out) + "]";
    }

    static String transformBracketFallbackRotateY(String spec, int turns) {
        int open = spec.indexOf('[');
        int close = spec.lastIndexOf(']');
        if (open < 0 || close <= open) {
            return spec;
        }
        String head = spec.substring(0, open);
        String tail = spec.substring(close + 1);
        Map<String, String> map = parseBracketMap(spec.substring(open + 1, close));
        if (map.isEmpty()) {
            return spec;
        }
        Map<String, String> next = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : map.entrySet()) {
            String k = entry.getKey();
            String v = entry.getValue();
            if ("facing".equals(k)) {
                next.put(k, rotateCompassValue(v, turns));
            } else if ("axis".equals(k) && (turns % 2 == 1)) {
                next.put(k, "x".equals(v) ? "z" : "z".equals(v) ? "x" : v);
            } else if ("rotation".equals(k)) {
                try {
                    int rot = Integer.parseInt(v);
                    next.put(k, String.valueOf((rot + turns * 4) & 15));
                } catch (NumberFormatException ignored) {
                    next.put(k, v);
                }
            } else if ("north".equals(k) || "east".equals(k) || "south".equals(k) || "west".equals(k)) {
                next.put(rotateCompassValue(k, turns), v);
            } else {
                next.put(k, v);
            }
        }
        return formatBracketMap(head, next, tail);
    }

    static String transformBracketFallbackMirror(String spec, String axis) {
        int open = spec.indexOf('[');
        int close = spec.lastIndexOf(']');
        if (open < 0 || close <= open) {
            return spec;
        }
        String head = spec.substring(0, open);
        String tail = spec.substring(close + 1);
        Map<String, String> map = parseBracketMap(spec.substring(open + 1, close));
        if (map.isEmpty()) {
            return spec;
        }
        Map<String, String> next = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : map.entrySet()) {
            String k = entry.getKey();
            String v = entry.getValue();
            if ("facing".equals(k)) {
                next.put(k, mirrorFacingValue(v, axis));
            } else if ("hinge".equals(k) && ("x".equals(axis) || "z".equals(axis))) {
                next.put(k, "left".equals(v) ? "right" : "right".equals(v) ? "left" : v);
            } else if ("shape".equals(k) && ("x".equals(axis) || "z".equals(axis))) {
                if ("inner_left".equals(v)) next.put(k, "inner_right");
                else if ("inner_right".equals(v)) next.put(k, "inner_left");
                else if ("outer_left".equals(v)) next.put(k, "outer_right");
                else if ("outer_right".equals(v)) next.put(k, "outer_left");
                else next.put(k, v);
            } else if ("north".equals(k) || "east".equals(k) || "south".equals(k) || "west".equals(k)) {
                next.put(mirrorFacingValue(k, axis), v);
            } else if ("y".equals(axis) && ("half".equals(k) || "type".equals(k))) {
                next.put(k, "top".equals(v) ? "bottom" : "bottom".equals(v) ? "top" : v);
            } else if ("y".equals(axis) && "face".equals(k)) {
                next.put(k, "ceiling".equals(v) ? "floor" : "floor".equals(v) ? "ceiling" : v);
            } else {
                next.put(k, v);
            }
        }
        return formatBracketMap(head, next, tail);
    }

    private static Map<String, String> parseBracketMap(String inner) {
        Map<String, String> map = new LinkedHashMap<>();
        for (String pair : inner.split(",")) {
            int eq = pair.indexOf('=');
            if (eq <= 0) {
                continue;
            }
            String k = P2SBackport.strip(pair.substring(0, eq)).toLowerCase(Locale.ROOT);
            String v = P2SBackport.strip(pair.substring(eq + 1)).toLowerCase(Locale.ROOT);
            if (!k.isEmpty()) {
                map.put(k, v);
            }
        }
        return map;
    }

    private static String formatBracketMap(String head, Map<String, String> map, String tail) {
        List<String> parts = new ArrayList<>();
        for (Map.Entry<String, String> entry : map.entrySet()) {
            parts.add(entry.getKey() + "=" + entry.getValue());
        }
        return head + "[" + String.join(",", parts) + "]" + tail;
    }

    private static String rotateCompassValue(String val, int turns) {
        for (int i = 0; i < COMPASS.length; i++) {
            if (COMPASS[i].equals(val)) {
                return COMPASS[(i + turns) % 4];
            }
        }
        return val;
    }

    private static String mirrorFacingValue(String val, String axis) {
        if ("x".equals(axis)) {
            return "east".equals(val) ? "west" : "west".equals(val) ? "east" : val;
        }
        if ("z".equals(axis)) {
            return "north".equals(val) ? "south" : "south".equals(val) ? "north" : val;
        }
        if ("y".equals(axis)) {
            return "up".equals(val) ? "down" : "down".equals(val) ? "up" : val;
        }
        return val;
    }

    public static JsonObject handleDescribeBlockState(JsonElement argsElem) {
        JsonObject args = argsElem != null && argsElem.isJsonObject() ? argsElem.getAsJsonObject() : new JsonObject();
        List<String> queries = new ArrayList<>();
        if (args.has("block") && args.get("block").isJsonPrimitive()) {
            String single = P2SBackport.strip(args.get("block").getAsString());
            if (!single.isEmpty()) {
                queries.add(single);
            }
        }
        if (args.has("blocks") && args.get("blocks").isJsonArray()) {
            for (JsonElement elem : args.getAsJsonArray("blocks")) {
                if (elem != null && elem.isJsonPrimitive()) {
                    String q = P2SBackport.strip(elem.getAsString());
                    if (!q.isEmpty() && !queries.contains(q)) {
                        queries.add(q);
                        if (queries.size() >= MAX_DESCRIBE_BATCH) {
                            break;
                        }
                    }
                }
            }
        }
        if (queries.isEmpty()) {
            JsonObject err = new JsonObject();
            err.addProperty("ok", false);
            err.addProperty("tool", "describe_block_state");
            err.addProperty("error", "Provide 'block' or non-empty 'blocks' array");
            return err;
        }

        JsonObject payload = new JsonObject();
        payload.addProperty("ok", true);
        payload.addProperty("tool", "describe_block_state");
        payload.addProperty("minecraft_version", currentMcVersion());
        JsonArray results = new JsonArray();

        for (String query : queries) {
            JsonObject item = new JsonObject();
            item.addProperty("query", query);
            boolean hasSpec = query.indexOf('[') >= 0 || query.indexOf('{') >= 0;
            String baseId = extractBaseBlockId(query);
            Block block = findBlockLoose(baseId);
            if (block == null) {
                item.addProperty("exists", false);
                if (hasSpec) {
                    ParsedSpec parsed = parseDetailed(query);
                    item.addProperty("parsed_ok", false);
                    item.addProperty("error", parsed.error());
                } else {
                    item.addProperty("error", "Unknown block '" + query + "' in Minecraft " + currentMcVersion());
                }
                List<String> suggestions = StructureBuilder.searchBlockIds(baseId, 6);
                JsonArray sugArr = new JsonArray();
                suggestions.forEach(sugArr::add);
                item.add("suggestions", sugArr);
                results.add(item);
                continue;
            }

            String canonicalId = P2SGameCompat.blockId(block);
            item.addProperty("exists", true);
            item.addProperty("id", canonicalId);
            item.addProperty("default_state", P2SGameCompat.serializeBlockState(block.defaultBlockState()));

            if (hasSpec) {
                ParsedSpec parsed = parseDetailed(query);
                item.addProperty("parsed_ok", parsed.ok());
                if (parsed.ok()) {
                    item.addProperty("parsed_state", P2SGameCompat.serializeBlockState(parsed.state()));
                } else {
                    item.addProperty("parsed_error", parsed.error());
                }
            }

            List<PropertySpec> props = P2SGameCompat.describeBlockProperties(block);
            JsonArray propArr = new JsonArray();
            for (PropertySpec prop : props) {
                propArr.add(prop.toJson());
            }
            item.add("properties", propArr);
            results.add(item);
        }

        payload.add("blocks", results);
        return payload;
    }
}
