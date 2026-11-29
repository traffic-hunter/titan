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
import java.util.Map;
import java.util.Set;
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
import org.traffichunter.titan.core.util.OptionKey;

class TitanApplicationTest {

    private final List<String> events = new ArrayList<>();
    private final List<Step> registered = new ArrayList<>();

    @Test
    void launchers_run_before_any_server_starts_and_close_by_step() {
        start(Set.of(), null);

        assertThat(events).containsExactly(
                "create a", "create b",
                "launch dispatch", "launch runtime",
                "start a", "start b"
        );

        events.clear();
        runRegisteredSteps();
        assertThat(events).containsExactly("close dispatch", "stop a", "stop b", "close runtime");
    }

    @Test
    void failed_server_start_closes_everything_in_shutdown_order() {
        assertThatThrownBy(() -> start(Set.of("b"), null)).hasMessage("start b failed");

        assertThat(events).containsSubsequence("start a", "close dispatch", "stop a", "stop b", "close runtime");
        assertThat(registered).isEmpty();
    }

    @Test
    void failed_launcher_closes_what_opened_before_it_and_starts_no_server() {
        assertThatThrownBy(() -> start(Set.of(), "runtime")).hasMessage("launch runtime failed");

        assertThat(events).containsExactly(
                "create a", "create b",
                "launch dispatch", "launch runtime",
                "close dispatch", "stop a", "stop b"
        );
        assertThat(registered).isEmpty();
    }

    private void start(Set<String> failingServers, String failingLauncher) {
        Settings settings = new Settings(List.of(server("a"), server("b")), null, null);
        new TitanApplication().start(
                settings,
                List.<NetworkServerEngineProvider>of(new FakeProvider(failingServers)),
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

    private static ServerSettings server(String name) {
        return new ServerSettings(name, "fake", "fake", "localhost", 1, 1, 1, Map.of(), Map.of(), Map.of(), null);
    }

    private record Step(int order, Runnable action) {
    }

    private final class FakeProvider implements NetworkServerEngineProvider {

        private final Set<String> failingServers;

        private FakeProvider(Set<String> failingServers) {
            this.failingServers = failingServers;
        }

        @Override
        public String transport() {
            return "fake";
        }

        @Override
        public String protocol() {
            return "fake";
        }

        @Override
        public List<OptionKey<?>> optionKeys() {
            return List.of();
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
            String name = settings.name();
            events.add("create " + name);
            return new ManagedServer() {
                @Override
                public String name() {
                    return name;
                }

                @Override
                public void start() {
                    events.add("start " + name);
                    if (failingServers.contains(name)) {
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
