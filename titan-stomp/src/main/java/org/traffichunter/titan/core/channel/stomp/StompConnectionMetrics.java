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

import java.util.concurrent.atomic.LongAdder;
import org.traffichunter.titan.core.util.management.ConnectionMetricsMbean;
import org.traffichunter.titan.core.util.management.ConnectionMetricsMbeans;

/**
 * Counts STOMP server connections, sessions, and subscriptions across every server in the process.
 *
 * @author yun
 */
public final class StompConnectionMetrics implements ConnectionMetricsMbean {

    private static final StompConnectionMetrics PROCESS_WIDE = createProcessWide();

    private final LongAdder acceptedConnections = new LongAdder();
    private final LongAdder closedConnections = new LongAdder();
    private final LongAdder sessions = new LongAdder();
    private final LongAdder subscriptions = new LongAdder();

    public static StompConnectionMetrics processWide() {
        return PROCESS_WIDE;
    }

    public void connectionAccepted() {
        acceptedConnections.increment();
    }

    public void connectionClosed() {
        closedConnections.increment();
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
        subscriptions.add(-count);
    }

    @Override
    public long getConnections() {
        // Read closed first so a connection that opens and closes in between is not counted closed only.
        long closed = closedConnections.sum();
        return acceptedConnections.sum() - closed;
    }

    @Override
    public long getAcceptedConnections() {
        return acceptedConnections.sum();
    }

    @Override
    public long getClosedConnections() {
        return closedConnections.sum();
    }

    @Override
    public long getSessions() {
        return sessions.sum();
    }

    @Override
    public long getSubscriptions() {
        return subscriptions.sum();
    }

    private static StompConnectionMetrics createProcessWide() {
        StompConnectionMetrics metrics = new StompConnectionMetrics();
        ConnectionMetricsMbeans.register(metrics);
        return metrics;
    }
}
