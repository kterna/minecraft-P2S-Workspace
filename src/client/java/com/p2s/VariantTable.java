package com.p2s;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The variant table behind {@code confirm_variants}: before batch-building several buildings, the agent lists one row
 * per building (name, size, style, materials, ...) and the player edits cells, drops rows and confirms. Pure data, no
 * game classes, so it is unit-tested directly.
 */
public final class VariantTable {
    public static final int MAX_COLUMNS = 8;
    public static final int MAX_ROWS = 30;
    public static final int MAX_CELL_CHARS = 120;

    private final String title;
    private final List<String> columns;
    private final List<List<String>> rows;
    private final String note;

    public VariantTable(String title, List<String> columns, List<List<String>> rows, String note) {
        this.title = title == null ? "" : title;
        this.columns = Collections.unmodifiableList(new ArrayList<>(columns));
        List<List<String>> copy = new ArrayList<>();
        for (List<String> row : rows) {
            copy.add(Collections.unmodifiableList(new ArrayList<>(row)));
        }
        this.rows = Collections.unmodifiableList(copy);
        this.note = note == null ? "" : note;
    }

    public String title() { return title; }
    public List<String> columns() { return columns; }
    public List<List<String>> rows() { return rows; }
    /** The agent's note shown above the table (assumptions, what happens after confirmation). */
    public String note() { return note; }

    /** Thrown for invalid tool arguments; the message goes back to the model. */
    public static final class InvalidTable extends IllegalArgumentException {
        InvalidTable(String message) {
            super(message);
        }
    }

    /** Validates {@code confirm_variants} arguments: {title, columns[1..8], rows[1..30][cells], note?}. */
    public static VariantTable fromToolArgs(JsonObject args) {
        if (args == null) {
            throw new InvalidTable("Missing arguments");
        }
        String title = str(args, "title");
        if (title.isEmpty()) {
            throw new InvalidTable("title is required");
        }
        if (!args.has("columns") || !args.get("columns").isJsonArray()) {
            throw new InvalidTable("columns must be an array of column names");
        }
        List<String> columns = new ArrayList<>();
        for (JsonElement element : args.getAsJsonArray("columns")) {
            String name = element != null && element.isJsonPrimitive() ? clip(element.getAsString().trim()) : "";
            if (name.isEmpty()) {
                throw new InvalidTable("column names must be non-empty strings");
            }
            columns.add(name);
        }
        if (columns.isEmpty() || columns.size() > MAX_COLUMNS) {
            throw new InvalidTable("columns needs 1-" + MAX_COLUMNS + " entries, got " + columns.size());
        }
        if (!args.has("rows") || !args.get("rows").isJsonArray()) {
            throw new InvalidTable("rows must be an array of rows (each an array of cell strings)");
        }
        JsonArray rowsArg = args.getAsJsonArray("rows");
        if (rowsArg.size() == 0 || rowsArg.size() > MAX_ROWS) {
            throw new InvalidTable("rows needs 1-" + MAX_ROWS + " entries, got " + rowsArg.size());
        }
        List<List<String>> rows = new ArrayList<>();
        for (int r = 0; r < rowsArg.size(); r++) {
            JsonElement rowElement = rowsArg.get(r);
            if (rowElement == null || !rowElement.isJsonArray()) {
                throw new InvalidTable("rows[" + r + "] must be an array of cell strings");
            }
            JsonArray cells = rowElement.getAsJsonArray();
            if (cells.size() > columns.size()) {
                throw new InvalidTable("rows[" + r + "] has " + cells.size() + " cells but there are only "
                        + columns.size() + " columns");
            }
            List<String> row = new ArrayList<>();
            for (int c = 0; c < columns.size(); c++) {
                JsonElement cell = c < cells.size() ? cells.get(c) : null;
                row.add(cell == null || cell.isJsonNull() ? "" : clip(cell.isJsonPrimitive()
                        ? cell.getAsString().trim() : cell.toString()));
            }
            rows.add(row);
        }
        return new VariantTable(clip(title), columns, rows, str(args, "note"));
    }

