package org.traffichunter.titan.core.test.implementation;

import static org.assertj.core.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.traffichunter.titan.core.util.Trie;
import org.traffichunter.titan.core.util.TrieImpl;

/**
 * @author yungwang-o
 */
class TrieImplTest {

    @ParameterizedTest
    @ValueSource(strings = {"/a", "/a/b", "/a/b/c", "/a/b/d"})
    void startWith_success_test(String path) {
        String dq1 = "/a/b/c";
        String dq2 = "/a/b/d";

        Trie<String> trie = new TrieImpl<>();

        trie.insert(dq1, dq1);
        trie.insert(dq2, dq2);

        boolean isCheck = trie.startsWith(path);

        assertThat(isCheck).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"/c", "/c/b", "/aaa/bbb/c", "/ac/bd/d"})
    void startWith_failed_test(String path) {
        String dq1 = "/a/b/c";
        String dq2 = "/a/b/d";

        Trie<String> trie = new TrieImpl<>();

        trie.insert(dq1, dq1);
        trie.insert(dq2, dq2);

        boolean isCheck = trie.startsWith(path);

        assertThat(isCheck).isFalse();
    }

    @Test
    void get_success_test() {
        String dq1 = "/a/b/c";

        Trie<String> trie = new TrieImpl<>();

        trie.insert(dq1, dq1);

        String resultDq = trie.get("/a/b/c");
        if (resultDq == null) {
            throw new IllegalArgumentException("No such trie path: " + dq1);
        }

        assertThat(resultDq).isEqualTo(dq1);
    }

    @Test
    void get_failed_test() {
        String dq1 = "/a/b/c";

        Trie<String> trie = new TrieImpl<>();

        trie.insert(dq1, dq1);

        String resultDq = trie.get("/a/b");

        assertThat(resultDq).isNull();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "/orders/a        | /orders/a",
            "/orders/c        |",
            "/orders/*        | /orders/a /orders/b",
            "/orders/**       | /orders /orders/a /orders/b /orders/a/x /orders/a/x/ee",
            "/*               | /orders /prices",
            "/queue/*/ee      | /queue/a/ee",
            "/queue/**/ee     | /queue/ee /queue/a/ee /queue/a/b/ee",
            "/queue/*/**/ee   | /queue/a/ee /queue/a/b/ee",
            "/**/ee           | /orders/a/x/ee /queue/ee /queue/a/ee /queue/a/b/ee",
            "/**/**/ee        | /orders/a/x/ee /queue/ee /queue/a/ee /queue/a/b/ee",
            "/orders/**/x/**  | /orders/a/x /orders/a/x/ee",
            "/*/*/*           | /orders/a/x /queue/a/ee /queue/a/b",
            "/nothing/**      |"
    })
    void findMatchingPaths_returns_each_path_the_pattern_matches_once(String pattern, @Nullable String expected) {
        Trie<String> trie = new TrieImpl<>();
        for (String path : List.of(
                "/orders", "/orders/a", "/orders/b", "/orders/a/x", "/orders/a/x/ee",
                "/queue/ee", "/queue/a/ee", "/queue/a/b/ee", "/queue/a/b", "/prices")) {
            trie.insert(path, path);
        }

        List<String> paths = expected == null ? List.of() : List.of(expected.split(" "));

        assertThat(trie.findMatchingPaths(pattern)).containsExactlyInAnyOrderElementsOf(paths);
    }

    @Test
    void searchAll_without_a_pattern_returns_every_value() {
        Trie<String> trie = new TrieImpl<>();
        trie.insert("/a", "a");
        trie.insert("/a/b/c", "c");

        assertThat(trie.searchAll()).containsExactlyInAnyOrder("a", "c");
    }

    @ParameterizedTest
    @ValueSource(strings = {"/a/bc*", "/missing/bc*", "/a/***", "abc*", "a/*"})
    void findMatchingPaths_refuses_a_malformed_pattern(String pattern) {
        Trie<String> trie = new TrieImpl<>();
        trie.insert("/a/b", "b");

        assertThatThrownBy(() -> trie.findMatchingPaths(pattern))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining(pattern);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "/orders       | /orders/** /* /**",
            "/orders/a     | /orders/a /orders/* /orders/** /**",
            "/orders/a/b   | /orders/** /**",
            "/queue/ee     | /** /**/ee /queue/**/ee",
            "/queue/a/ee   | /** /**/ee /queue/*/ee /queue/**/ee",
            "/queue/a/b/ee | /** /**/ee /queue/**/ee",
            "/a/b/c        | /** /a/**/b/**/c",
            "/a/x/b/y/z/c  | /** /a/**/b/**/c",
            "/a/b/b/c/c    | /** /a/**/b/**/c",
            "/x/y          | /** /x/**/**/y",
            "/prices       | /* /**"
    })
    void findMatchingPatterns_returns_each_pattern_that_matches_the_path_once(String path, String expected) {
        Trie<String> trie = new TrieImpl<>();
        for (String pattern : List.of(
                "/orders/a", "/orders/*", "/orders/**", "/*", "/**", "/**/ee",
                "/queue/*/ee", "/queue/**/ee", "/a/**/b/**/c", "/x/**/**/y")) {
            trie.insert(pattern, pattern);
        }

        assertThat(trie.findMatchingPatterns(path)).containsExactlyInAnyOrder(expected.split(" "));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/orders/*", "/orders/**", "/*/kr", "/orders/k*"})
    void findMatchingPatterns_refuses_a_path_with_a_wildcard(String path) {
        Trie<String> trie = new TrieImpl<>();
        trie.insert("/orders/*", "orders");

        assertThatThrownBy(() -> trie.findMatchingPatterns(path))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining(path);
    }

    @Test
    void remove_test() {
        String dq1 = "/a/b/a";
        String dq2 = "/a/b/b";
        String dq3 = "/a/b/c";
        String dq4 = "/a/b/d";
        String dq5 = "/a/b/e";

        Trie<String> trie = new TrieImpl<>();

        trie.insert(dq1, dq1);
        trie.insert(dq2, dq2);
        trie.insert(dq3, dq3);
        trie.insert(dq4, dq4);
        trie.insert(dq5, dq5);

        trie.remove("/a/b/a");
        trie.remove("/a/b/b");

        List<String> dqs = trie.findMatchingPaths("/**");
        assertThat(dqs).hasSize(3);
        assertThat(dqs).containsExactlyInAnyOrder("/a/b/c", "/a/b/d", "/a/b/e");
    }

    @Test
    void remove_success_when_sibling_nodes_still_exist_test() {
        String dq1 = "/a/b/a";
        String dq2 = "/a/b/b";

        Trie<String> trie = new TrieImpl<>();

        trie.insert(dq1, dq1);
        trie.insert(dq2, dq2);

        trie.remove("/a/b/a");

        assertThat(trie.get("/a/b/a")).isNull();
        assertThat(trie.get("/a/b/b")).isSameAs(dq2);
    }

    @Test
    void remove_returns_null_when_path_does_not_exist_test() {
        String dq1 = "/a/b/a";

        Trie<String> trie = new TrieImpl<>();

        trie.insert(dq1, dq1);

        assertThat(trie.remove("/a/b/c")).isNull();
    }

    @Test
    void remove_returns_the_removed_value() {
        Trie<String> trie = new TrieImpl<>();
        trie.insert("/a/b/c", "value");

        String removed = trie.remove("/a/b/c");

        assertThat(removed).isEqualTo("value");
        assertThat(trie.get("/a/b/c")).isNull();
    }

    @Test
    void remove_returns_null_when_path_does_not_exist() {
        Trie<String> trie = new TrieImpl<>();

        assertThat(trie.remove("/a/b/c")).isNull();
    }

    @Test
    void computeIfAbsent_test() {
        String path = "/a/b/c";

        Trie<String> trie = new TrieImpl<>();
        String dq = trie.computeIfAbsent(path, key -> key);

        assertThat(trie.get(path)).isSameAs(dq);
        assertThat(dq).isEqualTo(path);
    }

    @Test
    void computeIfAbsent_returns_existing_value_without_invoking_mapping_function() {
        Trie<String> trie = new TrieImpl<>();
        AtomicInteger calls = new AtomicInteger();

        trie.insert("/a/b/c", "first");
        String value = trie.computeIfAbsent("/a/b/c", key -> {
            calls.incrementAndGet();
            return "second";
        });

        assertThat(value).isEqualTo("first");
        assertThat(trie.get("/a/b/c")).isEqualTo("first");
        assertThat(calls).hasValue(0);
    }

    @Test
    void computeIfAbsent_rejects_a_null_mapping_result() {
        Trie<String> trie = new TrieImpl<>();

        assertThatThrownBy(() -> trie.computeIfAbsent("/a/b/c", key -> null))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("mappingFunction returned null");
        assertThat(trie.get("/a/b/c")).isNull();
    }

    @Test
    void computeIfAbsent_creates_value_once_when_called_concurrently() throws Exception {
        Trie<String> trie = new TrieImpl<>();
        AtomicInteger calls = new AtomicInteger();
        CountDownLatch start = new CountDownLatch(1);
        int taskCount = 16;
        ExecutorService executor = Executors.newFixedThreadPool(taskCount);
        List<Future<String>> futures = new ArrayList<>();

        try {
            for (int i = 0; i < taskCount; i++) {
                futures.add(executor.submit(() -> {
                    start.await();
                    return trie.computeIfAbsent("/a/b/c", key -> "value-" + calls.incrementAndGet());
                }));
            }

            start.countDown();

            for (Future<String> future : futures) {
                assertThat(future.get(3, TimeUnit.SECONDS)).isEqualTo("value-1");
            }
            assertThat(calls).hasValue(1);
            assertThat(trie.get("/a/b/c")).isEqualTo("value-1");
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void reads_stay_consistent_while_another_thread_inserts_and_removes() throws Exception {
        Trie<String> trie = new TrieImpl<>();
        trie.insert("/a/stable", "stable");
        ExecutorService executor = Executors.newSingleThreadExecutor();
        Future<?> writer = executor.submit(() -> {
            for (int i = 0; i < 20_000; i++) {
                trie.insert("/a/b/" + (i % 8), "v");
                trie.remove("/a/b/" + (i % 8));
            }
        });

        try {
            while (!writer.isDone()) {
                // Readers hold no lock, so a value under churn is either present or absent.
                String churned = trie.get("/a/b/3");
                assertThat(churned == null || "v".equals(churned)).isTrue();
                assertThat(trie.get("/a/stable")).isEqualTo("stable");
                assertThat(trie.findMatchingPaths("/a/*"))
                        .doesNotContainNull()
                        .contains("stable");
            }
            writer.get(5, TimeUnit.SECONDS);
            assertThat(trie.findMatchingPaths("/a/*")).containsExactly("stable");
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void putIfAbsent_inserts_value_and_returns_null_when_missing() {
        Trie<String> trie = new TrieImpl<>();

        String previous = trie.putIfAbsent("/a/b/c", "first");

        assertThat(previous).isNull();
        assertThat(trie.get("/a/b/c")).isEqualTo("first");
    }

    @Test
    void putIfAbsent_keeps_existing_value_and_returns_previous_value() {
        Trie<String> trie = new TrieImpl<>();

        trie.insert("/a/b/c", "first");
        String previous = trie.putIfAbsent("/a/b/c", "second");

        assertThat(previous).isEqualTo("first");
        assertThat(trie.get("/a/b/c")).isEqualTo("first");
    }

    @Test
    void remove_with_expected_value_removes_only_that_instance() {
        Trie<String> trie = new TrieImpl<>();
        String first = new String("value");
        trie.insert("/a/b/c", first);

        assertThat(trie.remove("/a/b/c", first)).isTrue();
        assertThat(trie.get("/a/b/c")).isNull();
    }

    @Test
    void remove_with_expected_value_keeps_a_replacement() {
        Trie<String> trie = new TrieImpl<>();
        String stale = new String("value");
        String replacement = new String("value");
        trie.insert("/a/b/c", replacement);

        // Equal but not the same instance, so the stale reference must not take the replacement.
        assertThat(trie.remove("/a/b/c", stale)).isFalse();
        assertThat(trie.get("/a/b/c")).isSameAs(replacement);
    }

    @Test
    void remove_with_expected_value_returns_false_when_path_does_not_exist() {
        Trie<String> trie = new TrieImpl<>();

        assertThat(trie.remove("/a/b/c", "value")).isFalse();
    }
}
