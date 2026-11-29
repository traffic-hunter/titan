package org.traffichunter.titan.monitor;

import java.util.List;
import org.traffichunter.titan.monitor.model.ChannelWriteSnapshot;
import org.traffichunter.titan.monitor.model.QueueSnapshot;

/** Process-wide values a {@link MetricsExporter} reads on each collection. */
public interface MetricsSource {

    ChannelWriteSnapshot channelWrites();

    long skippedMessages();

    List<QueueSnapshot> queues();
}
