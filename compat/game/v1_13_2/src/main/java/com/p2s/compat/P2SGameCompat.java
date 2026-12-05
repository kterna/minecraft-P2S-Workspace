package com.p2s.compat;

import com.mojang.brigadier.StringReader;
import net.minecraft.ChatFormatting;
import net.minecraft.command.argument.BlockArgumentParser;
import net.minecraft.network.chat.Component;
import net.minecraft.registry.Registry;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.text.LiteralTextContent;
import net.minecraft.text.TranslatableTextContent;
import net.minecraft.util.Identifier;
import net.minecraft.util.Util;
import net.minecraft.util.math.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.state.property.Property;
import net.minecraft.util.BlockMirror;
import net.minecraft.util.BlockRotation;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/** Game, registry, blockstate, component, and player identity helpers for MC 1.13.2 (Legacy Fabric). */
public final class P2SGameCompat {
    private P2SGameCompat() {
    }

    public static String normalizeResourceId(String raw) {
        Identifier id = parseResourceId(raw);
        return id == null ? null : id.toString();
    }

    private static Identifier parseResourceId(String raw) {
        if (raw == null || com.p2s.P2SBackport.isBlank(raw)) {
            return null;
        }
        Identifier id = Identifier.tryParse(raw);
        if (id == null && !raw.contains(":")) {
            id = Identifier.tryParse("minecraft:" + raw);
        }
        return id;
    }

    public static Block findBlock(String rawId) {
        Identifier id = parseResourceId(rawId);
        if (id == null || !Registry.BLOCK.containsId(id)) {
            return null;
        }
        return Registry.BLOCK.get(id);
    }

    public static BlockState defaultBlockState(String rawId) {
        Block block = findBlock(rawId);
        return block == null ? null : block.defaultBlockState();
    }

    public static Iterable<String> allBlockIds() {
        List<String> ids = new ArrayList<>(Registry.BLOCK.getIds().size());
        for (Identifier id : Registry.BLOCK.getIds()) {
            ids.add(id.toString());
        }
        return ids;
    }

    public static String blockId(BlockState state) {
        return state == null ? "" : blockId(state.getBlock());
    }

    public static String blockId(Block block) {
        if (block == null) {
            return "";
        }
        Identifier id = Registry.BLOCK.getId(block);
        return id == null ? "" : id.toString();
    }

    public static String normalizeItemId(String rawItemId) {
        if (rawItemId == null || com.p2s.P2SBackport.isBlank(rawItemId)) {
            return null;
        }
        String trimmed = rawItemId.trim().toLowerCase();
        Identifier id = parseResourceId(trimmed);
        if (id == null || !Registry.ITEM.containsId(id)) {
            return null;
        }
        return id.toString();
    }

    public static boolean isItemWithId(Item item, String configuredId) {
        if (item == null) {
            return false;
        }
        Identifier id = Identifier.tryParse(configuredId);
        if (id == null || !Registry.ITEM.containsId(id)) {
            return false;
        }
        Item target = Registry.ITEM.get(id);
        return target != null && target == item;
    }

    public static ItemStack iconForBlock(String blockId) {
        Identifier id = Identifier.tryParse(blockId);
        if (id == null || !Registry.BLOCK.containsId(id)) {
            return ItemStack.EMPTY;
        }
        Block block = Registry.BLOCK.get(id);
        return block == null ? ItemStack.EMPTY : new ItemStack(Item.byBlock(block));
    }

    public static com.p2s.BlockStateSupport.RawParseResult parseBlockStateRaw(String state) {
        if (state == null || com.p2s.P2SBackport.isBlank(state)) {
            return com.p2s.BlockStateSupport.rawFail("Block specification is blank");
        }
        try {
            StringReader reader = new StringReader(com.p2s.P2SBackport.strip(state));
            BlockState parsed = new BlockArgumentParser(reader, false).parse(false).method_9669();
            if (reader.canRead()) {
                return com.p2s.BlockStateSupport.rawFail("Unexpected trailing input '" + reader.getRemaining() + "'");
            }
            if (parsed == null) {
                return com.p2s.BlockStateSupport.rawFail("BlockState parser returned null");
            }
            return com.p2s.BlockStateSupport.rawOk(parsed);
        } catch (Exception ex) {
            return com.p2s.BlockStateSupport.rawFail(ex.getMessage());
        }
    }

    public static BlockState parseBlockState(String state) {
        return com.p2s.BlockStateSupport.parseOrNull(state);
    }

    public static String serializeBlockState(BlockState state) {
        return BlockArgumentParser.method_9685(state, null);
    }

