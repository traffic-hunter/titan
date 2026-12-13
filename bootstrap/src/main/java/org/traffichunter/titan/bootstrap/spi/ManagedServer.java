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

/**
 * Lifecycle wrapper returned by a network server provider.
 *
 * <p>Bootstrap code interacts with managed servers instead of concrete transport classes so
 * protocol modules can own their own construction details.</p>
 */
public interface ManagedServer extends AutoCloseable {

    /**
     * Configured server name.
     */
    String name();

    /**
     * Starts and binds the server.
     */
    void start();

    /**
     * Stops the server and releases transport resources.
     */
    void stop();

    @Override
    default void close() {
        stop();
    }
}
