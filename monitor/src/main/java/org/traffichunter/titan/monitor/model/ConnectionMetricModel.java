package org.traffichunter.titan.monitor.model;

/**
 * Process-wide STOMP connection counts at the time a monitoring snapshot is collected.
 *
 * <p>A connection counts once its transport handshake finishes and becomes a session once the
 * server sends CONNECTED. A connection closed without DISCONNECT may stay counted for about a
 * second, until the server's inactive-connection cleanup runs.</p>
 *
 * @param connections open connections, with or without a completed CONNECT
 * @param acceptedConnections connections accepted since the process started
 * @param closedConnections connections closed since the process started
 * @param sessions open connections that completed CONNECT
 * @param subscriptions active subscriptions
 * @author yun
 */
public record ConnectionMetricModel(
        long connections,
        long acceptedConnections,
        long closedConnections,
        long sessions,
        long subscriptions
) implements MetricModel {

    public static final ConnectionMetricModel EMPTY = new ConnectionMetricModel(0, 0, 0, 0, 0);
}
