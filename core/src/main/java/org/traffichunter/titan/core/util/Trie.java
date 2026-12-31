/*
 * Copyright 2025 traffic-hunter
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.traffichunter.titan.core.util;

import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.function.Function;

/**
 * @author yungwang-o
 */
public interface Trie<T> {

    T insert(String word, T value);

    @Nullable T get(String word);

    List<T> searchAll();

    /**
     * Returns the values at the paths the pattern matches, each once.
     *
     * <p>A {@code *} segment stands for exactly one segment and {@code **} for zero or more.
     * Either may stand anywhere, but only as a whole segment.</p>
     */
    List<T> findMatchingPaths(String pattern);

    /**
     * Returns the values stored at the patterns that match the path, each once.
     *
     * <p>This is the other direction of {@link #findMatchingPaths(String)}: here the trie holds the
     * patterns, and a {@code path} with a wildcard is refused.</p>
     */
    List<T> findMatchingPatterns(String path);

    boolean startsWith(String prefix);

    T computeIfAbsent(String word, Function<? super String, ? extends T> mappingFunction);

    @Nullable T putIfAbsent(String word, T value);

    /** Removes and returns the value for {@code word}, or {@code null} when no value exists. */
    @Nullable T remove(String word);

    /**
     * Removes the value for {@code word} only while it is the expected instance.
     *
     * <p>A caller that looked the value up earlier uses this to avoid removing a replacement
     * inserted in the meantime.</p>
     *
     * @return {@code true} when the expected value was present and removed
     */
    boolean remove(String word, T expected);

    boolean isEmpty();
}
