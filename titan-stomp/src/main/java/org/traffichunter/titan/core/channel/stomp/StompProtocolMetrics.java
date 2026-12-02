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

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.LongAdder;
import org.jspecify.annotations.Nullable;
import org.traffichunter.titan.core.codec.stomp.StompErrorCode;

/**
 * Counts the STOMP ERROR frames sent by every server in the process, by error code.
 *
 * @author yun
 */
public final class StompProtocolMetrics implements StompProtocolMetricsMbean {

    /** Key for ERROR frames that carry no Titan error code. */
    public static final String OTHER = "other";

    private static final StompProtocolMetrics PROCESS_WIDE = createProcessWide();

    private final LongAdder[] errorsSent = new LongAdder[StompErrorCode.values().length];
    private final LongAdder otherErrorsSent = new LongAdder();

    public StompProtocolMetrics() {
        for (int i = 0; i < errorsSent.length; i++) {
            errorsSent[i] = new LongAdder();
        }
    }

    public static StompProtocolMetrics processWide() {
        return PROCESS_WIDE;
    }

    /** The key {@link #getErrorsSent()} uses for {@code code}. */
    public static String key(StompErrorCode code) {
        return code.name().toLowerCase(Locale.ROOT);
    }

    public void errorSent(@Nullable StompErrorCode code) {
        if (code == null) {
            otherErrorsSent.increment();
        } else {
            errorsSent[code.ordinal()].increment();
        }
    }

    @Override
    public Map<String, Long> getErrorsSent() {
        Map<String, Long> counts = new LinkedHashMap<>();
        for (StompErrorCode code : StompErrorCode.values()) {
            counts.put(key(code), errorsSent[code.ordinal()].sum());
        }
        counts.put(OTHER, otherErrorsSent.sum());
        return counts;
    }

    private static StompProtocolMetrics createProcessWide() {
        StompProtocolMetrics metrics = new StompProtocolMetrics();
        StompProtocolMetricsMbeans.register(metrics);
        return metrics;
    }
}
