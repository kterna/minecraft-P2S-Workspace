package com.p2s.compat;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.p2s.P2SI18n;
import net.fabricmc.fabric.api.client.command.v1.ClientCommandManager;
import net.minecraft.commands.SharedSuggestionProvider;

import java.util.List;
import java.util.function.IntSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** Client-side Brigadier command registration helpers for Fabric Command API v1 (MC 1.16-1.18.2). */
public final class P2SCommandCompat {
    private P2SCommandCompat() {
    }

    public static void registerExportCommand(Runnable exportAction) {
        ClientCommandManager.DISPATCHER.register(
                ClientCommandManager.literal("p2s").then(ClientCommandManager.literal("export").executes(ctx -> {
                    exportAction.run();
                    return 1;
                })));
    }

    public static void registerThemeCommand(
            IntSupplier reloadAction,
            Predicate<String> selectAction,
            Supplier<List<String>> availableIds,
            Supplier<String> currentThemeName
    ) {
        ClientCommandManager.DISPATCHER.register(
                ClientCommandManager.literal("p2s").then(ClientCommandManager.literal("theme")
                        .then(ClientCommandManager.literal("reload").executes(ctx -> {
                            int errors = reloadAction.getAsInt();
                            ctx.getSource().sendFeedback(P2SI18n.tr("message.p2s.theme.reloaded",
                                    availableIds.get().size(), errors));
                            return errors == 0 ? 1 : 0;
                        }))
                        .then(ClientCommandManager.argument("id", StringArgumentType.greedyString())
                                .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(
                                        availableIds.get().stream(), builder))
                                .executes(ctx -> {
                                    String id = StringArgumentType.getString(ctx, "id");
                                    if (!selectAction.test(id)) {
                                        ctx.getSource().sendError(P2SI18n.tr("message.p2s.theme.unknown", id));
                                        return 0;
                                    }
                                    ctx.getSource().sendFeedback(P2SI18n.tr("message.p2s.theme.selected",
                                            currentThemeName.get()));
                                    return 1;
                                }))));
    }
}
