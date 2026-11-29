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
package org.traffichunter.titan.core.util.management;

/**
 * Process-wide connection, session, and subscription counts of the STOMP servers.
 *
 * <p>A connection counts once its transport handshake finishes. It becomes a session once the
 * server sends CONNECTED. A connection closed without DISCONNECT leaves both counts when the
 * server's inactive-connection cleanup next runs, about once a second.</p>
 *
 * @author yun
 */
public interface ConnectionMetricsMbean {

    long getConnections();

    long getAcceptedConnections();

    long getClosedConnections();

    long getSessions();

    long getSubscriptions();
}
