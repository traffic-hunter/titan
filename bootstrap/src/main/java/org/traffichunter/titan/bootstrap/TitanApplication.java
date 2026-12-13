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
package org.traffichunter.titan.bootstrap;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiConsumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.jspecify.annotations.NullMarked;
import org.traffichunter.titan.bootstrap.spi.ConfiguredServer;
import org.traffichunter.titan.bootstrap.spi.ManagedServer;
import org.traffichunter.titan.bootstrap.spi.NetworkServerEngineProvider;
import org.traffichunter.titan.bootstrap.spi.RuntimeLauncher;

/**
 * Builds and starts the runtime from loaded {@link Settings}.
 *
 * <p>{@link TitanBootstrap} calls {@code TitanApplication} after loading and normalizing external
 * configuration. Servers and launchers come from {@link java.util.ServiceLoader}, so this module has
 * no compile-time dependency on protocol, fanout, or monitoring implementations.</p>
 *
 * <p>The SPI provider for the configured transport creates the server first. Runtime
 * launchers, such as fanout and monitoring, then run against it, and only after that does the
 * server start. If any step fails, everything already opened is closed before the error is
 * rethrown, so no Titan thread is left running.</p>
 */
@NullMarked
final class TitanApplication {

    private static final Logger log = LoggerFactory.getLogger(TitanApplication.class);

    private static final GlobalShutdownHook SHUTDOWN_HOOK = GlobalShutdownHook.INSTANCE;

    static {
        if (!SHUTDOWN_HOOK.isEnabled()) {
            SHUTDOWN_HOOK.enableShutdownHook();
        }
    }

    private final AtomicReference<Status> lifeCycle = new AtomicReference<>(Status.INITIALIZING);

    void start(final Settings settings) {
        start(settings, NetworkServerEngineProvider.load(), RuntimeLauncher.load(), SHUTDOWN_HOOK::addShutdownCallback);
    }

    /**
     * Creates the server, runs the launchers, then starts the server.
     *
     * <p>Everything opened along the way is kept in one list. On success each entry goes to
     * {@code shutdownHook} with its step. On failure the list is closed right here, in the same
     * order a normal shutdown would use, and the exception is rethrown.</p>
     */
    void start(
            final Settings settings,
            final List<NetworkServerEngineProvider> providers,
            final List<RuntimeLauncher> launchers,
            final BiConsumer<Integer, Runnable> shutdownHook
    ) {
        List<OrderedCloseable> resources = new ArrayList<>();
        try {
            ServerSettings serverSettings = settings.server();
            ManagedServer server = NetworkServerEngineProvider.find(serverSettings, providers).create(serverSettings);
            // A created server already holds selectors and a socket, so it is closed even if it never starts.
            resources.add(new OrderedCloseable(GlobalShutdownHook.SERVER_ORDER, server::stop));
            List<ConfiguredServer> servers = List.of(new ConfiguredServer(serverSettings, server));

            for (RuntimeLauncher launcher : launchers) {
                launcher.start(settings, servers)
                        .forEach(resource -> resources.add(new OrderedCloseable(launcher.getOrder(), resource)));
            }

            server.start();
            log.info("Started TitanServer at {}", server.name());
        } catch (RuntimeException e) {
            resources.sort(Comparator.comparingInt(OrderedCloseable::getOrder));
            resources.forEach(resource -> closeQuietly(resource.resource()));
            throw e;
        }

        resources.forEach(resource ->
                shutdownHook.accept(resource.getOrder(), () -> closeQuietly(resource.resource())));
    }

    private static void closeQuietly(AutoCloseable closeable) {
        try {
            closeable.close();
        } catch (Exception e) {
            log.warn("Failed to close a Titan resource cleanly", e);
        }
    }

    enum Status {
        INITIALIZING,
        RESTORING,
        RUNNING,
        STOPPING,
        STOPPED,
        FAILED,
        ;

    }

    private record OrderedCloseable(int order, AutoCloseable resource) implements Ordered {

        @Override
        public int getOrder() {
            return order;
        }
    }
}
