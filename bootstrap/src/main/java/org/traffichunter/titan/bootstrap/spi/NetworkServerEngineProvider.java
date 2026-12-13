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
package org.traffichunter.titan.bootstrap.spi;

import com.google.errorprone.annotations.CanIgnoreReturnValue;
import org.traffichunter.titan.bootstrap.ServerSettings;
import org.traffichunter.titan.core.channel.ChannelInBoundHandler;
import org.traffichunter.titan.core.channel.ChannelOutBoundHandler;

import java.util.List;
import java.util.NoSuchElementException;
import java.util.ServiceLoader;
import java.util.stream.Collectors;

/**
 * Service-provider contract for network server engines.
 *
 * <p>Providers are discovered with {@link ServiceLoader}. Each provider declares the transport it
 * serves, translates {@link ServerSettings} into concrete server options, and returns a
 * {@link ManagedServer} that bootstrap code can start and stop uniformly.</p>
 *
 * @author yun
 */
public interface NetworkServerEngineProvider {

    /**
     * Loads all provider implementations visible to the current class loader.
     */
    static List<NetworkServerEngineProvider> load() {
        return ServiceLoader.load(NetworkServerEngineProvider.class)
                .stream()
                .map(ServiceLoader.Provider::get)
                .toList();
    }

    /**
     * Finds the single provider for the configured transport.
     */
    static NetworkServerEngineProvider find(final ServerSettings settings) {
        return find(settings, load());
    }

    /**
     * Finds the single provider in {@code candidates} for the configured transport.
     */
    static NetworkServerEngineProvider find(
            final ServerSettings settings,
            final List<NetworkServerEngineProvider> candidates
    ) {
        List<NetworkServerEngineProvider> providers = candidates.stream()
                .filter(provider -> provider.supports(settings))
                .toList();

        if (providers.size() == 1) {
            return providers.getFirst();
        }

        if (providers.isEmpty()) {
            throw new NoSuchElementException(
                    "No network server provider for transport=" + settings.transport().value());
        }

        throw new IllegalStateException(
                "Ambiguous network server providers for transport=%s: %s"
                        .formatted(
                                settings.transport().value(),
                                providers.stream()
                                        .map(provider -> provider.getClass().getName())
                                        .collect(Collectors.joining(", "))
                        )
        );
    }

    /**
     * Transport this provider serves.
     */
    ServerSettings.Transport transport();

    @CanIgnoreReturnValue
    NetworkServerEngineProvider setInboundHandler(ChannelInBoundHandler channelInBoundHandler);

    @CanIgnoreReturnValue
    NetworkServerEngineProvider setOutboundHandler(ChannelOutBoundHandler channelOutBoundHandler);

    /**
     * Creates a managed server instance from bootstrap settings.
     */
    ManagedServer create(ServerSettings settings);

    default boolean supports(final ServerSettings settings) {
        return transport() == settings.transport();
    }
}
