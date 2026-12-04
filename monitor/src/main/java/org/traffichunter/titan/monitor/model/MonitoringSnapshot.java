package org.traffichunter.titan.monitor.model;

import java.util.List;

public record MonitoringSnapshot(
        ServerSnapshot server,
        JvmSnapshot jvm,
        ChannelWriteSnapshot channelWrites,
        List<QueueSnapshot> queues,
        ConnectionMetricModel connections,
        DispatchMetricModel dispatch,
        StompMetricModel stomp
) {

    public MonitoringSnapshot(
            ServerSnapshot server,
            JvmSnapshot jvm,
            ChannelWriteSnapshot channelWrites,
            List<QueueSnapshot> queues
    ) {
        this(server, jvm, channelWrites, queues, ConnectionMetricModel.EMPTY, DispatchMetricModel.EMPTY,
                StompMetricModel.EMPTY);
    }

    public MonitoringSnapshot(ServerSnapshot server, JvmSnapshot jvm, List<QueueSnapshot> queues) {
        this(server, jvm, new ChannelWriteSnapshot(0, 0, 0), queues);
    }
}