    public static List<com.p2s.BlockStateSupport.PropertySpec> describeBlockProperties(Block block) {
        if (block == null) {
            return com.p2s.P2SBackport.listOf();
        }
        BlockState def = block.defaultBlockState();
        List<com.p2s.BlockStateSupport.PropertySpec> out = new ArrayList<>();
        for (Property<?> prop : def.getProperties()) {
            out.add(buildPropertySpec(def, prop));
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private static <T extends Comparable<T>> com.p2s.BlockStateSupport.PropertySpec buildPropertySpec(
            BlockState def, Property<T> prop) {
        List<String> values = new ArrayList<>();
        for (T val : prop.getValues()) {
            values.add(prop.name(val));
        }
        String defaultVal = prop.name(def.getValue(prop));
        return new com.p2s.BlockStateSupport.PropertySpec(prop.getName(), propertyTypeName(prop.getType()), values, defaultVal);
    }

    private static String propertyTypeName(Class<?> valueClass) {
        if (valueClass == Boolean.class) return "boolean";
        if (valueClass == Integer.class) return "int";
        if (valueClass == Direction.class) return "direction";
        return "enum";
    }

    @SuppressWarnings("unchecked")
    private static <T extends Comparable<T>> String valueName(BlockState state, Property<T> prop) {
        return prop.name(state.getValue(prop));
    }

    public static Map<String, String> statePropertyValues(BlockState state) {
        Map<String, String> map = new LinkedHashMap<>();
        if (state == null) {
            return map;
        }
        for (Property<?> prop : state.getProperties()) {
            map.put(prop.getName(), valueName(state, prop));
        }
        return map;
    }

    @SuppressWarnings("unchecked")
    public static BlockState setBlockPropertyValue(BlockState state, String propName, String valueName) {
        if (state == null || propName == null || valueName == null) {
            return null;
        }
        for (Property<?> rawProp : state.getProperties()) {
            if (!propName.equals(rawProp.getName())) {
                continue;
            }
            return setTypedProperty(state, (Property) rawProp, valueName);
        }
        return null;
    }

    private static <T extends Comparable<T>> BlockState setTypedProperty(BlockState state, Property<T> prop, String valueName) {
        Optional<T> parsed = prop.parse(valueName);
        return parsed.isPresent() ? state.setValue(prop, parsed.get()) : null;
    }

    public static BlockState rotateBlockState(BlockState state, int quarterTurns) {
        if (state == null) {
            return null;
        }
        int turns = ((quarterTurns % 4) + 4) % 4;
        switch (turns) {
            case 1: return state.method_0_14560(BlockRotation.CLOCKWISE_90);
            case 2: return state.method_0_14560(BlockRotation.CLOCKWISE_180);
            case 3: return state.method_0_14560(BlockRotation.COUNTERCLOCKWISE_90);
            default: return state;
        }
    }

    public static BlockState mirrorBlockState(BlockState state, String axis) {
        if (state == null || axis == null) {
            return state;
        }
        String norm = axis.trim().toLowerCase(Locale.ROOT);
        if ("x".equals(norm)) {
            return state.method_0_14559(BlockMirror.FRONT_BACK);
        }
        if ("z".equals(norm)) {
            return state.method_0_14559(BlockMirror.LEFT_RIGHT);
        }
        if ("y".equals(norm)) {
            return com.p2s.BlockStateSupport.mirrorVertical(state);
        }
        return state;
    }

    public static String playerName(Player player) {
        return player == null ? "" : player.getGameProfile().getName();
    }

    public static MinecraftServer serverOf(ServerPlayer player) {
        return player == null ? null : player.getServer();
    }

    public static ServerLevel serverLevel(ServerPlayer player) {
        return player == null ? null : player.method_14220();
    }

    public static boolean canUseP2S(ServerPlayer player) {
        if (player == null || player.isSpectator()) {
            return false;
        }
        if (player.hasPermissionLevel(2)) {
            return true;
        }
        MinecraftServer server = serverOf(player);
        return server != null && !server.isDedicated() && server.isSingleplayer() && player.isCreative();
    }

    public static String dimensionId(ServerPlayer player) {
        return dimensionId(serverLevel(player));
    }

    public static String dimensionId(ServerLevel level) {
        if (level == null || level.dimension == null) {
            return "";
        }
        net.minecraft.world.dimension.DimensionType type = level.dimension.getType();
        Identifier id = type == null ? null : net.minecraft.world.dimension.DimensionType.getId(type);
        return id == null ? "" : id.toString();
    }

    public static void execute(MinecraftServer server, Runnable task) {
        if (server != null && task != null) {
            server.submit(task);
        }
    }

    @SuppressWarnings("unchecked")
    public static com.p2s.BlockStateSupport.FacingResult applyFacingStrict(BlockState state, String facing) {
        if (state == null) {
            return com.p2s.BlockStateSupport.facingFail("Cannot apply facing to null block state");
        }
        if (facing == null || com.p2s.P2SBackport.isBlank(facing)) {
            return com.p2s.BlockStateSupport.facingOk(state);
        }
        String norm = facing.trim().toLowerCase(Locale.ROOT);
        Direction dir = directionByName(norm);
        if (dir == null) {
            return com.p2s.BlockStateSupport.facingFail(
                    "Invalid facing '" + facing + "' (expected north, south, east, west, up, or down)");
        }
        Property<?> matchedDirProp = null;
        for (Property<?> property : state.getProperties()) {
            if (property.getType() == Direction.class) {
                matchedDirProp = property;
                if (property.getValues().contains(dir)) {
                    return com.p2s.BlockStateSupport.facingOk(state.setValue((Property<Direction>) property, dir));
                }
            }
        }
        if (matchedDirProp != null) {
            List<String> allowed = new ArrayList<>();
            for (Object v : matchedDirProp.getValues()) {
                allowed.add(((Property<Direction>) matchedDirProp).name((Direction) v));
            }
            return com.p2s.BlockStateSupport.buildFacingMismatchError(state, facing, matchedDirProp.getName(), allowed);
        }
        return com.p2s.BlockStateSupport.buildFacingMismatchError(state, facing, null, null);
    }

    public static BlockState applyFacing(BlockState state, String facing) {
        com.p2s.BlockStateSupport.FacingResult result = applyFacingStrict(state, facing);
        if (result == null || !result.ok()) {
            throw new IllegalArgumentException(result == null ? "Invalid facing" : result.error());
        }
        return result.state();
    }

    public static Direction directionByName(String raw) {
        return Direction.byName(raw);
    }

    public static void displayClientMessage(ServerPlayer player, Component message, boolean overlay) {
        if (player != null && message != null) {
            player.sendMessage(message, overlay);
        }
    }

    public static long millis() {
        return Util.getMeasuringTimeMs();
    }

    public static Component literal(String text) {
        return new LiteralTextContent(text == null ? "" : text);
    }

    public static Component translatable(String key, Object... args) {
        return new TranslatableTextContent(key, args);
    }

    public static Component emptyText() {
        return new LiteralTextContent("");
    }

    public static Component append(Component base, Component child) {
        Component root = base == null ? emptyText() : base;
        return child == null ? root : root.append(child);
    }

    public static Component withStyle(Component base, ChatFormatting... styles) {
        Component root = base == null ? emptyText() : base;
        return styles == null || styles.length == 0 ? root : root.withStyle(styles);
    }

    public static Vec3 eyePosition(Entity entity) {
        return new Vec3(entity.x, entity.y + entity.getEyeHeight(), entity.z);
    }

    public static float yRot(Entity entity) {
        return entity.yRot;
    }

    public static net.minecraft.core.BlockPos blockPosition(Entity entity) {
        return entity == null ? new net.minecraft.core.BlockPos(0, 0, 0) : new net.minecraft.core.BlockPos(entity.x, entity.y, entity.z);
    }

    public static Vec3 entityPosition(Entity entity) {
        return entity == null ? new Vec3(0.0, 0.0, 0.0) : new Vec3(entity.x, entity.y, entity.z);
    }

    public static Item findItem(String rawId) {
        Identifier id = parseResourceId(rawId);
        if (id == null || !Registry.ITEM.containsId(id)) {
            return null;
        }
        return Registry.ITEM.get(id);
    }

    public static Iterable<String> allItemIds() {
        List<String> ids = new ArrayList<>(Registry.ITEM.getIds().size());
        for (Identifier id : Registry.ITEM.getIds()) {
            ids.add(id.toString());
        }
        return ids;
    }

    public static String itemId(Item item) {
        if (item == null) {
            return "";
        }
        Identifier id = Registry.ITEM.getId(item);
        return id == null ? "" : id.toString();
    }

    public static String itemDisplayName(ItemStack stack) {
        return stack == null ? "" : stack.getName().getString();
    }

    public static boolean canSurvive(BlockState state, ServerLevel level, net.minecraft.core.BlockPos pos) {
        if (state == null || level == null || pos == null) {
            return true;
        }
        try {
            return state.method_0_14569(level, pos);
        } catch (Throwable ignored) {
            return true;
        }
    }

    public static int blockLight(ServerLevel level, net.minecraft.core.BlockPos pos) {
        if (level == null || pos == null) {
            return 15;
        }
        return level.method_0_508(net.minecraft.world.LightType.BLOCK, pos);
    }

    public static boolean isFullCollisionBlock(BlockState state, ServerLevel level, net.minecraft.core.BlockPos pos) {
        if (state == null || level == null || pos == null) {
            return false;
        }
        return state.method_0_14578(level, pos);
    }

    /**
     * Recomputes {@code state}'s neighbour-dependent properties (fence/pane/wall connections, stair shape,
     * redstone wire sides, ...) from the blocks currently around {@code pos}.
     */
    public static BlockState updateFromNeighbourShapes(net.minecraft.server.level.ServerLevel level,
                                                       net.minecraft.core.BlockPos pos, BlockState state) {
        return Block.method_9510(state, level, pos);
    }

    /** True when the block has any collision box (stone, slabs, fences, glass panes; not torches, flowers, signs). */
    public static boolean hasCollision(BlockState state, net.minecraft.server.level.ServerLevel level,
                                       net.minecraft.core.BlockPos pos) {
        if (state == null || level == null || pos == null) {
            return false;
        }
        try {
            return !state.getBlock().method_9549(state, level, pos).isEmpty();
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** True when the state holds a fluid (water, lava, or a waterlogged block). */
    public static boolean hasFluid(BlockState state) {
        if (state == null) {
            return false;
        }
        try {
            return !state.method_0_15989().isEmpty();
        } catch (Throwable ignored) {
            return false;
        }
    }
}
