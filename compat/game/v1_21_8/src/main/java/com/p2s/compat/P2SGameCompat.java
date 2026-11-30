package com.p2s.compat;

import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

import java.util.ArrayList;
import java.util.List;

/** Game, registry, blockstate, and player identity helpers for MC 1.21.6-1.21.8. */
public final class P2SGameCompat {
    private P2SGameCompat() {
    }

    public static String normalizeResourceId(String raw) {
        ResourceLocation id = parseResourceId(raw);
        return id == null ? null : id.toString();
    }

    private static ResourceLocation parseResourceId(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        ResourceLocation id = ResourceLocation.tryParse(raw);
        if (id == null && !raw.contains(":")) {
            id = ResourceLocation.tryParse("minecraft:" + raw);
        }
        return id;
    }

    public static Block findBlock(String rawId) {
        ResourceLocation id = parseResourceId(rawId);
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
        for (ResourceLocation id : BuiltInRegistries.BLOCK.keySet()) {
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
        ResourceLocation id = parseResourceId(trimmed);
        if (id == null || !BuiltInRegistries.ITEM.containsKey(id)) {
            return null;
        }
        return id.toString();
    }

    public static boolean isItemWithId(Item item, String configuredId) {
        if (item == null) {
            return false;
        }
        ResourceLocation id = ResourceLocation.tryParse(configuredId);
        if (id == null) {
            return false;
        }
        Item target = BuiltInRegistries.ITEM.getOptional(id).orElse(null);
        return target != null && target == item;
    }

    public static ItemStack iconForBlock(String blockId) {
        ResourceLocation id = ResourceLocation.tryParse(blockId);
        if (id == null) {
            return ItemStack.EMPTY;
        }
        Block block = BuiltInRegistries.BLOCK.getOptional(id).orElse(null);
        return block == null ? ItemStack.EMPTY : new ItemStack(block.asItem());
    }

    public static BlockState parseBlockState(String state) {
        try {
            return BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK, state, false).blockState();
        } catch (Exception ex) {
            return null;
        }
    }

    public static String serializeBlockState(BlockState state) {
        return BlockStateParser.serialize(state);
    }

    @SuppressWarnings("unchecked")
    public static BlockState applyFacing(BlockState state, String facing) {
        if (state == null || facing == null || facing.isBlank()) {
            return state;
        }
        Direction dir = directionByName(facing.trim().toLowerCase());
        if (dir == null) {
            return state;
        }
        for (Property<?> property : state.getProperties()) {
            if (property.getValueClass() == Direction.class && property.getPossibleValues().contains(dir)) {
                return state.setValue((Property<Direction>) property, dir);
            }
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
        return player == null ? null : player.level();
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
        ResourceLocation id = parseResourceId(rawId);
        return id == null ? null : BuiltInRegistries.ITEM.getOptional(id).orElse(null);
    }

    public static Iterable<String> allItemIds() {
        List<String> ids = new ArrayList<>(BuiltInRegistries.ITEM.keySet().size());
        for (ResourceLocation id : BuiltInRegistries.ITEM.keySet()) {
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
}
