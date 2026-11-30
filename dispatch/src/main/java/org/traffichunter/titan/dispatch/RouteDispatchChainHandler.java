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
package org.traffichunter.titan.dispatch;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.traffichunter.titan.core.message.DispatchRejectException;
import org.traffichunter.titan.core.message.DispatchResult;
import org.traffichunter.titan.core.message.Message;
import org.traffichunter.titan.core.util.Destination;

/**
 * Routes an inbound message into its destination queue before later handlers run.
 *
 * @author yun
 */
final class RouteDispatchChainHandler implements DispatchChainHandler {

    private static final Logger log = LoggerFactory.getLogger(RouteDispatchChainHandler.class);

    private final PathFinder pathFinder;
    private final DispatchMetrics metrics;

    RouteDispatchChainHandler(PathFinder pathFinder) {
        this(pathFinder, DispatchMetrics.global());
    }

    RouteDispatchChainHandler(PathFinder pathFinder, DispatchMetrics metrics) {
        this.pathFinder = pathFinder;
        this.metrics = metrics;
    }

    @Override
    public DispatchChain handle(DispatchContext context, DispatchChain chain) {
        Message message = context.getMessage();
        String group = message.getGroup();
        Destination destination = message.getDestination();

        DispatcherQueue dq = pathFinder.getOrPut(group, destination);

        DispatchResult result = dq.enqueue(message);
        if (result != DispatchResult.ACCEPTED) {
            metrics.recordRefused(result);
            log.warn("Dispatcher queue refused the message. group={}, destination={}, reason={}", group, destination, result);
            throw new DispatchRejectException(
                    result,
                    "Dispatcher queue refused the message. group={}, destination={}, reason={}",
                    group,
                    destination.path(),
                    result
            );
        }
        metrics.recordReceived();

        return chain.next(context);
    }
}
