package com.p2s.agent.llm;

import com.p2s.P2SBackport;
import com.p2s.agent.core.AgentMessage;

import java.util.function.Function;

/**
 * Pluggable resolver that hydrates {@link AgentMessage.ImageRef} base64 payloads on demand
 * right at the LLM transport boundary so session JSON never stores raw image bytes.
 */
public final class ImagePayloadResolver {
    private static volatile Function<String, String> loader = id -> "";

    private ImagePayloadResolver() {
    }

    public static void setLoader(Function<String, String> nextLoader) {
        loader = nextLoader == null ? id -> "" : nextLoader;
    }

    public static String resolveBase64(AgentMessage.ImageRef ref) {
        if (ref == null) {
            return "";
        }
        if (ref.hasBase64()) {
            return ref.base64();
        }
        if (P2SBackport.isBlank(ref.id())) {
            return "";
        }
        try {
            String resolved = loader.apply(ref.id());
            return resolved == null ? "" : resolved;
        } catch (RuntimeException ex) {
            return "";
        }
    }
}
