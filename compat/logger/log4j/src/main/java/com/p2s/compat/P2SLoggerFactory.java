package com.p2s.compat;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/** Log4j2 logger factory for MC <= 1.16.5. */
public final class P2SLoggerFactory {
    private P2SLoggerFactory() {
    }

    public static P2SLogger getLogger(String name) {
        Logger delegate = LogManager.getLogger(name);
        return new P2SLogger() {
            @Override
            public void info(String message, Object... args) {
                delegate.info(message, args);
            }

            @Override
            public void warn(String message, Object... args) {
                delegate.warn(message, args);
            }

            @Override
            public void error(String message, Object... args) {
                delegate.error(message, args);
            }

            @Override
            public void error(String message, Throwable throwable) {
                delegate.error(message, throwable);
            }
        };
    }
}
