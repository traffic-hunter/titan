package org.traffichunter.titan.monitor.model;

import java.util.List;
import java.util.Map;

public record MonitoringSnapshot(
        ServerSnapshot server,
        JvmSnapshot jvm,
        ChannelWriteSnapshot channelWrites,
        List<QueueSnapshot> queues,
        ConnectionSnapshot connections,
        DispatchSnapshot dispatch,
        StompSnapshot stomp,
        Map<String, EventLoopSnapshot> eventLoops
) {

    public MonitoringSnapshot(
            ServerSnapshot server,
            JvmSnapshot jvm,
            ChannelWriteSnapshot channelWrites,
            List<QueueSnapshot> queues
    ) {
        this(server, jvm, channelWrites, queues, ConnectionSnapshot.EMPTY, DispatchSnapshot.EMPTY,
                StompSnapshot.EMPTY, Map.of());
    }

    public MonitoringSnapshot(ServerSnapshot server, JvmSnapshot jvm, List<QueueSnapshot> queues) {
        this(server, jvm, new ChannelWriteSnapshot(0, 0, 0), queues);
    }
}
