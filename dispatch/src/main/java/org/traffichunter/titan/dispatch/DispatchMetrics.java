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
package org.traffichunter.titan.dispatch;

import java.util.Map;
import org.traffichunter.titan.core.message.DispatchResult;
import org.traffichunter.titan.core.util.management.instrument.Counter;
import org.traffichunter.titan.core.util.management.instrument.Meters;

/**
 * Process-wide counters for messages moving from the gateway through the fanout consumers.
 *
 * @author yun
 */
public final class DispatchMetrics {

    private static final DispatchMetrics GLOBAL = new DispatchMetrics(Meters.global());

    private final Counter received;
    private final Counter refusedFull;
    private final Counter refusedPaused;
    private final Counter refusedTooLarge;
    private final Counter refusedClosed;
    private final Counter refusedFlowControl;
    private final Counter dispatched;
    private final Counter dropped;
    private final Counter deliveryAttempts;
    private final Counter exportTimeouts;
    private final Counter exportErrors;

    public DispatchMetrics(Meters meters) {
        received = meters.counter("titan.message.received", "{message}",
                "Messages a destination queue accepted", Map.of());
        refusedFull = refused(meters, "full");
        refusedPaused = refused(meters, "paused");
        refusedTooLarge = refused(meters, "too_large");
        refusedClosed = refused(meters, "closed");
        refusedFlowControl = refused(meters, "flow_control");
        dispatched = meters.counter("titan.message.dispatched", "{message}",
                "Messages handed to the exporter", Map.of());
        dropped = meters.counter("titan.message.dropped", "{message}",
                "Messages a dispatch handler stopped or failed on", Map.of());
        deliveryAttempts = meters.counter("titan.delivery.attempted", "{message}",
                "Messages handed to subscribers, one per subscriber", Map.of());
        exportTimeouts = exportFailed(meters, "timeout");
        exportErrors = exportFailed(meters, "error");
    }

    public static DispatchMetrics global() {
        return GLOBAL;
    }

    public void recordReceived() {
        received.increment();
    }

    public void recordRefused(DispatchResult result) {
        switch (result) {
            case FULL -> refusedFull.increment();
            case PAUSED -> refusedPaused.increment();
            case TOO_LARGE -> refusedTooLarge.increment();
            case CLOSED -> refusedClosed.increment();
            case ACCEPTED -> throw new IllegalArgumentException("ACCEPTED is not a refusal");
        }
    }

    public void recordFlowControlRefused() {
        refusedFlowControl.increment();
    }

    public void recordDispatched(int messages) {
        dispatched.add(messages);
    }

    public void recordDropped(int messages) {
        dropped.add(messages);
    }

    public void recordDeliveryAttempts(long attempts) {
        deliveryAttempts.add(attempts);
    }

    public void recordExportTimeout() {
        exportTimeouts.increment();
    }

    public void recordExportError() {
        exportErrors.increment();
    }

    private static Counter refused(Meters meters, String reason) {
        return meters.counter("titan.message.refused", "{message}",
                "Messages refused before they reached a destination queue", Map.of("reason", reason));
    }

    private static Counter exportFailed(Meters meters, String reason) {
        return meters.counter("titan.export.failed", "{export}",
                "Exports that timed out or failed", Map.of("reason", reason));
    }
}
