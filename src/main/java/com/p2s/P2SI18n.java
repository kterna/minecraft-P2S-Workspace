package com.p2s;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.p2s.compat.P2SGameCompat;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class P2SI18n {
    public static final String ROLE_USER = "user";
    public static final String ROLE_ASSISTANT = "assistant";
    public static final String ROLE_SYSTEM = "system";

    private P2SI18n() {
    }

    public static Component tr(String key, Object... args) {
        return P2SGameCompat.translatable(key, args);
    }

    public static Component lit(String text) {
        return P2SGameCompat.literal(text);
    }

    public static Component empty() {
        return P2SGameCompat.emptyText();
    }

    public static Component append(Component base, Component child) {
        return P2SGameCompat.append(base, child);
    }

    public static Component withStyle(Component base, ChatFormatting... styles) {
        return P2SGameCompat.withStyle(base, styles);
    }

    public static Component literalOrEmpty(String text) {
        return text == null || P2SBackport.isBlank(text) ? empty() : lit(text);
    }

    public static Component resolve(String key, JsonElement args, String fallback) {
        if (key != null && !P2SBackport.isBlank(key)) {
            return tr(key, translationArgs(args));
        }
        return literalOrEmpty(fallback);
    }

    public static Component resolve(String key, String argsJson, String fallback) {
        JsonElement parsed = null;
        if (argsJson != null && !P2SBackport.isBlank(argsJson)) {
            try {
                parsed = P2SJson.parse(argsJson);
            } catch (Exception ignored) {
                parsed = null;
            }
        }
        return resolve(key, parsed, fallback);
    }

    public static Component resolvePayload(JsonObject payload, String keyField, String argsField, String fallbackField) {
        if (payload == null) {
            return empty();
        }
        String key = getString(payload, keyField);
        JsonElement args = payload.has(argsField) ? payload.get(argsField) : null;
        String fallback = getString(payload, fallbackField);
        return resolve(key, args, fallback);
    }

    public static Object[] translationArgs(JsonElement args) {
        if (args == null || args.isJsonNull()) {
            return new Object[0];
        }
        List<Object> values = new ArrayList<>();
        if (args.isJsonArray()) {
            JsonArray array = args.getAsJsonArray();
            for (JsonElement element : array) {
                values.add(translationArg(element));
            }
        } else {
            values.add(translationArg(args));
        }
        return values.toArray();
    }

    private static Object translationArg(JsonElement element) {
        if (element == null || element.isJsonNull()) {
            return "";
        }
        if (element.isJsonPrimitive()) {
            JsonPrimitive primitive = element.getAsJsonPrimitive();
            if (primitive.isBoolean()) {
                return primitive.getAsBoolean();
            }
            if (primitive.isNumber()) {
                return primitive.getAsNumber();
            }
            return primitive.getAsString();
        }
        return element.toString();
    }

    public static String getString(JsonObject obj, String key) {
        if (obj == null || key == null || !obj.has(key) || !obj.get(key).isJsonPrimitive()) {
            return "";
        }
        try {
            return obj.get(key).getAsString();
        } catch (Exception ignored) {
            return "";
        }
    }

    public static String normalizeRole(String role) {
        String lower = role == null ? "" : role.trim().toLowerCase(Locale.ROOT);
        if (lower.contains("you") || lower.contains("user")) {
            return ROLE_USER;
        }
        if (lower.contains("system")) {
            return ROLE_SYSTEM;
        }
        if (lower.contains("ai") || lower.contains("assistant")) {
            return ROLE_ASSISTANT;
        }
        return lower;
    }

    public static boolean isUserRole(String role) {
        return ROLE_USER.equals(normalizeRole(role));
    }

    public static boolean isAssistantRole(String role) {
        return ROLE_ASSISTANT.equals(normalizeRole(role));
    }

    public static boolean isSystemRole(String role) {
        return ROLE_SYSTEM.equals(normalizeRole(role));
    }

    public static Component roleComponent(String role) {
        String normalized = normalizeRole(role);
        switch (normalized) {
            case ROLE_USER:
                return tr("role.p2s.user");
            case ROLE_ASSISTANT:
                return tr("role.p2s.assistant");
            case ROLE_SYSTEM:
                return tr("role.p2s.system");
            default:
                return literalOrEmpty(role);
        }
    }

    public static String rolePrefix(String role) {
        Component label = roleComponent(role);
        String text = label.getString();
        return P2SBackport.isBlank(text) ? "" : text + ": ";
    }

    public static Component statusComponent(String status) {
        String normalized = status == null ? "" : status.trim().toLowerCase(Locale.ROOT);
        switch (normalized) {
            case "idle":
                return tr("status.p2s.idle");
            case "awaiting_confirm":
                return tr("status.p2s.awaiting_confirm");
            case "committed":
                return tr("status.p2s.committed");
            case "cancelled":
                return tr("status.p2s.cancelled");
            case "error":
                return tr("status.p2s.error");
            case "pending":
                return tr("status.p2s.pending");
            case "in_progress":
                return tr("status.p2s.in_progress");
            case "completed":
                return tr("status.p2s.completed");
            case "done":
                return tr("status.p2s.done");
            case "blocked":
                return tr("status.p2s.blocked");
            case "compacting":
                return tr("status.p2s.compacting");
            case "stopping":
                return tr("status.p2s.stopping");
            case "stopped":
                return tr("status.p2s.stopped");
            case "applying":
                return tr("status.p2s.applying");
            default:
                return literalOrEmpty(status);
        }
    }

    public static Component rollbackModeComponent(String mode) {
        String normalized = mode == null ? "" : mode.trim().toLowerCase(Locale.ROOT);
        switch (normalized) {
            case "session_only":
                return tr("status.p2s.rollback_mode.chat");
            case "workspace_and_session":
                return tr("status.p2s.rollback_mode.all");
            default:
                return literalOrEmpty(mode);
        }
    }

    public static Component checkpointLabelComponent(String label) {
        if (label == null || P2SBackport.isBlank(label)) {
            return empty();
        }
        String value = label.trim();
        if (value.equals("manual")) {
            return tr("screen.p2s.chat.checkpoint.label.manual");
        }
        if (value.startsWith("manual-")) {
            return tr("screen.p2s.chat.checkpoint.label.manual_numbered", value.substring("manual-".length()));
        }
        if (value.startsWith("apply:")) {
            return tr("screen.p2s.chat.checkpoint.label.apply", value.substring("apply:".length()));
        }
        if (value.startsWith("undo:")) {
            return tr("screen.p2s.chat.checkpoint.label.undo", value.substring("undo:".length()));
        }
        if (value.startsWith("redo:")) {
            return tr("screen.p2s.chat.checkpoint.label.redo", value.substring("redo:".length()));
        }
        if (value.startsWith("rollback:")) {
            return tr("screen.p2s.chat.checkpoint.label.rollback", value.substring("rollback:".length()));
        }
        return lit(value);
    }

    public static Component riskComponent(String risk) {
        String normalized = risk == null ? "" : risk.trim().toLowerCase(Locale.ROOT);
        switch (normalized) {
            case "high":
                return tr("risk.p2s.high");
            case "medium":
                return tr("risk.p2s.medium");
            case "low":
                return tr("risk.p2s.low");
            default:
                return literalOrEmpty(risk);
        }
    }
}
