package com.p2s.agent.llm;

import java.util.Locale;

/**
 * Behaviour switches for Chat Completions servers (pi: OpenAICompletionsCompat). Detected from
 * the URL / protocol through a preset, then overridden field by field from {@code compat}.
 *
 * @param maxTokensField          {@code max_tokens} or {@code max_completion_tokens}
 * @param thinkingFormat          how a thinking level is written: openai | deepseek | openrouter | qwen | mistral | none
 * @param usageInStreaming        send {@code stream_options.include_usage}
 * @param requiresReasoningContent every replayed assistant turn carries {@code reasoning_content} (DeepSeek)
 * @param echoReasoning           auto (same model only) | always | never
 * @param mistral                 Mistral wire quirks: 9-character tool ids, thinking as content chunks, tool result name
 */
public final class ChatCompat {
    private final String preset;
    private final String maxTokensField;
    private final String thinkingFormat;
    private final boolean usageInStreaming;
    private final boolean requiresReasoningContent;
    private final boolean supportsTemperature;
    private final String echoReasoning;
    private final boolean mistral;

    public ChatCompat(String preset, String maxTokensField, String thinkingFormat, boolean usageInStreaming, boolean requiresReasoningContent, boolean supportsTemperature, String echoReasoning, boolean mistral) {
        this.preset = preset;
        this.maxTokensField = maxTokensField;
        this.thinkingFormat = thinkingFormat;
        this.usageInStreaming = usageInStreaming;
        this.requiresReasoningContent = requiresReasoningContent;
        this.supportsTemperature = supportsTemperature;
        this.echoReasoning = echoReasoning;
        this.mistral = mistral;
    }

    public static ChatCompat resolve(LlmRequestConfig cfg) {
        String preset = cfg.compatString("preset");
        if (preset == null || "auto".equalsIgnoreCase(preset)) {
            preset = detectPreset(cfg);
        }
        preset = preset.toLowerCase(Locale.ROOT);
        ChatCompat base;
        switch (preset) {
            case "openai":
                base = new ChatCompat("openai", "max_completion_tokens", "openai", true, false, true, "auto", false);
                break;
            case "deepseek":
                base = new ChatCompat("deepseek", "max_tokens", "deepseek", true, true, true, "auto", false);
                break;
            case "openrouter":
                base = new ChatCompat("openrouter", "max_tokens", "openrouter", true, false, true, "auto", false);
                break;
            case "anthropic-via-gateway":
                base = new ChatCompat("anthropic-via-gateway", "max_tokens", "none", false, false, false, "auto", false);
                break;
            case "mistral":
                base = new ChatCompat("mistral", "max_tokens", "mistral", false, false, true, "auto", true);
                break;
            default:
                base = new ChatCompat("generic", "max_tokens", "openai", false, false, true, "auto", false);
                break;
        }
        return new ChatCompat(
                base.preset,
                or(cfg.compatString("maxTokensField"), base.maxTokensField),
                or(cfg.compatString("thinkingFormat"), base.thinkingFormat).toLowerCase(Locale.ROOT),
                or(cfg.compatBool("supportsUsageInStreaming"), base.usageInStreaming),
                or(cfg.compatBool("requiresReasoningContent"), base.requiresReasoningContent),
                or(cfg.compatBool("supportsTemperature"), base.supportsTemperature),
                or(cfg.compatString("echoReasoning"), base.echoReasoning).toLowerCase(Locale.ROOT),
                base.mistral);
    }

    static String detectPreset(LlmRequestConfig cfg) {
        if (cfg.api() == LlmApi.MISTRAL) {
            return "mistral";
        }
        String url = cfg.apiUrl().toLowerCase(Locale.ROOT);
        if (url.contains("api.openai.com")) {
            return "openai";
        }
        if (url.contains("deepseek.com")) {
            return "deepseek";
        }
        if (url.contains("openrouter.ai")) {
            return "openrouter";
        }
        if (url.contains("api.mistral.ai")) {
            return "mistral";
        }
        return "generic";
    }

    private static String or(String value, String fallback) {
        return value == null ? fallback : value;
    }

    private static boolean or(Boolean value, boolean fallback) {
        return value == null ? fallback : value;
    }

    public String preset() {
        return preset;
    }

    public String maxTokensField() {
        return maxTokensField;
    }

    public String thinkingFormat() {
        return thinkingFormat;
    }

    public boolean usageInStreaming() {
        return usageInStreaming;
    }

    public boolean requiresReasoningContent() {
        return requiresReasoningContent;
    }

    public boolean supportsTemperature() {
        return supportsTemperature;
    }

    public String echoReasoning() {
        return echoReasoning;
    }

    public boolean mistral() {
        return mistral;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof ChatCompat)) return false;
        ChatCompat other = (ChatCompat) o;
        return java.util.Objects.equals(this.preset, other.preset) && java.util.Objects.equals(this.maxTokensField, other.maxTokensField) && java.util.Objects.equals(this.thinkingFormat, other.thinkingFormat) && this.usageInStreaming == other.usageInStreaming && this.requiresReasoningContent == other.requiresReasoningContent && this.supportsTemperature == other.supportsTemperature && java.util.Objects.equals(this.echoReasoning, other.echoReasoning) && this.mistral == other.mistral;
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(preset, maxTokensField, thinkingFormat, usageInStreaming, requiresReasoningContent, supportsTemperature, echoReasoning, mistral);
    }

    @Override
    public String toString() {
        return "ChatCompat[preset=" + this.preset + ", maxTokensField=" + this.maxTokensField + ", thinkingFormat=" + this.thinkingFormat + ", usageInStreaming=" + this.usageInStreaming + ", requiresReasoningContent=" + this.requiresReasoningContent + ", supportsTemperature=" + this.supportsTemperature + ", echoReasoning=" + this.echoReasoning + ", mistral=" + this.mistral + "]";
    }
}
