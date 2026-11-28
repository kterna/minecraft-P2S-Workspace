package com.p2s;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;

import java.io.Reader;

/** Gson 2.8.0+ compatible JSON parsing helpers. */
public final class P2SJson {
    private P2SJson() {
    }

    @SuppressWarnings("deprecation")
    public static JsonElement parse(String json) {
        return new JsonParser().parse(json);
    }

    @SuppressWarnings("deprecation")
    public static JsonElement parse(Reader reader) {
        return new JsonParser().parse(reader);
    }
}
