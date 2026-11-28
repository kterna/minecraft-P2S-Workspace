package com.p2s.compat;

import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** Client wrapped/formatted text helpers for MC <= 1.15.2 (legacy §-formatted String). */
public final class P2STextLine {
    private static final Pattern COLOR_CODE = Pattern.compile("\u00a7[0-9a-fA-F]");
    private final String raw;

    public P2STextLine(String raw) {
        this.raw = raw == null ? "" : raw;
    }

    public String unwrap() {
        return raw;
    }

    public static P2STextLine ofComponent(Component text) {
        return new P2STextLine(text == null ? "" : text.getColoredString());
    }

    public static List<P2STextLine> split(Font font, Component text, int width) {
        return splitRaw(font, text == null ? "" : text.getColoredString(), width);
    }

    public static List<P2STextLine> splitLiteral(Font font, String text, int width) {
        return splitRaw(font, text, width);
    }

    private static List<P2STextLine> splitRaw(Font font, String text, int width) {
        if (font == null) {
            return new ArrayList<>();
        }
        List<String> lines = font.split(text == null ? "" : text, Math.max(1, width));
        List<P2STextLine> out = new ArrayList<>(lines.size());
        for (String line : lines) {
            out.add(new P2STextLine(line));
        }
        return out;
    }

    public static int width(Font font, P2STextLine line) {
        return font == null || line == null ? 0 : font.width(line.raw);
    }

    public static int width(Font font, Component text) {
        return font == null || text == null ? 0 : font.width(text.getColoredString());
    }

    public static String plainSubstrByWidth(Font font, String text, int width) {
        return font == null || text == null ? "" : font.substrByWidth(text, Math.max(0, width));
    }

    public static P2STextLine stripColor(P2STextLine line) {
        if (line == null || line.raw.isEmpty()) {
            return new P2STextLine("");
        }
        return new P2STextLine(COLOR_CODE.matcher(line.raw).replaceAll(""));
    }
}
