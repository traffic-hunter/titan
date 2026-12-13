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
package org.traffichunter.titan.core.channel.stomp;

import java.util.Map;
import org.traffichunter.titan.core.util.management.instrument.Counter;
import org.traffichunter.titan.core.util.management.instrument.Meters;
import org.traffichunter.titan.core.util.management.instrument.UpDownCounter;

/**
 * Counts STOMP server connections, sessions, and subscriptions across every server in the process.
 *
 * @author yun
 */
public final class StompConnectionMetrics {

    private static final StompConnectionMetrics PROCESS_WIDE = new StompConnectionMetrics(Meters.global());

    private final UpDownCounter connections;
    private final Counter acceptedConnections;
    private final Counter closedConnections;
    private final UpDownCounter sessions;
    private final UpDownCounter subscriptions;

    public StompConnectionMetrics(Meters meters) {
        connections = meters.upDownCounter("titan.connection.count", "{connection}",
                "Open STOMP connections, with or without CONNECT", Map.of());
        acceptedConnections = meters.counter("titan.connection.accepted", "{connection}",
                "STOMP connections accepted", Map.of());
        closedConnections = meters.counter("titan.connection.closed", "{connection}",
                "STOMP connections closed", Map.of());
        sessions = meters.upDownCounter("titan.session.count", "{session}",
                "Open STOMP connections that completed CONNECT", Map.of());
        subscriptions = meters.upDownCounter("titan.subscription.count", "{subscription}",
                "Active STOMP subscriptions", Map.of());
    }

    public static StompConnectionMetrics processWide() {
        return PROCESS_WIDE;
    }

    public void connectionAccepted() {
        acceptedConnections.increment();
        connections.increment();
    }

    public void connectionClosed() {
        closedConnections.increment();
        connections.decrement();
    }

    public void sessionOpened() {
        sessions.increment();
    }

    public void sessionClosed() {
        sessions.decrement();
    }

    public void subscriptionsAdded(int count) {
        subscriptions.add(count);
    }

    public void subscriptionsRemoved(int count) {
        subscriptions.subtract(count);
    }
}
