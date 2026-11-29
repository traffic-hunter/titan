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

/**
 * Process-wide handle for Titan shutdown callbacks.
 *
 * <p>Runtime modules register cleanup work through this enum singleton, which
 * does not expose the callback set. {@link TitanShutdownHook} installs the JVM
 * hook and runs the callbacks.</p>
 */
public enum GlobalShutdownHook {
    INSTANCE;

    public static final int DISPATCH_ORDER = 0;
    public static final int SERVER_ORDER = 100;
    public static final int RUNTIME_ORDER = 200;

    private final TitanShutdownHook shutdownHook = new TitanShutdownHook();

    public void enableShutdownHook() {
        shutdownHook.enableShutdown();
    }

    public boolean isEnabled() {
        return shutdownHook.isEnabled();
    }

    public void registerShutdownHook() {
        shutdownHook.register();
    }

    /** Runs the callbacks now instead of at JVM exit. Callbacks run at most once. */
    public void runShutdownCallbacks() {
        shutdownHook.run();
    }

    public void addShutdownCallback(final Runnable runnable) {
        addShutdownCallback(Integer.MAX_VALUE, runnable);
    }

    public void addShutdownCallback(int order, Runnable runnable) {
        if (shutdownHook.isEnabled()) {
            shutdownHook.addShutdownCallback(order, runnable);
        }
    }
}
