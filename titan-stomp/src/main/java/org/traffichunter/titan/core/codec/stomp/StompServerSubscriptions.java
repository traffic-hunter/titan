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
package org.traffichunter.titan.core.codec.stomp;

import org.jspecify.annotations.Nullable;
import org.traffichunter.titan.core.channel.stomp.StompClientChannel;
import org.traffichunter.titan.core.channel.stomp.StompConnectionMetrics;
import org.traffichunter.titan.core.util.Destination;
import org.traffichunter.titan.core.util.Trie;
import org.traffichunter.titan.core.util.TrieImpl;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * Server-side subscription registry keyed by destination group and destination.
 *
 * <p>A subscription to a pattern gets the messages of every destination in its group that the
 * pattern matches.</p>
 *
 * <p>Looking up the subscribers of one destination does not scan other destinations. Lookups by
 * session scan the destinations instead, which stays cheap while there are few destinations.</p>
 *
 * @author yun
 */
public final class StompServerSubscriptions {

    // (group, destination) -> subscriptions on it, keyed by session id and subscription id.
    // Subscription ids are unique only within a session.
    private final ConcurrentMap<Route, ConcurrentMap<Key, StompServerSubscription>> subscriptions =
            new ConcurrentHashMap<>();

    // The routes above by group and path, those whose destination is a pattern apart from the
    // others. Changed only while the map entry of the route is, so they agree with the map.
    private final Trie<Route> patterns = new TrieImpl<>();
    private final Trie<Route> paths = new TrieImpl<>();

    // session id -> number of subscriptions it holds, so the per-client limit needs no scan.
    private final ConcurrentMap<String, Integer> sessionCounts = new ConcurrentHashMap<>();
    private final StompConnectionMetrics metrics;

    public StompServerSubscriptions() {
        this(StompConnectionMetrics.processWide());
    }

    public StompServerSubscriptions(StompConnectionMetrics metrics) {
        this.metrics = metrics;
    }

    public boolean register(StompServerSubscription subscription) {
        // One session's frames run on its own event loop, so this check and the insert below
        // do not race with another SUBSCRIBE of the same session.
        if (find(subscription.getConnection(), subscription.id()) != null) {
            return false;
        }

        subscriptions.compute(Route.of(subscription), (route, routeSubscriptions) -> {
            ConcurrentMap<Key, StompServerSubscription> target =
                    routeSubscriptions == null ? new ConcurrentHashMap<>() : routeSubscriptions;
            if (routeSubscriptions == null) {
                trieOf(route).insert(route.path(), route);
            }
            target.put(Key.of(subscription), subscription);
            return target;
        });
        sessionCounts.merge(subscription.getConnection().session(), 1, Integer::sum);
        metrics.subscriptionsAdded(1);
        return true;
    }

    public @Nullable StompServerSubscription unregister(StompClientChannel connection, String subscriptionId) {
        StompServerSubscription subscription = find(connection, subscriptionId);
        if (subscription == null) {
            return null;
        }

        subscriptions.computeIfPresent(Route.of(subscription), (route, routeSubscriptions) -> {
            routeSubscriptions.remove(Key.of(subscription), subscription);
            return dropIfEmpty(route, routeSubscriptions);
        });
        // Counted inside the map update so an unregisterAll of the same session cannot count it again.
        sessionCounts.computeIfPresent(connection.session(), (sessionId, count) -> {
            metrics.subscriptionsRemoved(1);
            return count <= 1 ? null : count - 1;
        });
        return subscription;
    }

    /** Removes every subscription of the connection's session and returns whether there was any. */
    public boolean unregisterAll(StompClientChannel connection) {
        String sessionId = connection.session();
        Integer count = sessionCounts.remove(sessionId);
        if (count != null) {
            metrics.subscriptionsRemoved(count);
        }
        boolean removed = false;
        for (Map.Entry<Route, ConcurrentMap<Key, StompServerSubscription>> entry : subscriptions.entrySet()) {
            if (entry.getValue().keySet().removeIf(key -> key.sessionId().equals(sessionId))) {
                removed = true;
                subscriptions.computeIfPresent(entry.getKey(), this::dropIfEmpty);
            }
        }
        return removed;
    }

    public @Nullable StompServerSubscription find(StompClientChannel connection, String subscriptionId) {
        Key key = new Key(connection.session(), subscriptionId);
        for (ConcurrentMap<Key, StompServerSubscription> routeSubscriptions : subscriptions.values()) {
            StompServerSubscription subscription = routeSubscriptions.get(key);
            if (subscription != null) {
                return subscription;
            }
        }
        return null;
    }

    public List<StompServerSubscription> findByDestination() {
        return values();
    }

    /**
     * Subscriptions on the destination, or on a pattern that matches it, inside the given group
     * only.
     */
    public List<StompServerSubscription> findByDestination(String group, Destination destination) {
        ConcurrentMap<Key, StompServerSubscription> routeSubscriptions =
                subscriptions.get(new Route(group, destination));
        List<StompServerSubscription> exact =
                routeSubscriptions == null ? List.of() : List.copyOf(routeSubscriptions.values());
        if (patterns.isEmpty() || destination.isPattern()) {
            return exact;
        }

        List<StompServerSubscription> found = new ArrayList<>(exact);
        for (Route pattern : patterns.findMatchingPatterns(Route.path(group, destination))) {
            ConcurrentMap<Key, StompServerSubscription> patternSubscriptions = subscriptions.get(pattern);
            if (patternSubscriptions != null) {
                found.addAll(patternSubscriptions.values());
            }
        }
        return found;
    }

    /**
     * Destinations inside the given group that the pattern matches and that have a subscription.
     * A subscription to a pattern does not count, since it names no single destination.
     */
    public List<Destination> findDestinations(String group, Destination pattern) {
        return paths.findMatchingPaths(Route.path(group, pattern)).stream()
                .map(Route::destination)
                .toList();
    }

    public List<StompServerSubscription> values() {
        return subscriptions.values().stream()
                .flatMap(routeSubscriptions -> routeSubscriptions.values().stream())
                .toList();
    }

    public int count(StompClientChannel connection) {
        return sessionCounts.getOrDefault(connection.session(), 0);
    }

    public int size() {
        return subscriptions.values().stream()
                .mapToInt(Map::size)
                .sum();
    }

    /** Runs while the map entry of the route is locked. Returning null removes the entry. */
    private @Nullable ConcurrentMap<Key, StompServerSubscription> dropIfEmpty(
            Route route,
            ConcurrentMap<Key, StompServerSubscription> routeSubscriptions
    ) {
        if (!routeSubscriptions.isEmpty()) {
            return routeSubscriptions;
        }
        trieOf(route).remove(route.path());
        return null;
    }

    private Trie<Route> trieOf(Route route) {
        return route.destination().isPattern() ? patterns : paths;
    }

    private record Route(String group, Destination destination) {

        static Route of(StompServerSubscription subscription) {
            return new Route(subscription.getGroup(), subscription.destination());
        }

        /** The destination below its group. A group name has no slash and no wildcard. */
        static String path(String group, Destination destination) {
            return "/" + group + destination.path();
        }

        String path() {
            return path(group, destination);
        }
    }

    private record Key(String sessionId, String subId) {

        static Key of(StompServerSubscription subscription) {
            return new Key(subscription.getConnection().session(), subscription.id());
        }
    }
}
