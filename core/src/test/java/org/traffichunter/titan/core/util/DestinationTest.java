package org.traffichunter.titan.core.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * @author yun
 */
class DestinationTest {

    @ParameterizedTest
    @ValueSource(strings = {
            "/orders", "/orders/created", "/Orders_2026-12", "/topic/price.stock.AAPL",
            "/a/b/c/d/e/f/g/h"
    })
    void a_path_of_names_is_a_destination(String path) {
        assertThat(Destination.create(path).isPattern()).isFalse();
        assertThat(Destination.matchKey(path)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/*", "/**", "/orders/*", "/orders/**", "/orders/*/created", "/queue/**/ee", "/a/**/b/**/c",
            "/**/b/*/d/e/f/g/h"
    })
    void a_wildcard_segment_anywhere_makes_a_pattern(String path) {
        assertThat(Destination.create(path).isPattern()).isTrue();
        assertThat(Destination.matchKey(path)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "", "/", "orders", "//orders", "/orders/", "/orders//created", "/orders*", "/or*ders", "/orders/***",
            "/orders/*/", "/orders/*a", "/or ders", "/orders.*", "/orders\n", " /orders", "/\uc8fc\ubb38"
    })
    void a_malformed_path_is_rejected(String path) {
        assertThat(Destination.matchKey(path)).isFalse();
        assertThatThrownBy(() -> Destination.create(path))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Invalid routing key");
    }

    @Test
    void a_ninth_segment_is_rejected_even_when_it_is_a_wildcard() {
        assertThat(Destination.matchKey("/a/b/c/d/e/f/g/h/i")).isFalse();
        assertThatThrownBy(() -> Destination.create("/a/**/**/d/e/f/g/h/i"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("9 segments; at most 8");
    }

    @Test
    void a_path_over_256_characters_is_rejected() {
        assertThat(Destination.matchKey("/" + "a".repeat(255))).isTrue();
        assertThat(Destination.matchKey("/" + "a".repeat(256))).isFalse();
        assertThatThrownBy(() -> Destination.create("/" + "a".repeat(256)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("257 characters; at most 256");
    }

    @ParameterizedTest
    @CsvSource({
            "/orders,         /orders,        true",
            "/orders,         /orders/a,      false",
            "/orders/*,       /orders/a,      true",
            "/orders/*,       /orders,        false",
            "/orders/*,       /orders/a/x,    false",
            "/orders/**,      /orders,        true",
            "/orders/**,      /orders/a/x,    true",
            "/orders/**,      /ordersx/a,     false",
            "/*,              /orders,        true",
            "/*,              /orders/a,      false",
            "/**,             /orders/a/x,    true",
            "/queue/**/ee,    /queue/ee,      true",
            "/queue/**/ee,    /queue/a/b/ee,  true",
            "/queue/**/ee,    /queue/a/ee/x,  false",
            "/queue/**/ee,    /queue/ee/a/ee, true",
            "/queue/*/**/ee,  /queue/ee,      false",
            "/a/**/b/**/c,    /a/b/c,         true",
            "/a/**/b/**/c,    /a/x/b/y/z/c,   true",
            "/a/**/b/**/c,    /a/b/b/c/c,     true",
            "/a/**/b/**/c,    /a/x/c,         false"
    })
    void matches_follows_the_wildcards(String pattern, String path, boolean expected) {
        assertThat(Destination.create(pattern).matches(Destination.create(path))).isEqualTo(expected);
    }
}
