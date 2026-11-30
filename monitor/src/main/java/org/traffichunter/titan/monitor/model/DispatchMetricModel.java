package org.traffichunter.titan.monitor.model;

/**
 * Process-wide dispatch counts at the time a monitoring snapshot is collected.
 *
 * <p>Every value counts since the process started. Messages delivered to subscribers are
 * {@code deliveryAttempts} minus the skipped messages in the channel write section.</p>
 *
 * @param received messages a destination queue accepted
 * @param refusedFull messages refused because the destination queue was full
 * @param refusedPaused messages refused because the destination queue was paused
 * @param refusedTooLarge messages larger than the destination queue may hold
 * @param refusedClosed messages refused because the destination queue was closed
 * @param refusedFlowControl messages refused under heap pressure
 * @param dispatched messages handed to the exporter
 * @param dropped messages a dispatch handler stopped or failed on
 * @param deliveryAttempts one per subscriber and message handed to it
 * @param exportTimeouts exports that did not finish in time
 * @param exportErrors exports that failed with an error
 * @author yun
 */
public record DispatchMetricModel(
        long received,
        long refusedFull,
        long refusedPaused,
        long refusedTooLarge,
        long refusedClosed,
        long refusedFlowControl,
        long dispatched,
        long dropped,
        long deliveryAttempts,
        long exportTimeouts,
        long exportErrors
) implements MetricModel {

    public static final DispatchMetricModel EMPTY = new DispatchMetricModel(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0);
}
