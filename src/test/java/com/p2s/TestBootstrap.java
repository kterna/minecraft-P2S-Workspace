package com.p2s;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

/**
 * Bootstraps Minecraft registries once for unit tests across MC 1.14.4 - 26.3 without
 * introducing version-specific imports into shared test sources.
 * MC 1.13.2 dev mappings split Block/AirBlock across packages outside KnotClassLoader,
 * so plain-JUnit registry bootstrap returns {@code false} there.
 */
public final class TestBootstrap {
    private static volatile Boolean supported;

    private TestBootstrap() {
    }

    public static synchronized boolean tryEnsureBootstrapped() {
        if (supported != null) {
            return supported;
        }
        try {
            try {
                Class<?> sc = Class.forName("net.minecraft.SharedConstants");
                Method detect = sc.getMethod("tryDetectVersion");
                detect.invoke(null);
            } catch (NoSuchMethodException | ClassNotFoundException ignored) {
                // MC 1.13.2 lacks SharedConstants.tryDetectVersion().
            }
            try {
                Class<?> boot = Class.forName("net.minecraft.server.Bootstrap");
                Method m = boot.getMethod("bootStrap");
                m.invoke(null);
            } catch (ClassNotFoundException | NoSuchMethodException ex) {
                Class<?> legacyBoot = Class.forName("net.minecraft.Bootstrap");
                Method init = legacyBoot.getMethod("initialize");
                init.invoke(null);
            }
            supported = true;
            return true;
        } catch (InvocationTargetException ex) {
            if (ex.getCause() instanceof IllegalAccessError) {
                supported = false;
                return false;
            }
            throw new IllegalStateException("Failed bootstrapping Minecraft registries for tests", ex.getCause());
        } catch (Exception ex) {
            throw new IllegalStateException("Failed bootstrapping Minecraft registries for tests", ex);
        }
    }
}
