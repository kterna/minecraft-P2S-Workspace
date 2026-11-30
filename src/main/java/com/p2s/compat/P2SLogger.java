package com.p2s.compat;

/** Minimal logger facade abstracting SLF4J (MC >= 1.18) and Log4j2 (MC <= 1.17). */
public interface P2SLogger {
    void info(String message, Object... args);

    void warn(String message, Object... args);

    void error(String message, Object... args);

    void error(String message, Throwable throwable);
}
