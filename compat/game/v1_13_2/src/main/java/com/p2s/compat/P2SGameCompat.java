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
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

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

    public static BlockState parseBlockState(String state) {
        try {
            return new BlockArgumentParser(new StringReader(state), false).parse(false).method_9669();
        } catch (Exception ex) {
            return null;
        }
    }

    public static String serializeBlockState(BlockState state) {
        return BlockArgumentParser.method_9685(state, null);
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

    public static void execute(MinecraftServer server, Runnable task) {
        if (server != null && task != null) {
            server.submit(task);
        }
    }

    @SuppressWarnings("unchecked")
    public static BlockState applyFacing(BlockState state, String facing) {
        if (state == null || facing == null || com.p2s.P2SBackport.isBlank(facing)) {
            return state;
        }
        Direction dir = directionByName(facing.trim().toLowerCase());
        if (dir == null) {
            return state;
        }
        for (Property<?> property : state.getProperties()) {
            if (property.getType() == Direction.class && property.getValues().contains(dir)) {
                return state.setValue((Property<Direction>) property, dir);
            }
        }
        return state;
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
}