    public String toJson() {
        JsonObject out = new JsonObject();
        out.addProperty("title", title);
        JsonArray cols = new JsonArray();
        for (String column : columns) cols.add(column);
        out.add("columns", cols);
        JsonArray rowArray = new JsonArray();
        for (List<String> row : rows) {
            JsonArray cells = new JsonArray();
            for (String cell : row) cells.add(cell);
            rowArray.add(cells);
        }
        out.add("rows", rowArray);
        if (!note.isEmpty()) out.addProperty("note", note);
        return out.toString();
    }

    /** Parses {@link #toJson()} output; null for blank or malformed text (old sessions, hand-edited files). */
    @SuppressWarnings("deprecation")
    public static VariantTable fromJson(String json) {
        if (json == null || json.trim().isEmpty()) {
            return null;
        }
        try {
            JsonElement root = new JsonParser().parse(json);
            return root.isJsonObject() ? fromToolArgs(root.getAsJsonObject()) : null;
        } catch (RuntimeException ex) {
            return null;
        }
    }

    /** A copy with the player's edits: replaced rows (already column-sized) and no note. */
    public VariantTable withRows(List<List<String>> newRows) {
        return new VariantTable(title, columns, newRows, note);
    }

    /** Markdown table with a leading # column, used in the confirmation message sent to the agent. */
    public String toMarkdown() {
        StringBuilder out = new StringBuilder();
        out.append("| # |");
        for (String column : columns) out.append(' ').append(escape(column)).append(" |");
        out.append("\n|---|");
        for (int i = 0; i < columns.size(); i++) out.append("---|");
        for (int r = 0; r < rows.size(); r++) {
            out.append("\n| ").append(r + 1).append(" |");
            for (String cell : rows.get(r)) out.append(' ').append(escape(cell)).append(" |");
        }
        return out.toString();
    }

    /**
     * The message the agent receives when the player answers. {@code original} is the table as proposed, used to
     * report how many rows the player removed or changed.
     */
    public static String confirmationMessage(VariantTable original, VariantTable confirmed, String playerNote) {
        int changed = 0;
        for (List<String> row : confirmed.rows()) {
            if (!original.rows().contains(row)) changed++;
        }
        StringBuilder out = new StringBuilder();
        out.append("The player confirmed the variant table \"").append(confirmed.title()).append("\"");
        out.append(" (").append(confirmed.rows().size()).append(" of ").append(original.rows().size()).append(" rows kept");
        if (changed > 0) out.append(", ").append(changed).append(" edited");
        out.append("). Build exactly these rows, in order, and nothing else from the proposal:\n\n");
        out.append(confirmed.toMarkdown());
        if (playerNote != null && !playerNote.trim().isEmpty()) {
            out.append("\n\nPlayer note: ").append(playerNote.trim());
        }
        return out.toString();
    }

    public static String cancellationMessage(VariantTable original, String playerNote) {
        StringBuilder out = new StringBuilder();
        out.append("The player cancelled the variant table \"").append(original.title())
                .append("\". Do not build any of its rows; ask what they want instead.");
        if (playerNote != null && !playerNote.trim().isEmpty()) {
            out.append("\n\nPlayer note: ").append(playerNote.trim());
        }
        return out.toString();
    }

    private static String escape(String cell) {
        return cell.replace("|", "\\|").replace("\n", " ");
    }

    private static String clip(String text) {
        String flat = text.replace('\n', ' ').replace('\r', ' ');
        return flat.length() <= MAX_CELL_CHARS ? flat : flat.substring(0, MAX_CELL_CHARS);
    }

    private static String str(JsonObject args, String key) {
        JsonElement element = args.get(key);
        return element != null && element.isJsonPrimitive() ? element.getAsString().trim() : "";
    }
}
