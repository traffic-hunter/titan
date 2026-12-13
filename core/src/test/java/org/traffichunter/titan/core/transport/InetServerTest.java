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
package org.traffichunter.titan.core.transport;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.TimeUnit;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.Test;
import org.traffichunter.titan.core.channel.EventLoopGroups;
import org.traffichunter.titan.core.util.management.instrument.Meters;

class InetServerTest {

    @Test
    void shutdown_releases_a_server_that_never_started() {
        InetServer server = InetServer.open(EventLoopGroups.group(1, 1));

        server.shutdown(5, TimeUnit.SECONDS);

        assertThat(server.isShutdown()).isTrue();
        assertThat(server.channel().isOpen()).isFalse();
    }

    @Test
    void secondary_loop_counts_time_in_a_task_as_busy_time() throws Exception {
        EventLoopGroups groups = EventLoopGroups.group(1, 1);
        groups.start();
        try {
            long before = busyNanos();

            groups.secondaryGroup().submit(() -> {
                try {
                    Thread.sleep(50);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }).get(5, TimeUnit.SECONDS);

            // The loop adds the time when it goes back to the selector, shortly after the task returns.
            Awaitility.await().atMost(5, TimeUnit.SECONDS)
                    .until(() -> busyNanos() - before >= TimeUnit.MILLISECONDS.toNanos(50));
        } finally {
            groups.gracefullyShutdown(1, TimeUnit.SECONDS);
        }
    }

    private static long busyNanos() {
        return Meters.global().meters().stream()
                .filter(meter -> meter.id().equals("titan.eventloop.busy.time{type=secondary}"))
                .findFirst()
                .orElseThrow()
                .value();
    }
}
