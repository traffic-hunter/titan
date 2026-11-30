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

import java.util.concurrent.atomic.LongAdder;
import org.traffichunter.titan.core.message.DispatchResult;

/**
 * Process-wide counters for messages moving from the gateway through the fanout consumers.
 *
 * @author yun
 */
public final class DispatchMetrics implements DispatchMetricsMbean {

    private static final DispatchMetrics GLOBAL = createGlobal();

    private final LongAdder received = new LongAdder();
    private final LongAdder refusedFull = new LongAdder();
    private final LongAdder refusedPaused = new LongAdder();
    private final LongAdder refusedTooLarge = new LongAdder();
    private final LongAdder refusedClosed = new LongAdder();
    private final LongAdder refusedFlowControl = new LongAdder();
    private final LongAdder dispatched = new LongAdder();
    private final LongAdder dropped = new LongAdder();
    private final LongAdder deliveryAttempts = new LongAdder();
    private final LongAdder exportTimeouts = new LongAdder();
    private final LongAdder exportErrors = new LongAdder();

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

    @Override
    public long getReceivedMessages() {
        return received.sum();
    }

    @Override
    public long getRefusedFull() {
        return refusedFull.sum();
    }

    @Override
    public long getRefusedPaused() {
        return refusedPaused.sum();
    }

    @Override
    public long getRefusedTooLarge() {
        return refusedTooLarge.sum();
    }

    @Override
    public long getRefusedClosed() {
        return refusedClosed.sum();
    }

    @Override
    public long getRefusedFlowControl() {
        return refusedFlowControl.sum();
    }

    @Override
    public long getDispatchedMessages() {
        return dispatched.sum();
    }

    @Override
    public long getDroppedMessages() {
        return dropped.sum();
    }

    @Override
    public long getDeliveryAttempts() {
        return deliveryAttempts.sum();
    }

    @Override
    public long getExportTimeouts() {
        return exportTimeouts.sum();
    }

    @Override
    public long getExportErrors() {
        return exportErrors.sum();
    }

    private static DispatchMetrics createGlobal() {
        DispatchMetrics metrics = new DispatchMetrics();
        DispatchMetricsMbeans.register(metrics);
        return metrics;
    }
}
