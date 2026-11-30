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
package org.traffichunter.titan.core.util.concurrent;

import java.util.concurrent.ThreadFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * @author yun
 */
public final class TitanThreadFactory implements ThreadFactory {

    private static final Logger log = LoggerFactory.getLogger(TitanThreadFactory.class);

    private final boolean isVirtual;
    // Thread.Builder is not thread-safe, but the factory it builds is.
    private final ThreadFactory delegate;

    private TitanThreadFactory(String name, boolean isVirtual) {
        this.isVirtual = isVirtual;
        Thread.Builder builder = isVirtual ? Thread.ofVirtual() : Thread.ofPlatform();
        this.delegate = builder.name(name + "-", 0)
                .uncaughtExceptionHandler(TitanThreadFactory::logUncaught)
                .factory();
    }

    public static ThreadFactory platform(String name) {
        return new TitanThreadFactory(name, false);
    }

    public static ThreadFactory virtual(String name) {
        return new TitanThreadFactory(name, true);
    }

    @Override
    public Thread newThread(Runnable r) {
        return delegate.newThread(r);
    }

    public boolean isVirtual() {
        return isVirtual;
    }

    private static void logUncaught(Thread thread, Throwable e) {
        log.error("Uncaught exception in thread {}", thread.getName(), e);
    }
}
