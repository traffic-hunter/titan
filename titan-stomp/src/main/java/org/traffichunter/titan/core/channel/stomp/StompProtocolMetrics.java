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

import java.util.Locale;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.traffichunter.titan.core.codec.stomp.StompErrorCode;
import org.traffichunter.titan.core.util.management.instrument.Counter;
import org.traffichunter.titan.core.util.management.instrument.Meters;

/**
 * Counts the STOMP ERROR frames sent by every server in the process, by error code.
 *
 * @author yun
 */
public final class StompProtocolMetrics {

    /** Reason for ERROR frames that carry no Titan error code. */
    public static final String OTHER = "other";

    private static final StompProtocolMetrics PROCESS_WIDE = new StompProtocolMetrics(Meters.global());

    private final Counter[] errorsSent = new Counter[StompErrorCode.values().length];
    private final Counter otherErrorsSent;

    public StompProtocolMetrics(Meters meters) {
        for (StompErrorCode code : StompErrorCode.values()) {
            errorsSent[code.ordinal()] = errorSent(meters, key(code));
        }
        otherErrorsSent = errorSent(meters, OTHER);
    }

    public static StompProtocolMetrics processWide() {
        return PROCESS_WIDE;
    }

    /** The reason the {@code titan.stomp.error.sent} counter uses for {@code code}. */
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

    private static Counter errorSent(Meters meters, String reason) {
        return meters.counter("titan.stomp.error.sent", "{frame}",
                "STOMP ERROR frames sent, by error code", Map.of("reason", reason));
    }
}
