package com.p2s;

/**
 * Live view of a tool call whose JSON arguments are still streaming in: pulls the main text field
 * ({@code source} of script, {@code content} of write, {@code command} of sh, ...) out of the incomplete JSON
 * so the chat can show "writing script · N lines" and the code as it is written.
 */
public final class ToolCallPreview {
    private static final String[] TEXT_KEYS = {"source", "content", "command", "new_string", "toml", "prompt", "task"};
    public static final int MAX_ARGS_CHARS = 200_000;

    private ToolCallPreview() {
    }

    /** The decoded value of the first main text field present in {@code partialJson}, or null. */
    public static String mainText(String partialJson) {
        if (partialJson == null || partialJson.isEmpty()) {
            return null;
        }
        for (String key : TEXT_KEYS) {
            String value = stringField(partialJson, key);
            if (value != null) {
                return value;
            }
        }
        return null;
    }

    /**
     * Decodes the (possibly unterminated) string value of top-level-looking {@code "key": "..."} in partial JSON.
     * Returns null when the key has not appeared yet. A trailing half escape sequence is dropped.
     */
    public static String stringField(String json, String key) {
        String needle = "\"" + key + "\"";
        int from = 0;
        while (true) {
            int at = json.indexOf(needle, from);
            if (at < 0) {
                return null;
            }
            int i = at + needle.length();
            while (i < json.length() && Character.isWhitespace(json.charAt(i))) {
                i++;
            }
            if (i >= json.length()) {
                return null;
            }
            if (json.charAt(i) != ':') {
                from = at + 1;
                continue;
            }
            i++;
            while (i < json.length() && Character.isWhitespace(json.charAt(i))) {
                i++;
            }
            if (i >= json.length()) {
                return "";
            }
            if (json.charAt(i) != '"') {
                from = at + 1;
                continue;
            }
            return decode(json, i + 1);
        }
    }

    private static String decode(String json, int start) {
        StringBuilder out = new StringBuilder();
        int i = start;
        while (i < json.length()) {
            char c = json.charAt(i);
            if (c == '"') {
                break;
            }
            if (c != '\\') {
                out.append(c);
                i++;
                continue;
            }
            if (i + 1 >= json.length()) {
                break;
            }
            char e = json.charAt(i + 1);
            switch (e) {
                case 'n': out.append('\n'); break;
                case 't': out.append('\t'); break;
                case 'r': break;
                case 'b': out.append('\b'); break;
                case 'f': out.append('\f'); break;
                case 'u':
                    if (i + 6 > json.length()) {
                        return out.toString();
                    }
                    try {
                        out.append((char) Integer.parseInt(json.substring(i + 2, i + 6), 16));
                    } catch (NumberFormatException ex) {
                        return out.toString();
                    }
                    i += 6;
                    continue;
                default: out.append(e); break;
            }
            i += 2;
        }
        return out.toString();
    }

    /** Number of lines in {@code text} (an empty text has 0). */
    public static int lineCount(String text) {
        if (text == null || text.isEmpty()) {
            return 0;
        }
        int n = 1;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == '\n') {
                n++;
            }
        }
        return n;
    }
}
