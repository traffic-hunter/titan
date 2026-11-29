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
package org.traffichunter.titan.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.traffichunter.titan.bootstrap.GlobalShutdownHook;
import org.traffichunter.titan.bootstrap.ServerSettings;
import org.traffichunter.titan.bootstrap.Settings;
import org.traffichunter.titan.core.channel.ChannelInBoundHandler;
import org.traffichunter.titan.core.channel.ChannelOutBoundHandler;
import org.traffichunter.titan.core.spi.ConfiguredServer;
import org.traffichunter.titan.core.spi.ManagedServer;
import org.traffichunter.titan.core.spi.NetworkServerEngineProvider;
import org.traffichunter.titan.core.spi.RuntimeLauncher;

class TitanApplicationTest {

    private final List<String> events = new ArrayList<>();
    private final List<Step> registered = new ArrayList<>();

    @Test
    void launchers_run_before_the_server_starts_and_close_by_step() {
        start(false, null);

        assertThat(events).containsExactly(
                "create tcp",
                "launch dispatch", "launch runtime",
                "start tcp"
        );

        events.clear();
        runRegisteredSteps();
        assertThat(events).containsExactly("close dispatch", "stop tcp", "close runtime");
    }

    @Test
    void failed_server_start_closes_everything_in_shutdown_order() {
        assertThatThrownBy(() -> start(true, null)).hasMessage("start tcp failed");

        assertThat(events).containsSubsequence("start tcp", "close dispatch", "stop tcp", "close runtime");
        assertThat(registered).isEmpty();
    }

    @Test
    void failed_launcher_closes_what_opened_before_it_and_starts_no_server() {
        assertThatThrownBy(() -> start(false, "runtime")).hasMessage("launch runtime failed");

        assertThat(events).containsExactly(
                "create tcp",
                "launch dispatch", "launch runtime",
                "close dispatch", "stop tcp"
        );
        assertThat(registered).isEmpty();
    }

    private void start(boolean failingServer, String failingLauncher) {
        Settings settings = new Settings(
                new ServerSettings(ServerSettings.Transport.TCP, "localhost", 1, 1, null, null, null, null),
                null,
                null
        );
        new TitanApplication().start(
                settings,
                List.<NetworkServerEngineProvider>of(new FakeProvider(failingServer)),
                // Already in RuntimeLauncher.load() order.
                List.<RuntimeLauncher>of(
                        new FakeLauncher("dispatch", GlobalShutdownHook.DISPATCH_ORDER, failingLauncher),
                        new FakeLauncher("runtime", GlobalShutdownHook.RUNTIME_ORDER, failingLauncher)
                ),
                (order, action) -> registered.add(new Step(order, action))
        );
    }

    /** Runs the registered steps the way the JVM shutdown hook does. */
    private void runRegisteredSteps() {
        registered.stream().sorted(Comparator.comparingInt(Step::order)).forEach(step -> step.action().run());
    }

    private record Step(int order, Runnable action) {
    }

    private final class FakeProvider implements NetworkServerEngineProvider {

        private final boolean failingServer;

        private FakeProvider(boolean failingServer) {
            this.failingServer = failingServer;
        }

        @Override
        public ServerSettings.Transport transport() {
            return ServerSettings.Transport.TCP;
        }

        @Override
        public NetworkServerEngineProvider setInboundHandler(ChannelInBoundHandler channelInBoundHandler) {
            return this;
        }

        @Override
        public NetworkServerEngineProvider setOutboundHandler(ChannelOutBoundHandler channelOutBoundHandler) {
            return this;
        }

        @Override
        public ManagedServer create(ServerSettings settings) {
            String name = settings.serverName();
            events.add("create " + name);
            return new ManagedServer() {
                @Override
                public String name() {
                    return name;
                }

                @Override
                public void start() {
                    events.add("start " + name);
                    if (failingServer) {
                        throw new IllegalStateException("start " + name + " failed");
                    }
                }

                @Override
                public void stop() {
                    events.add("stop " + name);
                }
            };
        }
    }

    private final class FakeLauncher implements RuntimeLauncher {

        private final String name;
        private final int order;
        private final String failingLauncher;

        private FakeLauncher(String name, int order, String failingLauncher) {
            this.name = name;
            this.order = order;
            this.failingLauncher = failingLauncher;
        }

        @Override
        public int getOrder() {
            return order;
        }

        @Override
        public List<AutoCloseable> start(Settings settings, List<ConfiguredServer> servers) {
            events.add("launch " + name);
            if (name.equals(failingLauncher)) {
                throw new IllegalStateException("launch " + name + " failed");
            }
            return List.of(() -> events.add("close " + name));
        }
    }
}
