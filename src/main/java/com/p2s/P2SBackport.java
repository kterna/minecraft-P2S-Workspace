package com.p2s;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.Stream;

/** Shared Java 8 equivalents for Java 9-16 library APIs used across P2S. */
public final class P2SBackport {
    private static final ScheduledExecutorService TIMEOUT_SCHEDULER = Executors.newSingleThreadScheduledExecutor(new ThreadFactory() {
        @Override
        public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "p2s-backport-timeout");
            t.setDaemon(true);
            return t;
        }
    });

    private P2SBackport() {
    }

    public static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    public static boolean isBlank(String value) {
        if (value == null) {
            return true;
        }
        int len = value.length();
        for (int i = 0; i < len; ) {
            int cp = value.codePointAt(i);
            if (!Character.isWhitespace(cp)) {
                return false;
            }
            i += Character.charCount(cp);
        }
        return true;
    }

    public static String strip(String value) {
        return stripTrailing(stripLeading(value));
    }

    public static String stripLeading(String value) {
        if (value == null) {
            return "";
        }
        int len = value.length();
        int idx = 0;
        while (idx < len) {
            int cp = value.codePointAt(idx);
            if (!Character.isWhitespace(cp)) {
                break;
            }
            idx += Character.charCount(cp);
        }
        return idx == 0 ? value : value.substring(idx);
    }

    public static String stripTrailing(String value) {
        if (value == null) {
            return "";
        }
        int idx = value.length();
        while (idx > 0) {
            int cp = value.codePointBefore(idx);
            if (!Character.isWhitespace(cp)) {
                break;
            }
            idx -= Character.charCount(cp);
        }
        return idx == value.length() ? value : value.substring(0, idx);
    }

    public static String repeat(String value, int count) {
        if (count < 0) {
            throw new IllegalArgumentException("count is negative: " + count);
        }
        if (count == 0 || value.isEmpty()) {
            return "";
        }
        if (count == 1) {
            return value;
        }
        StringBuilder sb = new StringBuilder(value.length() * count);
        for (int i = 0; i < count; i++) {
            sb.append(value);
        }
        return sb.toString();
    }

    public static Stream<String> lines(String value) {
        if (value.isEmpty()) {
            return Stream.empty();
        }
        return new BufferedReader(new StringReader(value)).lines();
    }

    public static String readString(Path path) throws IOException {
        return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
    }

    public static Path writeString(Path path, CharSequence content, OpenOption... options) throws IOException {
        return Files.write(path, content.toString().getBytes(StandardCharsets.UTF_8), options);
    }

    public static byte[] readAllBytes(InputStream input) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = input.read(buf)) >= 0) {
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }

    public static <T> List<T> listOf() {
        return Collections.emptyList();
    }

    @SafeVarargs
    public static <T> List<T> listOf(T... items) {
        if (items.length == 0) {
            return Collections.emptyList();
        }
        List<T> copy = new ArrayList<T>(items.length);
        for (T item : items) {
            copy.add(Objects.requireNonNull(item));
        }
        return Collections.unmodifiableList(copy);
    }

    public static <T> List<T> listCopyOf(Collection<? extends T> items) {
        if (items.isEmpty()) {
            return Collections.emptyList();
        }
        List<T> copy = new ArrayList<T>(items.size());
        for (T item : items) {
            copy.add(Objects.requireNonNull(item));
        }
        return Collections.unmodifiableList(copy);
    }

    public static <T> Set<T> setOf() {
        return Collections.emptySet();
    }

    @SafeVarargs
    public static <T> Set<T> setOf(T... items) {
        if (items.length == 0) {
            return Collections.emptySet();
        }
        Set<T> copy = new LinkedHashSet<T>(items.length * 2);
        for (T item : items) {
            copy.add(Objects.requireNonNull(item));
        }
        return Collections.unmodifiableSet(copy);
    }

    public static <T> Set<T> setCopyOf(Collection<? extends T> items) {
        if (items.isEmpty()) {
            return Collections.emptySet();
        }
        Set<T> copy = new LinkedHashSet<T>(items.size() * 2);
        for (T item : items) {
            copy.add(Objects.requireNonNull(item));
        }
        return Collections.unmodifiableSet(copy);
    }

    public static <K, V> Map.Entry<K, V> mapEntry(K key, V value) {
        return new AbstractMap.SimpleImmutableEntry<K, V>(
                Objects.requireNonNull(key),
                Objects.requireNonNull(value)
        );
    }

    public static <K, V> Map<K, V> mapOf() {
        return Collections.emptyMap();
    }

    public static <K, V> Map<K, V> mapOf(K k1, V v1) {
        return Collections.singletonMap(Objects.requireNonNull(k1), Objects.requireNonNull(v1));
    }

    public static <K, V> Map<K, V> mapOf(K k1, V v1, K k2, V v2) {
        return buildMap(k1, v1, k2, v2);
    }

    public static <K, V> Map<K, V> mapOf(K k1, V v1, K k2, V v2, K k3, V v3) {
        return buildMap(k1, v1, k2, v2, k3, v3);
    }

    public static <K, V> Map<K, V> mapOf(K k1, V v1, K k2, V v2, K k3, V v3, K k4, V v4) {
        return buildMap(k1, v1, k2, v2, k3, v3, k4, v4);
    }

    public static <K, V> Map<K, V> mapOf(K k1, V v1, K k2, V v2, K k3, V v3, K k4, V v4, K k5, V v5) {
        return buildMap(k1, v1, k2, v2, k3, v3, k4, v4, k5, v5);
    }

    public static <K, V> Map<K, V> mapOf(
            K k1, V v1, K k2, V v2, K k3, V v3, K k4, V v4, K k5, V v5, K k6, V v6
    ) {
        return buildMap(k1, v1, k2, v2, k3, v3, k4, v4, k5, v5, k6, v6);
    }

    public static <K, V> Map<K, V> mapOf(
            K k1, V v1, K k2, V v2, K k3, V v3, K k4, V v4, K k5, V v5, K k6, V v6, K k7, V v7
    ) {
        return buildMap(k1, v1, k2, v2, k3, v3, k4, v4, k5, v5, k6, v6, k7, v7);
    }

    public static <K, V> Map<K, V> mapOf(
            K k1, V v1, K k2, V v2, K k3, V v3, K k4, V v4, K k5, V v5, K k6, V v6, K k7, V v7, K k8, V v8
    ) {
        return buildMap(k1, v1, k2, v2, k3, v3, k4, v4, k5, v5, k6, v6, k7, v7, k8, v8);
    }

    public static <K, V> Map<K, V> mapOf(
            K k1, V v1, K k2, V v2, K k3, V v3, K k4, V v4, K k5, V v5, K k6, V v6, K k7, V v7, K k8, V v8, K k9, V v9
    ) {
        return buildMap(k1, v1, k2, v2, k3, v3, k4, v4, k5, v5, k6, v6, k7, v7, k8, v8, k9, v9);
    }

    public static <K, V> Map<K, V> mapOf(
            K k1, V v1, K k2, V v2, K k3, V v3, K k4, V v4, K k5, V v5, K k6, V v6, K k7, V v7, K k8, V v8, K k9, V v9,
            K k10, V v10
    ) {
        return buildMap(k1, v1, k2, v2, k3, v3, k4, v4, k5, v5, k6, v6, k7, v7, k8, v8, k9, v9, k10, v10);
    }

    @SafeVarargs
    public static <K, V> Map<K, V> mapOfEntries(Map.Entry<? extends K, ? extends V>... entries) {
        if (entries.length == 0) {
            return Collections.emptyMap();
        }
        Map<K, V> map = new LinkedHashMap<K, V>(entries.length * 2);
        for (Map.Entry<? extends K, ? extends V> entry : entries) {
            map.put(Objects.requireNonNull(entry.getKey()), Objects.requireNonNull(entry.getValue()));
        }
        return Collections.unmodifiableMap(map);
    }

    public static <K, V> Map<K, V> mapCopyOf(Map<? extends K, ? extends V> source) {
        if (source.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<K, V> map = new LinkedHashMap<K, V>(source.size() * 2);
        for (Map.Entry<? extends K, ? extends V> entry : source.entrySet()) {
            map.put(Objects.requireNonNull(entry.getKey()), Objects.requireNonNull(entry.getValue()));
        }
        return Collections.unmodifiableMap(map);
    }

    @SuppressWarnings("unchecked")
    private static <K, V> Map<K, V> buildMap(Object... kv) {
        Map<K, V> map = new LinkedHashMap<K, V>(kv.length);
        for (int i = 0; i < kv.length; i += 2) {
            map.put((K) Objects.requireNonNull(kv[i]), (V) Objects.requireNonNull(kv[i + 1]));
        }
        return Collections.unmodifiableMap(map);
    }

    public static <T> List<T> toList(Stream<T> stream) {
        List<T> items = new ArrayList<T>();
        stream.forEachOrdered(items::add);
        return Collections.unmodifiableList(items);
    }

    public static <T> T orElseThrow(Optional<T> optional) {
        return optional.orElseThrow(NoSuchElementException::new);
    }

    public static <T> CompletableFuture<T> orTimeout(CompletableFuture<T> future, long timeout, TimeUnit unit) {
        if (future.isDone()) {
            return future;
        }
        ScheduledFuture<?> task = TIMEOUT_SCHEDULER.schedule(
                () -> future.completeExceptionally(new TimeoutException()),
                timeout,
                unit
        );
        future.whenComplete((ignored, ex) -> task.cancel(false));
        return future;
    }
}
