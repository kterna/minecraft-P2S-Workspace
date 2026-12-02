package com.p2s.agent.llm;

import java.util.Locale;

/** Supported protocols for standalone and Agent-triggered image generation (T2I & I2I). */
public enum ImageGenProtocol {
    OPENAI_IMAGES("openai_images", "OpenAI Images"),
    GEMINI_NATIVE("gemini_native", "Gemini Native"),
    OPENAI_CHAT_IMAGE("openai_chat_image", "OpenAI Chat");

    private final String id;
    private final String label;

    ImageGenProtocol(String id, String label) {
        this.id = id;
        this.label = label;
    }

    public String id() {
        return id;
    }

    public String label() {
        return label;
    }

    public static ImageGenProtocol parse(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return OPENAI_IMAGES;
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        for (ImageGenProtocol value : values()) {
            if (value.id.equals(normalized) || value.name().toLowerCase(Locale.ROOT).equals(normalized)) {
                return value;
            }
        }
        if (normalized.contains("gemini") || normalized.contains("google")) {
            return GEMINI_NATIVE;
        }
        if (normalized.contains("chat")) {
            return OPENAI_CHAT_IMAGE;
        }
        return OPENAI_IMAGES;
    }
}
