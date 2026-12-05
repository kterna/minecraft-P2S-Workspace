package com.p2s.compat;

import com.mojang.brigadier.StringReader;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Util;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/** Game, registry, blockstate, and player identity helpers for MC 1.21.11+ (Identifier & GameProfile record). */
public final class P2SGameCompat {
    private P2SGameCompat() {
    }

    public static String normalizeResourceId(String raw) {
        Identifier id = parseResourceId(raw);
        return id == null ? null : id.toString();
    }

    private static Identifier parseResourceId(String raw) {
        if (raw == null || raw.isBlank()) {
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
        if (id == null) {
            return null;
        }
        return BuiltInRegistries.BLOCK.getOptional(id).orElse(null);
    }

    public static BlockState defaultBlockState(String rawId) {
        Block block = findBlock(rawId);
        return block == null ? null : block.defaultBlockState();
    }

    public static Iterable<String> allBlockIds() {
        List<String> ids = new ArrayList<>(BuiltInRegistries.BLOCK.keySet().size());
        for (Identifier id : BuiltInRegistries.BLOCK.keySet()) {
            ids.add(id.toString());
        }
        return ids;
    }

    public static String blockId(BlockState state) {
        return state == null ? "" : blockId(state.getBlock());
    }

    public static String blockId(Block block) {
        return block == null ? "" : BuiltInRegistries.BLOCK.getKey(block).toString();
    }

    public static String normalizeItemId(String rawItemId) {
        if (rawItemId == null || rawItemId.isBlank()) {
            return null;
        }
        String trimmed = rawItemId.trim().toLowerCase();
        Identifier id = parseResourceId(trimmed);
        if (id == null || !BuiltInRegistries.ITEM.containsKey(id)) {
            return null;
        }
        return id.toString();
    }

    public static boolean isItemWithId(Item item, String configuredId) {
        if (item == null) {
            return false;
        }
        Identifier id = Identifier.tryParse(configuredId);
        if (id == null) {
            return false;
        }
        Item target = BuiltInRegistries.ITEM.getOptional(id).orElse(null);
        return target != null && target == item;
    }

    public static ItemStack iconForBlock(String blockId) {
        Identifier id = Identifier.tryParse(blockId);
        if (id == null) {
            return ItemStack.EMPTY;
        }
        Block block = BuiltInRegistries.BLOCK.getOptional(id).orElse(null);
        return block == null ? ItemStack.EMPTY : new ItemStack(block.asItem());
    }

    public static com.p2s.BlockStateSupport.RawParseResult parseBlockStateRaw(String state) {
        if (state == null || state.isBlank()) {
            return com.p2s.BlockStateSupport.rawFail("Block specification is blank");
        }
        try {
            StringReader reader = new StringReader(state.strip());
            BlockState parsed = BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK, reader, false).blockState();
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
        return BlockStateParser.serialize(state);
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
        for (T val : prop.getPossibleValues()) {
            values.add(prop.getName(val));
        }
        String defaultVal = prop.getName(def.getValue(prop));
        return new com.p2s.BlockStateSupport.PropertySpec(prop.getName(), propertyTypeName(prop.getValueClass()), values, defaultVal);
    }

    private static String propertyTypeName(Class<?> valueClass) {
        if (valueClass == Boolean.class) return "boolean";
        if (valueClass == Integer.class) return "int";
        if (valueClass == Direction.class) return "direction";
        return "enum";
    }

    @SuppressWarnings("unchecked")
    private static <T extends Comparable<T>> String valueName(BlockState state, Property<T> prop) {
        return prop.getName(state.getValue(prop));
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
        Optional<T> parsed = prop.getValue(valueName);
        return parsed.isPresent() ? state.setValue(prop, parsed.get()) : null;
    }

    public static BlockState rotateBlockState(BlockState state, int quarterTurns) {
        if (state == null) {
            return null;
        }
        int turns = ((quarterTurns % 4) + 4) % 4;
        switch (turns) {
            case 1: return state.rotate(Rotation.CLOCKWISE_90);
            case 2: return state.rotate(Rotation.CLOCKWISE_180);
            case 3: return state.rotate(Rotation.COUNTERCLOCKWISE_90);
            default: return state;
        }
    }

    public static BlockState mirrorBlockState(BlockState state, String axis) {
        if (state == null || axis == null) {
            return state;
        }
        String norm = axis.trim().toLowerCase(Locale.ROOT);
        if ("x".equals(norm)) {
            return state.mirror(Mirror.FRONT_BACK);
        }
        if ("z".equals(norm)) {
            return state.mirror(Mirror.LEFT_RIGHT);
        }
        if ("y".equals(norm)) {
            return com.p2s.BlockStateSupport.mirrorVertical(state);
        }
        return state;
    }

    @SuppressWarnings("unchecked")
    public static com.p2s.BlockStateSupport.FacingResult applyFacingStrict(BlockState state, String facing) {
        if (state == null) {
            return com.p2s.BlockStateSupport.facingFail("Cannot apply facing to null block state");
        }
        if (facing == null || facing.isBlank()) {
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
            if (property.getValueClass() == Direction.class) {
                matchedDirProp = property;
                if (property.getPossibleValues().contains(dir)) {
                    return com.p2s.BlockStateSupport.facingOk(state.setValue((Property<Direction>) property, dir));
                }
            }
        }
        if (matchedDirProp != null) {
            List<String> allowed = new ArrayList<>();
            for (Object v : matchedDirProp.getPossibleValues()) {
                allowed.add(((Property<Direction>) matchedDirProp).getName((Direction) v));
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

    public static String playerName(Player player) {
        return player == null ? "" : player.getGameProfile().name();
    }

    public static MinecraftServer serverOf(ServerPlayer player) {
        return player == null ? null : player.level().getServer();
    }

    public static ServerLevel serverLevel(ServerPlayer player) {
        return player == null ? null : player.level();
    }

    public static boolean canUseP2S(ServerPlayer player) {
        if (player == null || player.isSpectator()) {
            return false;
        }
        if (player.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER)) {
            return true;
        }
        MinecraftServer server = serverOf(player);
        return server != null
                && !server.isDedicatedServer()
                && server.isSingleplayer()
                && server.getSingleplayerProfile() != null
                && server.getSingleplayerProfile().equals(player.getGameProfile());
    }

    public static String dimensionId(ServerPlayer player) {
        return dimensionId(serverLevel(player));
    }

    public static String dimensionId(ServerLevel level) {
        return level == null || level.dimension() == null ? "" : level.dimension().identifier().toString();
    }

    public static Direction directionByName(String raw) {
        return Direction.byName(raw);
    }

    public static void displayClientMessage(ServerPlayer player, Component message, boolean overlay) {
        if (player != null && message != null) {
            player.displayClientMessage(message, overlay);
        }
    }

    public static long millis() {
        return Util.getMillis();
    }

    public static Component literal(String text) {
        return Component.literal(text == null ? "" : text);
    }

    public static Component translatable(String key, Object... args) {
        return Component.translatable(key, args);
    }

    public static Component emptyText() {
        return Component.empty();
    }

    public static Component append(Component base, Component child) {
        Component root = base == null ? emptyText() : base;
        if (child == null) {
            return root;
        }
        return (root instanceof MutableComponent ? (MutableComponent) root : root.copy()).append(child);
    }

    public static Component withStyle(Component base, ChatFormatting... styles) {
        Component root = base == null ? emptyText() : base;
        if (styles == null || styles.length == 0) {
            return root;
        }
        return (root instanceof MutableComponent ? (MutableComponent) root : root.copy()).withStyle(styles);
    }

    public static net.minecraft.world.phys.Vec3 eyePosition(net.minecraft.world.entity.Entity entity) {
        return entity.getEyePosition();
    }

    public static float yRot(net.minecraft.world.entity.Entity entity) {
        return entity.getYRot();
    }

    public static net.minecraft.core.BlockPos blockPosition(net.minecraft.world.entity.Entity entity) {
        return entity == null ? new net.minecraft.core.BlockPos(0, 0, 0) : entity.blockPosition();
    }

    public static net.minecraft.world.phys.Vec3 entityPosition(net.minecraft.world.entity.Entity entity) {
        return entity == null ? new net.minecraft.world.phys.Vec3(0.0, 0.0, 0.0) : entity.position();
    }

    public static Item findItem(String rawId) {
        Identifier id = parseResourceId(rawId);
        return id == null ? null : BuiltInRegistries.ITEM.getOptional(id).orElse(null);
    }

    public static Iterable<String> allItemIds() {
        List<String> ids = new ArrayList<>(BuiltInRegistries.ITEM.keySet().size());
        for (Identifier id : BuiltInRegistries.ITEM.keySet()) {
            ids.add(id.toString());
        }
        return ids;
    }

    public static String itemId(Item item) {
        return item == null ? "" : BuiltInRegistries.ITEM.getKey(item).toString();
    }

    public static String itemDisplayName(ItemStack stack) {
        return stack == null ? "" : stack.getHoverName().getString();
    }
    public static void execute(MinecraftServer server, Runnable task) {
        if (server != null && task != null) {
            server.execute(task);
        }
    }

    public static boolean canSurvive(BlockState state, net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos pos) {
        if (state == null || level == null || pos == null) {
            return true;
        }
        try {
            return state.canSurvive(level, pos);
        } catch (Throwable ignored) {
            return true;
        }
    }

    public static int blockLight(net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos pos) {
        if (level == null || pos == null) {
            return 15;
        }
        return level.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, pos);
    }

    public static boolean isFullCollisionBlock(BlockState state, net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos pos) {
        if (state == null || level == null || pos == null) {
            return false;
        }
        return state.isCollisionShapeFullBlock(level, pos);
    }

    /**
     * Recomputes {@code state}'s neighbour-dependent properties (fence/pane/wall connections, stair shape,
     * redstone wire sides, ...) from the blocks currently around {@code pos}.
     */
    public static BlockState updateFromNeighbourShapes(net.minecraft.server.level.ServerLevel level,
                                                       net.minecraft.core.BlockPos pos, BlockState state) {
        return Block.updateFromNeighbourShapes(state, level, pos);
    }

    /** True when the block has any collision box (stone, slabs, fences, glass panes; not torches, flowers, signs). */
    public static boolean hasCollision(BlockState state, net.minecraft.server.level.ServerLevel level,
                                       net.minecraft.core.BlockPos pos) {
        if (state == null || level == null || pos == null) {
            return false;
        }
        try {
            return !state.getCollisionShape(level, pos).isEmpty();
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
            return !state.getFluidState().isEmpty();
        } catch (Throwable ignored) {
            return false;
        }
    }
}
