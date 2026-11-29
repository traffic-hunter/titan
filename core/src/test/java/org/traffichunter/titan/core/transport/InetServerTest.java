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
import org.junit.jupiter.api.Test;
import org.traffichunter.titan.core.channel.EventLoopGroups;

class InetServerTest {

    @Test
    void shutdown_releases_a_server_that_never_started() {
        InetServer server = InetServer.open(EventLoopGroups.group(1, 1));

        server.shutdown(5, TimeUnit.SECONDS);

        assertThat(server.isShutdown()).isTrue();
        assertThat(server.channel().isOpen()).isFalse();
    }
}
