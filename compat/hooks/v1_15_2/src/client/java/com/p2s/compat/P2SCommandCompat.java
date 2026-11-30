package com.p2s.compat;

import com.p2s.P2SI18n;
import net.minecraft.client.Minecraft;

import java.util.List;
import java.util.function.IntSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** Client-side chat command dispatcher for MC <= 1.15.2 (pre-Fabric ClientCommandManager). */
public final class P2SCommandCompat {
    private static Runnable exportAction;
    private static IntSupplier reloadAction;
    private static Predicate<String> selectAction;
    private static Supplier<List<String>> availableIds;
    private static Supplier<String> currentThemeName;

    private P2SCommandCompat() {
    }

    public static void registerExportCommand(Runnable action) {
        exportAction = action;
    }

    public static void registerThemeCommand(
            IntSupplier reload,
            Predicate<String> select,
            Supplier<List<String>> ids,
            Supplier<String> currentTheme
    ) {
        reloadAction = reload;
        selectAction = select;
        availableIds = ids;
        currentThemeName = currentTheme;
    }

    public static boolean tryHandleClientCommand(String message) {
        if (message == null) {
            return false;
        }
        String trimmed = message.trim();
        if (!trimmed.equals("/p2s") && !trimmed.startsWith("/p2s ")) {
            return false;
        }
        String rest = trimmed.length() <= 4 ? "" : trimmed.substring(4).trim();
        Minecraft mc = Minecraft.getInstance();
        if (rest.equals("export") && exportAction != null) {
            exportAction.run();
            return true;
        }
        if (rest.equals("theme reload") && reloadAction != null && availableIds != null) {
            int errors = reloadAction.getAsInt();
            P2SClientLifecycleCompat.addChatMessage(mc,
                    P2SI18n.tr("message.p2s.theme.reloaded", availableIds.get().size(), errors));
            return true;
        }
        if (rest.startsWith("theme ") && selectAction != null && currentThemeName != null) {
            String id = rest.substring("theme ".length()).trim();
            if (!id.isEmpty()) {
                if (!selectAction.test(id)) {
                    P2SClientLifecycleCompat.addChatMessage(mc, P2SI18n.tr("message.p2s.theme.unknown", id));
                } else {
                    P2SClientLifecycleCompat.addChatMessage(mc, P2SI18n.tr("message.p2s.theme.selected", currentThemeName.get()));
                }
                return true;
            }
        }
        return false;
    }
}
