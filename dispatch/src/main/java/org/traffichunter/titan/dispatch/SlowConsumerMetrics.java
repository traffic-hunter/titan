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
import org.traffichunter.titan.core.util.management.instrument.Counter;
import org.traffichunter.titan.core.util.management.instrument.Meters;

/**
 * Process-wide counter for messages skipped because a consumer cannot accept more writes.
 *
 * @author yun
 */
public final class SlowConsumerMetrics {

    private static final SlowConsumerMetrics GLOBAL = new SlowConsumerMetrics(Meters.global());

    private final Counter skippedMessages;

    public SlowConsumerMetrics(Meters meters) {
        skippedMessages = meters.counter("titan.delivery.skipped", "{message}",
                "Deliveries skipped because the subscriber channel was not writable", Map.of());
    }

    public static SlowConsumerMetrics global() {
        return GLOBAL;
    }

    public void recordSkippedMessage() {
        skippedMessages.increment();
    }

    public void recordSkippedMessages(int count) {
        skippedMessages.add(count);
    }
}
