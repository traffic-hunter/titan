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

/**
 * Path a message is sent to or a subscription listens on.
 *
 * <p>A path is one to {@value #MAX_SEGMENTS} segments, each a {@code /} followed by letters,
 * digits, {@code _}, {@code -} or {@code .}, and at most {@value #MAX_LENGTH} characters. A
 * segment of {@code *} or {@code **} makes it a pattern: {@code *} stands for exactly one
 * segment and {@code **} for zero or more. The limits keep the cost of routing one message
 * small.</p>
 *
 * @author yungwang-o
 */
public record Destination(String path) {

    /** A wildcard segment counts as one. */
    public static final int MAX_SEGMENTS = 8;

    /** The leading slash included. A valid path is ASCII, so this is also its size in bytes. */
    public static final int MAX_LENGTH = 256;

    static final String ANY_ONE = "*";
    static final String ANY_MANY = "**";

    public Destination {
        if (path.length() > MAX_LENGTH) {
            throw new IllegalArgumentException(
                    "Invalid routing key: " + path.length() + " characters; at most " + MAX_LENGTH);
        }
        int segments = countSegments(path);
        if (segments == 0) {
            throw new IllegalArgumentException("Invalid routing key: " + path);
        }
        if (segments > MAX_SEGMENTS) {
            throw new IllegalArgumentException(
                    "Invalid routing key: " + path + " has " + segments + " segments; at most " + MAX_SEGMENTS);
        }
    }

    public static Destination create(final String routingKey) {
        return new Destination(routingKey);
    }

    public boolean startsWith(final String prefix) {
       return path.startsWith(prefix);
    }

    public boolean startsWith(final Destination prefix) {
        return path.startsWith(prefix.path);
    }

    public boolean contains(final String routingKey) {
        return path.contains(routingKey);
    }

    public boolean contains(final Destination prefix) {
        return path.contains(prefix.path);
    }

    public static boolean matchKey(final String key) {
        if (key.length() > MAX_LENGTH) {
            return false;
        }
        int segments = countSegments(key);
        return segments > 0 && segments <= MAX_SEGMENTS;
    }

    /** {@code true} when a segment is a wildcard, so this can stand for many destinations. */
    public boolean isPattern() {
        return path.indexOf('*') >= 0;
    }

    /**
     * Tells whether this pattern matches the destination. Without a wildcard it matches only
     * the same path.
     */
    public boolean matches(final Destination destination) {
        String[] pattern = path.substring(1).split("/");
        String[] target = destination.path.substring(1).split("/");
        int p = 0;
        int t = 0;
        int lastMany = -1;
        int resume = 0;

        while (t < target.length) {
            if (p < pattern.length && pattern[p].equals(ANY_MANY)) {
                lastMany = p++;
                resume = t;
            } else if (p < pattern.length && (pattern[p].equals(ANY_ONE) || pattern[p].equals(target[t]))) {
                p++;
                t++;
            } else if (lastMany >= 0) {
                // Let the last ** take one more segment and try again from there.
                p = lastMany + 1;
                t = ++resume;
            } else {
                return false;
            }
        }
        while (p < pattern.length && pattern[p].equals(ANY_MANY)) {
            p++;
        }
        return p == pattern.length;
    }

    /** Returns the number of segments, or 0 when the path is malformed. */
    private static int countSegments(String path) {
        if (path.isEmpty() || path.charAt(0) != '/') {
            return 0;
        }

        int segments = 0;
        int start = 1;
        while (start <= path.length()) {
            int slash = path.indexOf('/', start);
            int end = slash < 0 ? path.length() : slash;
            if (!isSegment(path, start, end)) {
                return 0;
            }
            segments++;
            start = end + 1;
        }
        return segments;
    }

    private static boolean isSegment(String path, int start, int end) {
        if (start == end) {
            return false;
        }
        if (path.charAt(start) == '*') {
            return end - start == 1 || (end - start == 2 && path.charAt(start + 1) == '*');
        }
        for (int i = start; i < end; i++) {
            char c = path.charAt(i);
            boolean allowed = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')
                    || c == '_' || c == '-' || c == '.';
            if (!allowed) {
                return false;
            }
        }
        return true;
    }

    @Override
    public String toString() {
        return path;
    }
}
