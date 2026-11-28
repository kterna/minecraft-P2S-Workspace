package com.p2s.compat;

import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.TextColor;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;

/** Client wrapped/formatted text helpers for MC >= 1.16 (FormattedCharSequence / FormattedText). */
public final class P2STextLine {
    private final FormattedCharSequence raw;

    public P2STextLine(FormattedCharSequence raw) {
        this.raw = raw == null ? FormattedCharSequence.EMPTY : raw;
    }

    public FormattedCharSequence unwrap() {
        return raw;
    }

    public static P2STextLine ofComponent(Component text) {
        return new P2STextLine(text == null ? FormattedCharSequence.EMPTY : text.getVisualOrderText());
    }

    public static List<P2STextLine> split(Font font, Component text, int width) {
        if (font == null || text == null) {
            return new ArrayList<>();
        }
        return wrapList(font.split(text, Math.max(1, width)));
    }

    public static List<P2STextLine> splitLiteral(Font font, String text, int width) {
        if (font == null) {
            return new ArrayList<>();
        }
        return wrapList(font.split(FormattedText.of(text == null ? "" : text), Math.max(1, width)));
    }

    private static List<P2STextLine> wrapList(List<FormattedCharSequence> lines) {
        List<P2STextLine> out = new ArrayList<>(lines.size());
        for (FormattedCharSequence seq : lines) {
            out.add(new P2STextLine(seq));
        }
        return out;
    }

    public static int width(Font font, P2STextLine line) {
        return font == null || line == null ? 0 : font.width(line.raw);
    }

    public static int width(Font font, Component text) {
        return font == null || text == null ? 0 : font.width(text);
    }

    public static String plainSubstrByWidth(Font font, String text, int width) {
        return font == null || text == null ? "" : font.plainSubstrByWidth(text, Math.max(0, width));
    }

    public static P2STextLine stripColor(P2STextLine line) {
        if (line == null) {
            return new P2STextLine(FormattedCharSequence.EMPTY);
        }
        FormattedCharSequence raw = line.raw;
        return new P2STextLine(sink -> raw.accept((i, style, cp) ->
                sink.accept(i, style.withColor((TextColor) null), cp)));
    }
}
