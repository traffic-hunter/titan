package org.traffichunter.titan.monitor.model;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * STOMP ERROR frames sent by every server in the process since it started.
 *
 * @param errorsSent ERROR frames by lower-case error code name, plus {@code other} for frames
 *                   without a Titan error code
 * @author yun
 */
public record StompMetricModel(Map<String, Long> errorsSent) implements MetricModel {

    public static final StompMetricModel EMPTY = new StompMetricModel(Map.of());

    public StompMetricModel {
        errorsSent = Collections.unmodifiableMap(new LinkedHashMap<>(errorsSent));
    }

    public long errorsSent(String reason) {
        return errorsSent.getOrDefault(reason, 0L);
    }
}
