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

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiConsumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.jspecify.annotations.NullMarked;
import org.traffichunter.titan.bootstrap.GlobalShutdownHook;
import org.traffichunter.titan.bootstrap.Ordered;
import org.traffichunter.titan.bootstrap.ServerSettings;
import org.traffichunter.titan.bootstrap.TitanBootstrap.ApplicationStarter;
import org.traffichunter.titan.bootstrap.Settings;
import org.traffichunter.titan.core.spi.ConfiguredServer;
import org.traffichunter.titan.core.spi.ManagedServer;
import org.traffichunter.titan.core.spi.NetworkServerEngineProvider;
import org.traffichunter.titan.core.spi.RuntimeLauncher;
import org.traffichunter.titan.core.util.OptionKey;

/**
 * Core runtime entry point invoked by {@link org.traffichunter.titan.bootstrap.TitanBootstrap}.
 *
 * <p>Bootstrap calls {@code TitanApplication} after loading and normalizing external configuration.
 * The {@link ApplicationStarter} contract lets bootstrap start the core runtime without
 * compile-time dependencies on transport, protocol, or fanout implementations.</p>
 *
 * <p>SPI providers create every configured server first. Runtime launchers, such as fanout
 * and monitoring, then run against the created servers, and only after that do the servers
 * start. If any step fails, everything already opened is closed before the error is
 * rethrown, so no Titan thread is left running.</p>
 */
@NullMarked
@SuppressWarnings("unused")
public class TitanApplication implements ApplicationStarter {

    private static final Logger log = LoggerFactory.getLogger(TitanApplication.class);

    private static final GlobalShutdownHook SHUTDOWN_HOOK = GlobalShutdownHook.INSTANCE;

    private final AtomicReference<Status> lifeCycle = new AtomicReference<>(Status.INITIALIZING);

    static {
        if(!SHUTDOWN_HOOK.isEnabled()) {
            SHUTDOWN_HOOK.enableShutdownHook();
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

    @Override
    public void start(final Settings settings) {
        start(settings, NetworkServerEngineProvider.load(), RuntimeLauncher.load(), SHUTDOWN_HOOK::addShutdownCallback);
    }

    /**
     * Creates every server, runs the launchers, then starts the servers.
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
        providers.forEach(provider -> OptionKey.register(provider.optionKeys()));
        launchers.forEach(launcher -> OptionKey.register(launcher.optionKeys()));
        settings.servers().forEach(serverSettings -> serverSettings.checkOptionKeys(OptionKey.names()));

        if (settings.servers().isEmpty()) {
            log.error("No managed servers found");
            throw new CoreApplicationException("No managed servers found");
        }

        List<OrderedCloseable> resources = new ArrayList<>();
        try {
            List<ConfiguredServer> servers = new ArrayList<>();
            for (ServerSettings serverSettings : settings.servers()) {
                ManagedServer server = NetworkServerEngineProvider.find(serverSettings, providers).create(serverSettings);
                // A created server already holds selectors and a socket, so it is closed even if it never starts.
                resources.add(new OrderedCloseable(GlobalShutdownHook.SERVER_ORDER, server::stop));
                servers.add(new ConfiguredServer(serverSettings, server));
            }

            for (RuntimeLauncher launcher : launchers) {
                launcher.start(settings, List.copyOf(servers))
                        .forEach(resource -> resources.add(new OrderedCloseable(launcher.getOrder(), resource)));
            }

            for (ConfiguredServer server : servers) {
                server.server().start();
                log.info("Started TitanServer at {}", server.server().name());
            }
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

    private record OrderedCloseable(int order, AutoCloseable resource) implements Ordered {

        @Override
        public int getOrder() {
            return order;
        }
    }

    public static class CoreApplicationException extends RuntimeException {

        public CoreApplicationException() {
        }

        public CoreApplicationException(final String message) {
            super(message);
        }

        public CoreApplicationException(final String message, final Throwable cause) {
            super(message, cause);
        }

        public CoreApplicationException(final Throwable cause) {
            super(cause);
        }
    }
}
